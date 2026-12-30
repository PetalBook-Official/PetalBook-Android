package app.petalbook.android.update

import app.petalbook.android.update.Updates.Problem
import app.petalbook.android.update.Updates.Step
import java.io.File
import java.io.IOException
import kotlin.random.Random
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UpdatesTest {
    @get:Rule val temporary = TemporaryFolder()
    private val from = Publisher()
    @After fun close() = from.close()

    private val folder by lazy { File(temporary.root, "updates") }
    private val app = PackageSays("app.petalbook.android", 2, setOf("ours"))
    private val new = Random(3).nextBytes(3_000_000)
    private val newer = Random(4).nextBytes(50_000)
    /** What Android would read in a package. */
    private val says = mutableMapOf(Publisher.hash(new) to app.copy(code = 3), Publisher.hash(newer) to app.copy(code = 4))
    private var isMetered = false
    private var room = Long.MAX_VALUE / 4
    private var elapsed = 0L
    private val told = mutableListOf<Updates.State>()
    private lateinit var updates: Updates

    private val device = object : Updates.Device {
        override val system = 34
        override val abis = listOf("arm64-v8a")
        override fun isMetered() = this@UpdatesTest.isMetered
        override fun read(file: File) = says[Publisher.hash(file.readBytes())]
        override fun now() = 1_800_000_000_000
        override fun elapsed() = this@UpdatesTest.elapsed
        override fun changed() { told += updates.state }
        override fun log(what: String) {}
    }

    /** A start of the app. */
    private fun start(keys: List<ByteArray> = listOf(Publisher.raw(from.key)), running: PackageSays = app, channel: String = "stable"): Updates {
        updates = Updates(folder, running, "1.2.0", keys, channel, device, UpdateFetch(Publisher.ADDRESS, "test", { room }, from::connect), { it.run() }, { it.run() })
        updates.starts()
        return updates
    }
    private val state get() = updates.state
    private fun files() = folder.list().orEmpty().toSet() - setOf("state.json", "list.json")
    private fun packagesAsked() = from.asked.count { it.first.endsWith(".apk") }
    private fun installed(): List<Long> = buildList { updates.install({ _, offer -> add(offer.code) }) {} }

    @Test fun aNewVersionIsFoundFetchedAndReady() {
        from.publish(1, from.release(3, new), from.release(1, newer))
        start().look()
        assertEquals(Updates.State(Step.READY, "1.2.0", "1.3.0", null, 1_800_000_000_000, null, false), state)
        assertEquals(listOf(Step.NONE, Step.CHECKING, Step.DOWNLOADING, Step.READY), told.map { it.step }.distinct())
        assertEquals("told in hundredths at most", told.size, told.distinct().size)
        assertTrue(told.size < 110)
        assertEquals(setOf("3.apk"), files())
        assertEquals(listOf(3L), installed())
        assertEquals(mapOf("mode" to "self", "step" to "ready", "version" to "1.2.0", "next" to "1.3.0", "progress" to null, "checkedAt" to 1_800_000_000_000, "problem" to null, "metered" to false, "returnedFrom" to null), state.toMap())
    }

    /** The app asks every few seconds while a look is due, and a connection may hang far longer. */
    @Test fun oneLookAtATime() {
        val waiting = ArrayDeque<Runnable>()
        val slow = Updates(folder, app, "1.2.0", listOf(Publisher.raw(from.key)), "stable", device, UpdateFetch(Publisher.ADDRESS, "test", { room }, from::connect), { waiting += it }, { it.run() })
        updates = slow
        from.publish(1)
        val said = mutableListOf<String>()
        slow.known { said += "known" }
        slow.starts()
        assertEquals("not before the disk was read", emptyList<String>(), said)
        waiting.removeFirst().run()
        assertEquals(listOf("known"), said)
        for (who in listOf("a", "b", "c")) slow.look { said += who }
        slow.known { said += "at once" }
        assertEquals("a look does not hold up what is known", listOf("known", "at once"), said)
        assertEquals(1, waiting.size)
        waiting.removeFirst().run()
        assertEquals("one look answers everybody who asked", listOf("known", "at once", "a", "b", "c"), said)
        assertEquals(1, from.asked.size)
        slow.look()
        waiting.removeFirst().run()
        assertEquals(2, from.asked.size)
    }

    @Test fun nothingNewerIsNothing() {
        from.publish(1, from.release(2, new), from.release(1, newer))
        start().look()
        assertEquals(Step.NONE to null, state.step to state.next)
        assertEquals(0, packagesAsked())
        assertTrue(installed().isEmpty())
    }

    @Test fun aListThatIsNotOursChangesNothing() {
        from.publish(1, from.release(3, new), by = Publisher.newKey())
        start().look()
        assertEquals(Step.NONE to Problem.REFUSED, state.step to state.problem)
        assertNull(state.checkedAt)
        from.publish(1, from.release(3, new), domain = "petalbook-desktop-updates-v1\n")
        updates.look()
        assertEquals(Step.NONE to Problem.REFUSED, state.step to state.problem)
        assertEquals(0, packagesAsked())
    }

    @Test fun anOlderListIsRefusedWhicheverRecordIsLost() {
        from.publish(7)
        start().look()
        from.publish(6, from.release(3, new))
        fun isRefused() {
            start().look()
            assertEquals(Step.NONE to Problem.REFUSED, state.step to state.problem)
        }
        isRefused()
        File(folder, "state.json").delete()
        isRefused()
        from.publish(7)
        updates.look()
        File(folder, "list.json").delete()
        from.publish(6, from.release(3, new))
        isRefused()
        File(folder, "state.json").writeText("{")
        from.publish(7, from.release(3, new))
        start().look()
        assertEquals("the same number is no older one", Step.READY, state.step)
    }

    /** From the candidates to the release they led to: the lists are counted apart. */
    @Test fun eachChannelHasItsOwnNumber() {
        from.publish(40, channel = "beta")
        start(channel = "beta").look()
        assertNull(state.problem)
        from.publish(3, from.release(3, new), channel = "stable")
        updates.look()
        assertEquals(Step.NONE to Problem.REFUSED, state.step to state.problem)
        start().look()
        assertEquals(Step.READY, state.step)
        from.publish(39, channel = "beta")
        start(channel = "beta").look()
        assertEquals("nothing is forgotten on the way", Problem.REFUSED, state.problem)
        from.publish(2, channel = "stable")
        start().look()
        assertEquals(Problem.REFUSED, state.problem)
    }

    @Test fun aPackageThatIsNotTheAppsOwnIsDeletedAndNotFetchedAgain() {
        for (wrong in listOf(app.copy(code = 3, signers = setOf("other")), app.copy(code = 3, signers = setOf("ours", "other")), app.copy(code = 3, signers = emptySet()), app.copy(code = 3, name = "app.other"), app.copy(code = 2), app.copy(code = 1), app.copy(code = 4), null)) {
            folder.deleteRecursively()
            from.asked.clear()
            if (wrong == null) says.remove(Publisher.hash(new)) else says[Publisher.hash(new)] = wrong
            from.publish(1, from.release(3, new))
            start().look()
            assertEquals("$wrong", Step.NONE to Problem.REFUSED, state.step to state.problem)
            assertTrue("$wrong", files().isEmpty() && installed().isEmpty())
            updates.look()
            start().look()
            assertEquals("$wrong", 1, packagesAsked())
        }
        // Put right under the same number it is another package.
        from.publish(2, from.release(3, newer))
        says[Publisher.hash(newer)] = app.copy(code = 3)
        updates.look()
        assertEquals(Step.READY, state.step)
    }

    /** A list may name an old package under a new number: the package itself decides. */
    @Test fun nothingOlderIsEverInstalled() {
        from.publish(1, from.release(3, new))
        start().look()
        assertEquals(Step.READY, state.step)
        // Meanwhile a later version came another way.
        start(running = app.copy(code = 5))
        assertEquals(Step.NONE, state.step)
        assertTrue(files().isEmpty() && installed().isEmpty())
    }

    @Test fun aPackageThatWasChangedOnTheDiskIsNotInstalled() {
        from.publish(1, from.release(3, new))
        start().look()
        File(folder, "3.apk").run { writeBytes(readBytes().also { it[9]++ }) }
        assertTrue(installed().isEmpty())
        assertEquals(Step.NONE to Problem.REFUSED, state.step to state.problem)
        assertTrue(files().isEmpty())
        updates.look()
        assertEquals("the package of the list is as good as before", Step.READY to null, state.step to state.problem)
        File(folder, "3.apk").run { writeBytes(readBytes().also { it[9]++ }) }
        start()
        assertEquals("nor taken up at a start", Step.NONE, state.step)
    }

    @Test fun anAppKilledInTheMiddleGoesOn() {
        from.publish(1, from.release(3, new))
        from.breaksOff("PetalBook-1.3.0-android.apk", 2_000_000)
        start().look()
        assertEquals(Step.NONE to Problem.OFFLINE, state.step to state.problem)
        assertEquals(setOf("3.apk.part"), files())
        val there = File(folder, "3.apk.part").length()
        from.answers.clear()
        start().look()
        assertEquals(Step.READY, state.step)
        assertEquals("bytes=$there-", from.asked.last().second)
        // And once more, without a network: it is ready from what is on the device.
        from.answers["updates.json"] = { it.sendResponseHeaders(503, -1) }
        start()
        assertEquals(Step.READY to "1.3.0", state.step to state.next)
        updates.look()
        assertEquals(Step.READY to Problem.OFFLINE, state.step to state.problem)
        assertEquals(listOf(3L), installed())
    }

    @Test fun aFullDiskLeavesTheAppAsItIs() {
        from.publish(1, from.release(3, new))
        room = 1000
        start().look()
        assertEquals(Step.NONE to Problem.SPACE, state.step to state.problem)
        assertEquals(Updates.RETRY, updates.due())
        room = Long.MAX_VALUE / 4
        updates.look()
        assertEquals(Step.READY to null, state.step to state.problem)
        updates.install({ _, _ -> throw IOException("write failed: ENOSPC (No space left on device)") }) {}
        assertEquals("still there for later", Step.READY to Problem.SPACE, state.step to state.problem)
        updates.notInstalled(Problem.SPACE)
        repeat(5) { updates.notInstalled(Problem.SPACE) }
        assertEquals(Step.READY, state.step)
    }

    @Test fun aConnectionThatCostsWaitsForThePerson() {
        isMetered = true
        from.publish(1, from.release(3, new))
        start().look()
        assertEquals(Updates.State(Step.AVAILABLE, "1.2.0", "1.3.0", null, 1_800_000_000_000, null, true), state)
        assertEquals(0, packagesAsked())
        updates.seen()
        assertEquals(0, packagesAsked())
        updates.download()
        assertEquals(Step.READY, state.step)
    }

    @Test fun itIsFetchedOnceTheConnectionIsFree() {
        isMetered = true
        from.publish(1, from.release(3, new))
        start().look()
        isMetered = false
        updates.seen()
        assertEquals(Step.READY, state.step)
    }

    @Test fun itStopsWhereTheConnectionBeginsToCost() {
        from.publish(1, from.release(3, new))
        from.answers["PetalBook-1.3.0-android.apk"] = { isMetered = true; try { from.serve(it, new) } catch (_: IOException) {} }
        start().look()
        assertEquals(Triple(Step.AVAILABLE, true, null), Triple(state.step, state.isMetered, state.problem))
        val there = File(folder, "3.apk.part").length()
        assertTrue("$there", there in 1 until new.size)
        updates.download()
        assertEquals(Step.READY, state.step)
        assertEquals("bytes=$there-", from.asked.last().second)
    }

    @Test fun oneThatWasTakenOutIsDropped() {
        from.publish(1, from.release(3, new))
        start().look()
        from.publish(2)
        updates.look()
        assertEquals(Step.NONE to null, state.step to state.next)
        assertTrue(files().isEmpty() && installed().isEmpty())
    }

    @Test fun thereIsOnePackageAtMost() {
        val first = from.release(3, new)
        from.publish(1, first)
        start().look()
        from.publish(2, first, from.release(4, newer))
        updates.look()
        assertEquals("1.4.0", state.next)
        assertEquals(setOf("4.apk"), files())
        assertEquals(listOf(4L), installed())
        // The new version runs, and nothing of it is left.
        start(running = app.copy(code = 4))
        assertTrue(files().isEmpty())
        assertEquals(Step.NONE, state.step)
    }

    @Test fun anInstallationThatFailsIsTriedThreeTimes() {
        from.publish(1, from.release(3, new))
        start().look()
        repeat(2) {
            updates.notInstalled(Problem.FAILED)
            start()
            assertEquals(Step.READY, state.step)
        }
        updates.notInstalled(Problem.FAILED)
        assertEquals(Step.NONE to Problem.FAILED, state.step to state.problem)
        assertTrue(files().isEmpty())
        start().look()
        assertEquals(Step.NONE to null, state.step to state.problem)
        assertEquals(1, packagesAsked())
    }

    @Test fun afterAFailureItLooksSoonerAndThenLessAndLess() {
        start()
        assertEquals(Updates.FIRST, updates.due())
        val waits = List(7) { updates.look(); updates.due() / 60_000 }
        assertEquals(listOf(10L, 20, 40, 80, 160, 240, 240), waits)
        assertEquals(Problem.OFFLINE, state.problem)
        from.publish(1)
        updates.look()
        assertEquals(Updates.USUAL to null, updates.due() to state.problem)
        elapsed += Updates.USUAL + 5
        assertEquals(0L, updates.due())
        assertFalse(state.step == Step.CHECKING)
    }
}
