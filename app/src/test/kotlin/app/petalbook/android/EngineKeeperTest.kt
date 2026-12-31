package app.petalbook.android

import java.io.File
import java.io.IOException
import java.util.Date
import java.util.TimeZone
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineKeeperTest {
    @Test fun `a part of a file is given whole to a web view that skips to it`() {
        val part = Engine.Part.of("part".byteInputStream(), mapOf("range" to "bytes=600-"))
        assertEquals(listOf(0L, 600L, "part"), listOf(part.available().toLong(), part.skip(600), part.reader().readText()))
        val whole = Engine.Part.of("whole".byteInputStream(), mapOf("Accept" to "*/*"))
        assertEquals(listOf(2L, "ole"), listOf(whole.skip(2), whole.reader().readText()))
    }

    /** The names are those that TestKeptReadWithoutANetworkAndSignedOut of `engine/bind` asks for. */
    @Test fun `what the library says of the spaces is read, or refused`() {
        val one = mapOf("id" to "A", "space" to "B", "name" to "Work", "state" to "ok", "unsent" to 3, "aside" to 2, "all" to mapOf("Next" to 1))
        fun read(vararg spaces: Map<String, Any?>) = Engine.Space.all(mapOf("spaces" to spaces.toList()))
        val space = read(one).single()
        assertEquals(listOf("A", "B", "ok", 3, "Work", 2), listOf(space.id, space.space, space.state, space.unsent, space.name, space.aside))
        assertTrue(space != read(one + ("all" to mapOf("Next" to 2))).single())
        assertEquals(emptyList<Engine.Space>(), read())
        val others = listOf(null, emptyMap(), mapOf("Spaces" to listOf(one))).map { runCatching { Engine.Space.all(it) } } + one.keys.minus("all").map { runCatching { read(one - it) } }
        assertEquals(List(9) { "failed" }, others.map { it.exceptionOrNull()?.message })
    }

    private val log = mutableListOf<String>()
    /** What became of the engines. */
    private val did get() = log.filter { ' ' in it && !it.startsWith("metered") }
    /** What there is on the disk: of whom, and what of it is unsent. */
    private val disk = sortedMapOf<String, Int>()

    private inner class FakeEngine(val person: String, val token: (Boolean) -> Engine.Token, val changed: () -> Unit) : Engine {
        var all = listOf<Engine.Space>()
        var fails: String? = null
        /** The word of a try to send. */
        var sends: String? = null
        var isClosed = false
        override fun answer(method: String, path: String, headers: Map<String, String>, body: ByteArray?): Engine.Answer {
            if (body != null) meanwhile()
            return Engine.Answer(200, emptyMap(), "$person $path${body?.decodeToString().orEmpty()}".byteInputStream())
        }
        /** While it writes. */
        var meanwhile = {}
        override fun export(id: String, to: File) {
            fails?.let { throw Engine.Fault(it) }
            texts[id].orEmpty().forEach { (name, text) -> File(to, name).apply { parentFile!!.mkdirs() }.writeText(text) }
        }
        override fun spaces() = all
        override fun keep(space: String) { fails?.let { throw Engine.Fault(it) }; all = all + Engine.Space("i-$space", space, "making", 0) }
        override fun drop(id: String, sure: Boolean) { if (!sure && disk[person]!! > 0) throw Engine.Fault("unsent"); all = all.filter { it.id != id } }
        override fun metered(isMetered: Boolean) { log += "metered $isMetered" }
        override fun networkBack() { log += "back" }
        override fun signedInAgain() { log += "again $person" }
        override fun inFront() { log += "front" }
        override fun inBackground() { log += "background" }
        override fun signOut(changes: Engine.Changes?, to: File?) {
            assertEquals(changes == Engine.Changes.EXPORT, to != null)
            if (to != null) {
                late.forEach { (id, files) -> texts[id] = texts[id].orEmpty() + files }
                all.forEach { export(it.id, File(to, it.id)) }
            }
            fails?.let { throw Engine.Fault(it) }
            if (changes == Engine.Changes.SEND && disk[person]!! > 0) sends?.let { throw Engine.Fault(it) }
            try { forgets(person, changes) } catch (e: Engine.Fault) { throw if (e.word == "failed") Engine.Fault("left").also { isClosed = true } else e }
            isClosed = true
        }
        override fun close() { log += "close $person"; isClosed = true }
    }

    /** A file that cannot be deleted now. */
    private var isStuck = false
    /** Whose list is not the one that they were shown, and whose database is damaged. */
    private val unseen = mutableSetOf<String>()
    private val damaged = mutableSetOf<String>()
    /** What is wrong with it is that a newer version of the app made it. */
    private var isNewer = false
    private val tries = mutableListOf<String>()
    /** What each was asked with, whether its engine was open or not. */
    private val ways = mutableListOf<String>()

    private fun forgets(person: String, changes: Engine.Changes?) {
        ways += "$changes"
        // Whatever is asked, and whoever has agreed to it.
        if (person in damaged && isNewer) throw Engine.Fault("newer")
        if (person in damaged && changes != Engine.Changes.EVERYTHING) throw Engine.Fault("unsent")
        val isGivenUp = changes in setOf(Engine.Changes.DISCARD, Engine.Changes.EXPORT, Engine.Changes.EVERYTHING)
        if ((disk[person] ?: 0) > 0 && (!isGivenUp || person in unseen)) throw Engine.Fault("unsent")
        if (isStuck) throw Engine.Fault("failed")
        disk -= person
        log += "gone $person"
    }

    private val engines = mutableListOf<FakeEngine>()
    private val maker = object : Engine.Maker {
        override fun open(person: String, isMetered: Boolean, token: (isFresh: Boolean) -> Engine.Token, changed: () -> Unit): Engine {
            assertTrue(engines.all { it.isClosed })
            tries += person
            if (person in damaged) throw Engine.Fault(if (isNewer) "newer" else "failed")
            disk.putIfAbsent(person, 0)
            log += "open $person"
            return FakeEngine(person, token, changed).also { engines += it }
        }
        override fun forget(person: String, changes: Engine.Changes?) = forgets(person, changes)
    }

    private var held = Vault.Held()
    private var isBusy = false
    private var turns = 0
    private val asked = mutableListOf<String?>()
    private val people = object : EngineKeeper.People {
        override fun held() = if (isBusy) throw IOException("busy") else held
        override val turn get() = turns
        override fun token(person: String, refused: String?): Engine.Token { asked += refused; return Engine.Token.Is("t${asked.size}") }
    }
    private val kept = object : EngineKeeper.Kept {
        override var persons = emptySet<String>()
        override var givenUp = emptySet<String>()
    }
    private val now = Executor { it.run() }
    private val waiting = mutableListOf<() -> Unit>()
    private val told = mutableListOf<String>()
    /** What is unsent, by the ids of the copies: files by their paths. And what comes in the last moment. */
    private val texts = mutableMapOf<String, Map<String, String>>()
    private val late = mutableMapOf<String, Map<String, String>>()
    private val folder = java.nio.file.Files.createTempDirectory("keeper").toFile()
    /** What the person says to each archive, and what was in it. */
    private var says = { FileSaver.Outcome.SAVED }
    private val offered = mutableListOf<Pair<String, Map<String, String>>>()
    private val exports = Exports(folder, { file, name ->
        offered += name to java.util.zip.ZipFile(file).use { zip -> zip.entries().toList().associate { it.name to zip.getInputStream(it).reader().readText() } }
        says()
    }, { TimeZone.getTimeZone("Pacific/Kiritimati") }) { Date(1_790_000_000_000) }
    /** 2026-09-21 14:13:20 in Greenwich. */
    private val day = "2026-09-22 04.13.20"
    private var keeper = start()

    private fun start(steps: Executor = now) = EngineKeeper(maker, people, kept, steps, now, now, exports, { _, work -> waiting += work }, { _, _ -> }, patience = 300).also {
        it.hearer = { space, state -> told += "$space $state" }
        it.seen("window", true)
    }

    private fun signIn(user: String?, device: String = "d-$user") {
        turns++
        held = Vault.Held(device, user, "refresh")
        keeper.isThere(Who(device, user, turn = turns))
    }
    private fun nobody() {
        turns++
        held = Vault.Held("d")
        keeper.isThere(Who(Who.NOBODY))
    }
    private fun reads(of: EngineKeeper = keeper) = of.answer("GET", "/device/api/x", emptyMap())?.body?.readBytes()?.decodeToString()
    private fun later() { while (waiting.isNotEmpty()) waiting.removeAt(0)() }
    private fun set(space: String, keep: Boolean, sure: Boolean = false): String {
        var said = "nothing"
        keeper.set(space, keep, sure) { result -> said = result.fold({ "ok" }, { (it as Refusal).code }) }
        return said
    }

    private val threads = Executors.newSingleThreadExecutor()
    @After fun over() {
        threads.shutdownNow()
        folder.deleteRecursively()
    }

    @Test fun thePageReadsFromTheEngineOfWhoeverIsSignedIn() {
        signIn("ann")
        assertEquals("ann /device/api/x", reads())
        nobody()
        assertNull(reads())
        assertEquals(emptyMap<String, Int>(), disk)
        assertEquals(emptySet<String>(), kept.persons)
    }

    @Test fun anotherPersonFindsNothingOfTheOneBefore() {
        signIn("ann")
        set("A", true)
        signIn("bob")
        assertEquals(listOf("open ann", "gone ann", "open bob"), did)
        assertEquals("bob /device/api/x", reads())
        assertEquals(emptyList<Engine.Space>(), engines.last().all)
        assertEquals(setOf("bob"), kept.persons)
    }

    @Test fun whatIsUnsentOfSomebodyElseStaysUnseenUntilTheyAreBack() {
        signIn("ann")
        disk["ann"] = 2
        signIn("bob")
        assertTrue(engines.first().isClosed)
        assertEquals("bob /device/api/x", reads())
        assertEquals(2, disk["ann"])
        assertEquals(setOf("ann", "bob"), kept.persons)
        // Sent, or given up, in the meantime.
        disk["ann"] = 0
        keeper.isThere(Who("d-bob", "bob", turn = turns))
        assertEquals(setOf("bob"), kept.persons)
    }

    @Test fun anAppThatWasEndedInASignOutBringsItToItsEnd() {
        signIn("ann")
        held = Vault.Held("d")
        keeper = start()
        keeper.isThere(Who(Who.NOBODY))
        assertEquals(emptyMap<String, Int>(), disk)
    }

    @Test fun `what a newer version of the app made is said once, is not tried again, and stays`() {
        disk["ann"] = 2
        damaged += "ann"
        isNewer = true
        var said = 0
        keeper.newer.hearer = { said++ }
        signIn("ann")
        assertEquals(listOf(1, true, false), listOf(said, keeper.newer.take(), keeper.newer.take()))
        assertNull(reads())
        repeat(3) { keeper.isThere(Who("d-ann", "ann", turn = turns)) }
        signIn("ann")
        assertEquals(listOf("ann"), tries)
        assertEquals(1, said)
        // Whoever comes instead has an engine, and nothing of hers goes for it.
        signIn("bob")
        assertEquals("bob /device/api/x", reads())
        assertEquals(2, disk["ann"])
        assertEquals(setOf("ann", "bob"), kept.persons)
        // It is hers again, and she has not been told since.
        signIn("ann")
        assertEquals(listOf(2, true), listOf(said, keeper.newer.take()))
        assertEquals(2, disk["ann"])
    }

    /** What a newer version of the app made for `ann`, with changes that are nowhere else. */
    private fun madeByNewer() {
        disk["ann"] = 2
        damaged += "ann"
        isNewer = true
        signIn("ann")
        ways.clear()
    }

    @Test fun `no way to sign out deletes what a newer version made, and each says why`() {
        madeByNewer()
        for (changes in listOf(null, Engine.Changes.SEND, Engine.Changes.EXPORT, Engine.Changes.DISCARD, Engine.Changes.EVERYTHING)) {
            ways.clear()
            assertEquals("$changes", "newer", leaves(changes))
            assertEquals("asked once: $changes", 1, ways.size)
            assertEquals(2, disk["ann"])
            assertEquals(setOf("ann") to emptySet<String>(), kept.persons to kept.givenUp)
        }
        assertEquals("not opened again", listOf("ann"), tries)
    }

    /** One unsent change that a newer version wrote, in an account that opens. */
    @Test fun `an engine that is open says it too, and stays`() {
        signIn("ann")
        disk["ann"] = 1
        engines.last().all = listOf(Engine.Space("i", "A", "ok", 1))
        damaged += "ann"
        isNewer = true
        for (changes in listOf(null, Engine.Changes.SEND, Engine.Changes.EXPORT, Engine.Changes.DISCARD, Engine.Changes.EVERYTHING)) {
            assertEquals("$changes", "newer", leaves(changes))
            assertEquals("ann /device/api/x", reads())
        }
        assertEquals(1, disk["ann"])
        assertEquals(1, engines.size)
        assertEquals(emptySet<String>(), kept.givenUp)
    }

    @Test fun `leaving it on the device asks the engine nothing, and it is there again after the update`() {
        madeByNewer()
        assertEquals("ok", leaves(Engine.Changes.LEAVE))
        nobody()
        keeper.left()
        signIn("bob")
        // Neither the end of the sign-in nor the next person takes it away.
        assertEquals(listOf<String>() to 2, ways to disk["ann"])
        assertEquals(setOf("bob") to emptySet<String>(), kept.persons to kept.givenUp)
        damaged -= "ann"
        isNewer = false
        // The updated app is another process.
        engines.last().isClosed = true
        keeper = start()
        signIn("ann")
        assertEquals("ann /device/api/x", reads())
        assertEquals(2, disk["ann"])
    }

    @Test fun `leaving it closes an engine that is open`() {
        signIn("ann")
        disk["ann"] = 1
        assertEquals("ok", leaves(Engine.Changes.LEAVE))
        assertTrue(engines.last().isClosed)
        nobody()
        keeper.left()
        assertEquals(emptyList<String>() to 1, ways to disk["ann"])
        assertEquals(emptySet<String>(), kept.persons)
    }

    /** Given up in an earlier start, before the newer version was there. */
    @Test fun `what was still to be deleted is not, once a newer version has made it`() {
        disk["ann"] = 2
        damaged += "ann"
        isNewer = true
        kept.persons = setOf("ann")
        kept.givenUp = setOf("ann")
        nobody()
        assertEquals(listOf("DISCARD"), ways)
        assertEquals(emptySet<String>() to emptySet<String>(), kept.persons to kept.givenUp)
        nobody()
        assertEquals(1, ways.size)
        assertEquals(2, disk["ann"])
    }

    @Test fun `an engine that does not open for another reason is no newer version`() {
        damaged += "ann"
        signIn("ann")
        keeper.isThere(Who("d-ann", "ann", turn = turns))
        assertEquals(listOf("ann", "ann"), tries)
        assertEquals(false, keeper.newer.take())
    }

    @Test fun nothingIsConcludedWhileItCannotBeSaidWhoIsThere() {
        signIn("ann")
        log.clear()
        // The keystore does not answer; the file cannot be read; a sign-in whose person is not known yet; one that is not finished.
        isBusy = true
        keeper.isThere(null)
        isBusy = false
        held = Vault.Held(isLost = true)
        keeper.isThere(null)
        held = Vault.Held("d2", null, "refresh")
        keeper.isThere(Who("d2"))
        assertEquals(emptyList<String>(), log)
        assertEquals(1, disk.size)
        // But nobody reads meanwhile.
        assertNull(reads())
    }

    @Test fun thePagesOwnSessionIsNotTheAppsPerson() {
        signIn("ann")
        keeper.isThere(Who(Who.OWN))
        assertNull(reads())
        assertEquals(1, disk.size)
    }

    @Test fun theSamePersonOnceMore() {
        signIn("ann")
        keeper.isThere(Who("d-ann", "ann", turn = turns))
        assertEquals(listOf("open ann"), did)
        signIn("ann", "another device")
        assertEquals(listOf("open ann", "again ann"), did)
    }

    /** The server has said what becomes of the copies, and the engine does it: an end alone deletes nothing here. */
    @Test fun anEndByTheServerLeavesTheEngineAsItIs() {
        signIn("ann")
        held = Vault.Held("d-ann", "ann", null, ended = Engine.End("expired", "keep"))
        keeper.isThere(Who(Who.NOBODY))
        assertEquals(listOf("open ann"), did)
        assertNull(reads())
        signIn("ann")
        assertEquals(listOf("open ann", "again ann"), did)
    }

    @Test fun aSignOutDeletesBeforeAnythingElseHappens() {
        signIn("ann")
        keeper.leave(Engine.Changes.SEND)
        assertEquals(emptyMap<String, Int>(), disk)
        assertNull(reads())
        // Whatever is said in between, no engine opens until it is over.
        keeper.isThere(Who("d-ann", "ann", turn = turns))
        assertEquals(1, engines.size)
        nobody()
        keeper.left()
        assertEquals(1, engines.size)
    }

    @Test fun aSignOutThatWouldLoseSomethingIsRefused() {
        signIn("ann")
        disk["ann"] = 1
        for (changes in listOf(null, Engine.Changes.SEND)) {
            assertEquals("unsent", (runCatching { keeper.leave(changes) }.exceptionOrNull() as Refusal).code)
            assertEquals("ann /device/api/x", reads())
        }
        keeper.leave(Engine.Changes.DISCARD)
        assertEquals(emptyMap<String, Int>(), disk)
    }

    private fun leaves(changes: Engine.Changes?) = runCatching { keeper.leave(changes) }.fold({ "ok" }, { (it as Refusal).code })

    @Test fun anEngineThatIsBrokenRefusesAndDeletesNothing() {
        signIn("ann")
        engines.last().all = listOf(Engine.Space("i", "A", "ok", 0))
        for (word in listOf("failed", "disk_full")) for (changes in listOf(null, Engine.Changes.SEND, Engine.Changes.EXPORT)) {
            engines.last().fails = word
            assertEquals("$word $changes", "failed", leaves(changes))
            assertEquals(1, disk.size)
            assertEquals("ann /device/api/x", reads())
        }
        engines.last().all = listOf(Engine.Space("i", "A", "ok", 0, aside = 1))
        assertEquals("unsent", leaves(Engine.Changes.SEND))
        // Who gives it up can always go.
        assertEquals("ok", leaves(Engine.Changes.DISCARD))
        assertTrue(engines.last().isClosed)
        assertEquals(emptyMap<String, Int>(), disk)
    }

    @Test fun whatWasGivenUpAndCouldNotBeDeletedGoesLater() {
        signIn("ann")
        disk["ann"] = 2
        engines.last().fails = "failed"
        isStuck = true
        assertEquals("ok", leaves(Engine.Changes.DISCARD))
        nobody()
        keeper.left()
        assertEquals(mapOf("ann" to 2), disk)
        isStuck = false
        keeper.isThere(Who(Who.NOBODY))
        assertEquals(emptyMap<String, Int>(), disk)
        assertEquals(emptySet<String>(), kept.persons + kept.givenUp)
    }

    /** Something was written since the person saw the list. */
    @Test fun whatThePersonWasNotShownIsNotDeleted() {
        signIn("ann")
        disk["ann"] = 2
        unseen += "ann"
        val before = did
        for (n in 1..2) assertEquals("unsent", leaves(Engine.Changes.DISCARD))
        assertEquals("asked once for each answer, and nothing by itself", listOf("DISCARD", "DISCARD"), ways)
        assertEquals("the engine goes on", before to false, did to engines.last().isClosed)
        assertEquals("ann /device/api/x", reads())
        assertEquals(mapOf("ann" to 2) to emptySet<String>(), disk to kept.givenUp)
        // They have seen it now.
        unseen.clear()
        assertEquals("ok", leaves(Engine.Changes.DISCARD))
        assertEquals(emptyMap<String, Int>(), disk)
    }

    @Test fun noneOfItIsDeletedWithoutAnOpenEngineEither() {
        kept.persons = setOf("ann")
        disk["ann"] = 1
        damaged += "ann"
        signIn("ann")
        ways.clear()
        assertEquals("unsent", leaves(Engine.Changes.DISCARD))
        assertEquals(listOf("DISCARD"), ways)
        assertEquals(mapOf("ann" to 1) to emptySet<String>(), disk to kept.givenUp)
    }

    /** The engine fails, is closed, and only then it is found that something is not as it was shown. */
    @Test fun anEngineThatFailsIsNotAWayAroundTheQuestion() {
        signIn("ann")
        disk["ann"] = 1
        unseen += "ann"
        engines.last().fails = "failed"
        assertEquals("unsent", leaves(Engine.Changes.DISCARD))
        assertEquals("there is one again", "ann /device/api/x", reads())
        assertEquals(mapOf("ann" to 1) to emptySet<String>(), disk to kept.givenUp)
        assertEquals(setOf("ann"), kept.persons)
    }

    @Test fun everythingIsSaidOnceAndNeverAgain() {
        kept.persons = setOf("ann")
        disk["ann"] = 1
        damaged += "ann"
        signIn("ann")
        ways.clear()
        isStuck = true
        assertEquals("who gives everything up can always go", "ok", leaves(Engine.Changes.EVERYTHING))
        assertEquals(listOf("EVERYTHING"), ways.take(1))
        nobody()
        keeper.left()
        assertTrue("$ways", ways.size > 1 && ways.drop(1).all { it == "DISCARD" })
        assertEquals(mapOf("ann" to 1), disk)
        // Without the first failure nothing is left.
        isStuck = false
        signIn("ann")
        assertEquals("ok", leaves(Engine.Changes.EVERYTHING))
        assertEquals(emptyMap<String, Int>(), disk)
    }

    private fun writes(): String {
        var said = "nothing"
        keeper.write("PUT", "/x", emptyMap(), " text".encodeToByteArray()) { result -> said = result.fold({ it.body.reader().readText() }, { (it as Refusal).code }) }
        return said
    }

    @Test fun thePageWritesToItsOwnEngineAndNotDuringASignOut() {
        assertEquals("failed", writes())
        signIn("ann")
        assertEquals("ann /x text", writes())
        engines.last().all = listOf(Engine.Space("i", "A", "ok", 1, name = "Work"))
        disk["ann"] = 1
        texts["i"] = mapOf("One.md" to "one")
        says = {
            assertEquals("failed", writes())
            assertEquals("it still reads", "ann /device/api/x", reads())
            FileSaver.Outcome.CANCELED
        }
        assertEquals("canceled", leaves(Engine.Changes.EXPORT))
        assertEquals("ann /x text", writes())
        keeper.isThere(Who(Who.OWN))
        assertEquals("failed", writes())
    }

    @Test fun anExportWaitsForWhatIsBeingWritten() {
        signIn("ann")
        val engine = engines.last()
        engine.all = listOf(Engine.Space("i", "A", "ok", 1, name = "Work"))
        val begun = CountDownLatch(1)
        engine.meanwhile = {
            begun.countDown()
            Thread.sleep(200)
            texts["i"] = mapOf("One.md" to "one")
        }
        val page = thread { writes() }
        begun.await(5, TimeUnit.SECONDS)
        assertEquals("ok", leaves(Engine.Changes.EXPORT))
        page.join()
        assertEquals(mapOf("Work/One.md" to "one"), offered.single().second)
    }

    @Test fun aSpaceIsExportedAndNothingDeleted() {
        signIn("ann")
        engines.last().all = listOf(Engine.Space("i", "A", "ok", 2, name = "Work/Home"), Engine.Space("j", "B", "ok", 1, name = "Other"))
        texts["i"] = mapOf("One.md" to "one", "Far/Two.md" to "two")
        fun exports(): String {
            var said = "nothing"
            keeper.export("A") { result -> said = result.fold({ "ok" }, { (it as Refusal).code }) }
            return said
        }
        for ((outcome, word) in listOf(FileSaver.Outcome.CANCELED to "canceled", FileSaver.Outcome.FAILED to "failed", FileSaver.Outcome.SAVED to "ok")) {
            says = { outcome }
            assertEquals(word, exports())
        }
        // The day is the device's.
        assertEquals("Work Home $day.zip" to mapOf("Work Home/One.md" to "one", "Work Home/Far/Two.md" to "two"), offered.last())
        assertEquals(1, disk.size)
        assertEquals(emptyList<File>(), File(folder, "out").listFiles()!!.toList())
        // Nothing is unsent, so nobody is asked.
        texts.clear()
        offered.clear()
        assertEquals("ok", exports())
        assertEquals(0, offered.size)
    }

    @Test fun aSignOutThatExportsDeletesOnlyOnceItIsSaved() {
        signIn("ann")
        disk["ann"] = 2
        engines.last().all = listOf(Engine.Space("i", "A", "ok", 1, name = "Work"), Engine.Space("j", "B", "ok", 1, name = "work"))
        texts["i"] = mapOf("One.md" to "one")
        texts["j"] = mapOf("One.md" to "two")
        for ((outcome, word) in listOf(FileSaver.Outcome.CANCELED to "canceled", FileSaver.Outcome.FAILED to "failed")) {
            says = { outcome }
            assertEquals(word, leaves(Engine.Changes.EXPORT))
            assertEquals(mapOf("ann" to 2), disk)
        }
        says = { FileSaver.Outcome.SAVED }
        assertEquals("ok", leaves(Engine.Changes.EXPORT))
        assertEquals("PetalBook $day.zip" to mapOf("Work/One.md" to "one", "work 2/One.md" to "two"), offered.last())
        assertEquals(emptyMap<String, Int>(), disk)
        // The engine wrote the same once more, which the person has.
        assertTrue(!exports.isWaiting)
    }

    @Test fun whatCameAfterTheFilesIsOfferedUntilItIsSaved() {
        signIn("ann")
        engines.last().all = listOf(Engine.Space("i", "A", "ok", 1, name = "Work"))
        texts["i"] = mapOf("One.md" to "one", "Two.md" to "two")
        late["i"] = mapOf("One.md" to "one, and more")
        assertEquals("ok", leaves(Engine.Changes.EXPORT))
        // The app is ended in between.
        exports.clear()
        offered.clear()
        for (outcome in listOf(FileSaver.Outcome.CANCELED, FileSaver.Outcome.FAILED)) {
            says = { outcome }
            keeper.saveLeft { assertEquals(outcome, it) }
            assertTrue(exports.isWaiting)
        }
        says = { FileSaver.Outcome.SAVED }
        keeper.saveLeft { assertNull(it) }
        assertEquals("PetalBook $day.zip" to mapOf("Work/One.md" to "one, and more"), offered.last())
        assertTrue(!exports.isWaiting)
    }

    /** What cannot be looked at first is not deleted. */
    @Test fun anExportWithoutAnOpenEngineDeletesNothingUnsent() {
        kept.persons = setOf("ann")
        disk["ann"] = 1
        held = Vault.Held("d", "ann", "refresh")
        assertEquals("unsent", leaves(Engine.Changes.EXPORT))
        assertEquals(1, disk["ann"])
    }

    /** The app was started with a keystore that does not answer, or with a file that cannot be read: no engine is open, and only it knows what is unsent. */
    @Test fun nobodyIsLetOutWhileItCannotBeSaidWhoIsThere() {
        kept.persons = setOf("ann")
        disk["ann"] = 1
        for (isLost in listOf(false, true)) {
            isBusy = !isLost
            held = if (isLost) Vault.Held(isLost = true) else Vault.Held("d", "ann", "refresh")
            keeper = start()
            keeper.isThere(null)
            for (changes in listOf(null, Engine.Changes.SEND, Engine.Changes.EXPORT)) assertEquals("$isLost $changes", "unsent", leaves(changes))
            assertEquals("who gives it up can always go", "ok", leaves(Engine.Changes.DISCARD))
            assertEquals("nor is it said whose that is", mapOf("ann" to 1), disk)
        }
        // Nobody has anything here.
        kept.persons = emptySet()
        assertEquals("ok", leaves(null))
        // It answers again.
        kept.persons = setOf("ann")
        isBusy = false
        held = Vault.Held("d", "ann", "refresh")
        assertEquals("unsent", leaves(Engine.Changes.SEND))
        disk["ann"] = 0
        assertEquals("ok", leaves(Engine.Changes.SEND))
        assertEquals(emptyMap<String, Int>(), disk)
    }

    /** The file can no longer be read, but the engine is open. */
    @Test fun anOpenEngineIsAskedAlsoWhereTheSignInCannotBeRead() {
        signIn("ann")
        disk["ann"] = 1
        held = Vault.Held(isLost = true)
        assertEquals("unsent", leaves(Engine.Changes.SEND))
        assertEquals("ok", leaves(Engine.Changes.DISCARD))
        assertEquals(emptyMap<String, Int>(), disk)
    }

    /** Held although nothing in it is unsent, as one whose space the server does not have any more: only the engine knows. */
    @Test fun aCopyThatIsHeldIsAskedAboutWithoutANetworkToo() {
        signIn("ann")
        disk["ann"] = 1
        engines.last().all = listOf(Engine.Space("i", "A", "readonly", 0))
        for (word in listOf("offline", "paused", "failed")) {
            engines.last().sends = word
            assertEquals(word, "unsent", (runCatching { keeper.leave(Engine.Changes.SEND) }.exceptionOrNull() as? Refusal)?.code)
            assertEquals("ann /device/api/x", reads())
        }
        // Nothing of the kind, and it does not matter that nothing can be sent.
        disk["ann"] = 0
        keeper.leave(Engine.Changes.SEND)
        assertEquals(emptyMap<String, Int>(), disk)
    }

    @Test fun whatCouldNotBeDeletedAtASignOutGoesLater() {
        signIn("ann")
        isStuck = true
        keeper.leave(Engine.Changes.SEND)
        nobody()
        keeper.left()
        assertEquals(setOf("ann"), kept.persons)
        // The next start, with nobody signed in.
        isStuck = false
        keeper = start()
        keeper.isThere(Who(Who.NOBODY))
        assertEquals(emptyMap<String, Int>(), disk)
        assertEquals(emptySet<String>(), kept.persons)
    }

    @Test fun whatCouldNotBeDeletedOfThePersonBeforeGoesLater() {
        signIn("ann")
        isStuck = true
        signIn("bob")
        assertEquals("bob /device/api/x", reads())
        assertEquals(setOf("ann", "bob"), kept.persons)
        isStuck = false
        keeper.isThere(Who("d-bob", "bob", turn = turns))
        assertEquals(setOf("bob"), disk.keys)
        assertEquals(setOf("bob"), kept.persons)
    }

    @Test fun aSignOutWithoutAnOpenEngine() {
        kept.persons = setOf("ann")
        disk["ann"] = 0
        held = Vault.Held("d", "ann", "refresh")
        keeper.leave(null)
        assertEquals(emptyMap<String, Int>(), disk)
        assertEquals(emptySet<String>(), kept.persons)
    }

    @Test fun aRequestAtTheStartWaitsForTheEngine() {
        keeper = start(threads)
        val hold = CountDownLatch(1)
        var got: String? = null
        val page = thread { got = reads() }
        threads.execute { hold.await(5, TimeUnit.SECONDS) }
        signIn("ann")
        hold.countDown()
        page.join()
        assertEquals("ann /device/api/x", got)
        // But not for ever.
        assertNull(reads(start()))
    }

    @Test fun aSpaceTheDeviceHasNoRoomForIsRefusedWithThatWord() {
        signIn("ann")
        for ((word, said) in listOf("disk_full" to "disk_full", "offline" to "failed")) {
            engines.last().fails = word
            assertEquals(said, set("A", keep = true))
        }
        engines.last().fails = null
    }

    @Test fun setAndListed() {
        assertEquals("failed", set("A", true))
        signIn("ann")
        assertEquals("ok", set("A", true))
        var all: List<Engine.Space>? = null
        keeper.list { all = it.getOrNull() }
        assertEquals(listOf("A"), all?.map { it.space })
        disk["ann"] = 1
        assertEquals("unsent", set("A", false))
        assertEquals("ok", set("A", false, sure = true))
        assertEquals("ok", set("A", false))
        engines.last().fails = "offline"
        assertEquals("failed", set("B", true))
    }

    @Test fun thePageHearsOfEachSpaceThatChanged() {
        signIn("ann")
        later()
        val engine = engines.last()
        val a = Engine.Space("1", "A", "making", 0, "1 of 9")
        engine.all = listOf(a, Engine.Space("2", "B", "ok", 0))
        // Many at once are one.
        repeat(5) { engine.changed() }
        assertEquals(1, waiting.size)
        later()
        assertEquals(listOf("A making", "B ok"), told)
        told.clear()
        engine.changed()
        later()
        assertEquals(emptyList<String>(), told)
        engine.all = listOf(a.copy(all = "2 of 9"))
        engine.changed()
        later()
        assertEquals(listOf("A making", "B removed"), told)
        // Of one whose page it is not any more nothing is said.
        told.clear()
        engine.all = emptyList()
        engine.changed()
        keeper.isThere(null)
        later()
        assertEquals(emptyList<String>(), told)
    }

    @Test fun pausedWithTheLastWindowAndResumedWithTheFirst() {
        signIn("ann")
        log.clear()
        keeper.seen("another window", true)
        keeper.seen("window", false)
        assertEquals(emptyList<String>(), log)
        keeper.seen("another window", false)
        keeper.seen("another window", false)
        keeper.seen("window", true)
        assertEquals(listOf("background", "front"), log)
        // One that opens while nobody looks is paused from the start.
        keeper.seen("window", false)
        log.clear()
        signIn("bob")
        assertEquals("background", log.last())
        assertNotNull(reads())
    }

    @Test fun aFreshTokenIsAskedForInPlaceOfTheLastOne() {
        signIn("ann")
        val token = engines.last().token
        assertEquals("t1", (token(false) as Engine.Token.Is).token)
        assertEquals("t2", (token(true) as Engine.Token.Is).token)
        assertEquals(listOf(null, "t1"), asked)
    }

    @Test fun theNetworkSaysWhatItCostsBeforeItIsBack() {
        val said = mutableListOf<String>()
        val watch = NetworkWatch({ said += "metered $it" }, { said += "back" })
        watch.available("wifi")
        assertEquals(emptyList<String>(), said)
        watch.says("wifi", isMetered = false, isGood = false)
        assertEquals(listOf("metered false", "back"), said)
        said.clear()
        // Signed in to the hotel's.
        watch.says("wifi", isMetered = false, isGood = true)
        watch.says("wifi", isMetered = false, isGood = true)
        assertEquals(listOf("metered false", "back", "metered false"), said)
        said.clear()
        watch.available("mobile")
        watch.says("wifi", isMetered = false, isGood = true)
        watch.lost("wifi")
        watch.says("mobile", isMetered = true, isGood = true)
        assertEquals(listOf("metered true", "back"), said)
        said.clear()
        watch.lost("mobile")
        watch.says("mobile", isMetered = false, isGood = true)
        assertEquals(emptyList<String>(), said)
    }
}
