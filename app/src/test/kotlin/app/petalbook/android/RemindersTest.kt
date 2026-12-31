package app.petalbook.android

import java.io.File
import java.util.concurrent.Executors
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RemindersTest {
    // ---- What a page hands over

    private val good = mapOf("id" to "aZ09_-", "at" to "2027-01-15T16:00:00+08:00", "title" to "浇花", "body" to "", "path" to "/s/a/p/b")
    private fun read(vararg items: Map<String, Any?>): Any? = try { Reminder.read(items.toList()) } catch (e: Refusal) { e.code }

    @Test fun aListIsRead() {
        assertEquals(emptyList<Reminder>(), read())
        assertEquals(listOf(Reminder("aZ09_-", 1_800_000_000_000, "浇花", "", "/s/a/p/b")), read(good))
        for (same in listOf("2027-01-15T08:00:00Z", "2027-01-15T08:00:00.000Z", "2027-01-15T08:00:00.000000Z", "2027-01-15T00:00:00-08:00"))
            assertEquals(1_800_000_000_000, (read(good + ("at" to same)) as List<*>).map { (it as Reminder).at }.single())
        // By signs as a person counts them, not by halves of one.
        for (of in listOf("title", "body")) assertEquals(1, (read(good + (of to "🌼".repeat(200))) as List<*>).size)
        assertEquals(100, (read(*Array(100) { good + ("id" to "t$it") }) as List<*>).size)
    }

    @Test fun anythingElseIsRefusedWhole() {
        val long = "x".repeat(201)
        val wrong = listOf<Pair<String, List<Any?>>>(
            "id" to listOf(null, "", "a.b", "ä", "a b", "a".repeat(65), 1),
            "at" to listOf(null, "", "2027-01-15", "2027-01-15T08:00:00", "2027-01-15T08:00Z", "2027-02-30T08:00:00Z", "2027-01-15T25:00:00Z", 1_800_000_000),
            "title" to listOf(null, "", long, 1), "body" to listOf(null, long),
            "path" to listOf(null, "", "todos", "//elsewhere.example", "/api/me", "https://elsewhere.example/", "/s/" + "x".repeat(498)),
        )
        for ((name, values) in wrong) for (value in values) assertEquals("$name $value", "denied", read(good + ("id" to "other"), good + (name to value)))
        assertEquals("denied", read(good, good))
        assertEquals("denied", read(*Array(101) { good + ("id" to "t$it") }))
        for (items in listOf(null, good, "x", listOf("x"))) assertEquals("denied", try { Reminder.read(items) } catch (e: Refusal) { e.code })
    }

    // ---- What becomes of it

    private var now = 1_800_000_000_000
    private val start = now
    private val minute = 60_000L
    private fun one(id: String, after: Long, title: String = id) = Reminder(id, start + after * minute, title, "Home", "/s/a/p/$id")

    @get:Rule val folder = TemporaryFolder()
    private val steps = Executors.newSingleThreadExecutor()
    @After fun ends() { steps.shutdown() }

    /** The system's part, in memory. */
    private inner class System : Notices {
        var standing = Standing.ON
        /** What the person will say to the question. */
        var says = Standing.ON
        var asked = 0
        val posted = mutableListOf<String>()
        val shown = mutableSetOf<String>()
        var alarm: Long? = null
        override fun standing() = standing
        override val isExact = true
        override fun post(one: Due) {
            posted += one.key
            shown += one.key
        }
        override fun shown() = shown.toSet()
        override fun remove(key: String) { shown -= key }
        override fun wake(at: Long?) { alarm = at }
        override var isAsked = false
    }
    private val system = System()
    private val files by lazy { File(folder.root, "reminders") }
    private fun reminders() = Reminders(files, system, steps, { now }, { until }) { told++ }
    private val reminders by lazy(::reminders)
    /** From when on the server reminds. */
    private var until: Long? = null
    private var told = 0
    private fun settled() { steps.submit {}.get() }

    private fun Reminders.gets(place: Place, vararg list: Reminder, ask: Boolean = false): Any? {
        var said: Result<Reminders.Answer>? = null
        set(place, list.toList(), null, if (ask) ({ done ->
            system.asked++
            system.standing = system.says
            done()
        }) else null) { said = it }
        settled()
        return said!!.fold({ it.notices }, { (it as Refusal).code })
    }
    private fun at(after: Long, reminders: Reminders = this.reminders) {
        now = start + after * minute
        reminders.look()
        settled()
    }
    private fun posted() = system.posted.map { it.split('.')[1] + "." + it.split('.')[2] }.also { system.posted.clear() }

    @Test fun oneAlarmStandsForTheNextOfBothPlaces() {
        reminders.gets(Place.LOCAL, one("b", 20), one("c", 30))
        assertEquals(start + 20 * minute, system.alarm)
        reminders.gets(Place.ACCOUNT, one("x", 10))
        assertEquals(start + 10 * minute, system.alarm)
        at(10)
        assertEquals(listOf("account.x"), posted())
        assertEquals(start + 20 * minute, system.alarm)
        // Late, as without the permission: all that is due, soonest first.
        at(45)
        assertEquals(listOf("local.b", "local.c"), posted())
        assertNull(system.alarm)
        at(46)
        assertEquals(emptyList<String>(), posted())
    }

    @Test fun aListTakesThePlaceOfTheOneBeforeInItsPlaceAlone() {
        reminders.gets(Place.LOCAL, one("a", 10), one("b", 20))
        reminders.gets(Place.ACCOUNT, one("x", 15))
        reminders.gets(Place.LOCAL, one("b", 25))
        assertEquals(start + 15 * minute, system.alarm)
        reminders.gets(Place.ACCOUNT)
        assertEquals(start + 25 * minute, system.alarm)
        reminders.gets(Place.LOCAL)
        assertNull(system.alarm)
    }

    @Test fun theSameInBothPlacesIsOneNotice() {
        reminders.gets(Place.LOCAL, one("a", 10, "Water"), one("b", 10, "Other"))
        reminders.gets(Place.ACCOUNT, one("x", 10, "Water").run { copy(at = at + 5_000) })
        at(11)
        assertEquals(listOf("local.b", "account.x"), posted())
        // Without the account the other one stays, and what was said is not said again.
        reminders.clear(Place.ACCOUNT)
        settled()
        assertEquals(emptyList<String>(), posted())
    }

    @Test fun whatWasShownBeforeItWasCopiedStaysAndIsNotSaidAgain() {
        reminders.gets(Place.LOCAL, one("a", 10, "Water"))
        at(10)
        posted()
        reminders.gets(Place.ACCOUNT, one("x", 10, "Water"))
        assertEquals(emptyList<String>(), posted())
        assertEquals(1, system.shown.size)
    }

    @Test fun nothingIsSaidTwiceAlsoByAnAppThatWasEnded() {
        reminders.gets(Place.LOCAL, one("a", 10))
        at(10)
        assertEquals(listOf("local.a"), posted())
        val next = reminders()
        // Done, and at once open again.
        next.gets(Place.LOCAL)
        next.gets(Place.LOCAL, one("a", 10))
        assertEquals(emptyList<String>(), posted())
        // And if somebody sets the clock back.
        at(5, next)
        at(11, next)
        assertEquals(emptyList<String>(), posted())
        // With another time it is another one.
        next.gets(Place.LOCAL, one("a", 15))
        at(15, next)
        assertEquals(listOf("local.a"), posted())
    }

    @Test fun oneMissedWhileThePhoneWasOffComesAtTheNextStart() {
        reminders.gets(Place.LOCAL, one("a", 10), one("b", 2000))
        at(600, reminders())
        assertEquals(listOf("local.a"), posted())
        assertEquals(start + 2000 * minute, system.alarm)
    }

    @Test fun aTimeThatHadPassedWhenItCameIsNotSaid() {
        // As with a list of a phone that was moved: the one before has said it.
        reminders.gets(Place.LOCAL, one("old", -300), one("a", 10))
        assertEquals(emptyList<String>(), posted())
        // One that was set for this very minute is.
        now = start + 30_000
        reminders.gets(Place.LOCAL, one("a", 10), one("soon", 0))
        assertEquals(listOf("local.soon"), posted())
    }

    @Test fun aNoticeOfWhatIsNotInTheListAnyMoreGoes() {
        reminders.gets(Place.LOCAL, one("a", 10), one("b", 10))
        reminders.gets(Place.ACCOUNT, one("x", 10))
        at(10)
        assertEquals(3, system.shown.size)
        reminders.gets(Place.LOCAL, one("b", 10))
        assertEquals(setOf("local.b", "account.x"), system.shown.map { it.split('.').drop(1).take(2).joinToString(".") }.toSet())
        reminders.gets(Place.LOCAL, one("b", 40))
        assertEquals(1, system.shown.size)
    }

    @Test fun aSignOutTakesTheAccountsAlone() {
        reminders.gets(Place.LOCAL, one("a", 20))
        reminders.gets(Place.ACCOUNT, one("x", 5), one("y", 10))
        at(5)
        posted()
        val stands = java.util.concurrent.CountDownLatch(1)
        steps.execute { stands.await() }
        reminders.clear(Place.ACCOUNT)
        // At once, whatever is under way: the app may be ended the next moment.
        assertEquals(setOf("local"), files.list()!!.toSet() - "said")
        stands.countDown()
        settled()
        assertEquals(emptySet<String>(), system.shown)
        assertEquals(start + 20 * minute, system.alarm)
        at(20)
        assertEquals(listOf("local.a"), posted())
    }

    @Test fun theQuestionComesOnlyWhenATimeWasSetAndOnlyWhileItWasNeverAnswered() {
        system.standing = Standing.UNASKED
        system.says = Standing.OFF
        assertEquals(Standing.UNASKED, reminders.gets(Place.LOCAL, one("a", 10)))
        reminders.look()
        settled()
        assertEquals(0, system.asked)
        assertEquals(Standing.OFF, reminders.gets(Place.LOCAL, one("a", 10), ask = true))
        assertEquals(Standing.OFF, reminders.gets(Place.LOCAL, one("a", 10), ask = true))
        assertEquals(1, system.asked)
    }

    @Test fun whereTheQuestionWasPutBeforeAndOnlyWipedAwayASetTimeDoesNotBringItAgain() {
        system.standing = Standing.UNASKED
        system.isAsked = true
        assertEquals(Standing.UNASKED, reminders.gets(Place.ACCOUNT, one("x", 10), ask = true))
        assertEquals(Standing.UNASKED, reminders.gets(Place.LOCAL, one("a", 20), ask = true))
        assertEquals(0, system.asked)
    }

    @Test fun whatCameDueWhileNoticesWereOffDoesNotComeInAHeapLater() {
        reminders.gets(Place.LOCAL, one("a", 10), one("b", 20))
        system.standing = Standing.OFF
        at(10)
        system.standing = Standing.ON
        at(12)
        assertEquals(emptyList<String>(), posted())
        at(20)
        assertEquals(listOf("local.b"), posted())
    }

    @Test fun whileTheQuestionStandsTheRestWaitsInItsOrder() {
        system.standing = Standing.UNASKED
        lateinit var done: () -> Unit
        val stands = java.util.concurrent.CountDownLatch(1)
        val said = java.util.Collections.synchronizedList(mutableListOf<String>())
        reminders.set(Place.LOCAL, listOf(one("a", 1)), null, { then ->
            done = then
            stands.countDown()
        }) { said += "a ${it.getOrThrow().notices}" }
        stands.await()
        reminders.set(Place.LOCAL, listOf(one("a", 1), one("b", 5)), null, null) { said += "b ${it.getOrThrow().notices}" }
        // Its time comes, and it is not given up for it.
        now = start + minute
        var isOver = false
        reminders.look { isOver = true }
        assertTrue("whoever woke the app does not wait for the person", isOver)
        assertEquals(emptyList<String>(), said)
        system.standing = Standing.ON
        done()
        settled()
        assertEquals(listOf("a ON", "b ON"), said)
        assertEquals(listOf("local.a"), posted())
        assertEquals(start + 5 * minute, system.alarm)
    }

    @Test fun aListThatCannotBeKeptIsRefusedAndTheOneBeforeHolds() {
        reminders.gets(Place.LOCAL, one("a", 10))
        // Nothing can take its place there.
        File(files, "account").apply { mkdirs() }.resolve("x").createNewFile()
        assertEquals("failed", reminders.gets(Place.ACCOUNT, one("x", 5), ask = true))
        assertEquals(0, system.asked)
        assertEquals(start + 10 * minute, system.alarm)
    }

    @Test fun withoutAListNothingIsMadeOrAsked() {
        reminders.look()
        reminders.clear(Place.ACCOUNT)
        settled()
        assertTrue(!files.exists())
    }

    @Test fun aFileThatIsDamagedIsNone() {
        reminders.gets(Place.LOCAL, one("a", 10))
        reminders.gets(Place.ACCOUNT, one("x", 20))
        File(files, "local").writeBytes(byteArrayOf(0, 0, 0, 1, 127, -1, -1, -1))
        File(files, "said").writeText("?")
        at(1, reminders())
        assertEquals(start + 20 * minute, system.alarm)
    }

    @Test fun aTapLeadsToTheToDoThatTheListHasNow() {
        reminders.gets(Place.LOCAL, one("a", 10))
        at(10)
        val key = system.posted.single()
        assertEquals(Place.LOCAL to "/s/a/p/a", reminders.target(key))
        // Its page was moved since.
        reminders.gets(Place.LOCAL, one("a", 10).copy(path = "/todos"))
        assertEquals(Place.LOCAL to "/todos", reminders.target(key))
        reminders.gets(Place.LOCAL)
        // Of another app, or of one that is done: it leads nowhere.
        for (none in listOf(key, "", "reminder.local.a", null)) assertNull(reminders.target(none))
    }

    @Test fun onlyAnAnswerIsAnAnswer() {
        assertEquals(Standing.ON, Standing.of(isAllowed = true, isAnswered = false))
        assertEquals(Standing.OFF, Standing.of(isAllowed = false, isAnswered = true))
        assertEquals(Standing.UNASKED, Standing.of(isAllowed = false, isAnswered = false))
    }

    // ---- With the server's own reminders of the account

    private fun handOver(asOf: String?, vararg list: Reminder) {
        reminders.set(Place.ACCOUNT, list.toList(), asOf, null) { it.getOrThrow() }
        settled()
    }

    @Test fun theServerIsToldWhatThePhoneRemindsOf() {
        assertNull(reminders.reminds())
        handOver("2027-01-15T08:00:00.123Z", one("a", 10), one("b", 20))
        assertEquals(Reminders.Reminds("2027-01-15T08:00:00.123Z", null), reminders().reminds())
        assertEquals(1, told)
        // As many as a page hands over: there may be more.
        handOver("2027-01-15T08:01:00Z", *Array(100) { one("t$it", it + 1L) })
        assertEquals(Reminders.Reminds("2027-01-15T08:01:00Z", start + 100 * minute), reminders.reminds())
        // A list without a time says nothing, and that of this device is nobody's business.
        handOver(null, one("a", 10))
        assertNull(reminders.reminds())
        val before = told
        reminders.gets(Place.LOCAL, one("x", 1))
        assertEquals(before, told)
        handOver("2027-01-15T08:02:00Z", one("a", 10))
        reminders.clear(Place.ACCOUNT)
        assertNull(reminders.reminds())
    }

    @Test fun whatTheServerRemindsOfThePhoneDoesNot() {
        until = start + 20 * minute
        handOver("2027-01-15T08:00:00Z", one("a", 10), one("b", 20), one("c", 30))
        reminders.gets(Place.LOCAL, one("x", 25))
        at(10)
        assertEquals(listOf("account.a"), posted())
        assertEquals("not the account's at 20", start + 25 * minute, system.alarm)
        at(30)
        assertEquals(listOf("local.x"), posted())
        assertNull(system.alarm)
        // There is room for all of them now, and what the server has said is not said once more.
        until = null
        handOver("2027-01-15T08:30:00Z", one("a", 10), one("b", 20), one("c", 30), one("d", 40))
        at(40)
        assertEquals(listOf("account.d"), posted())
    }

    @Test fun aToDoThatTheServerSaysIsOneNotice() {
        handOver("2027-01-15T08:00:00Z", one("a", 10), one("b-1x", 10), one("a-2y", 70), one("c", 10))
        reminders.gets(Place.LOCAL, one("a", 10, "of this device"))
        // The alarm is late, and the server was first.
        now = start + 10 * minute
        reminders.isSaid { it == "a" }
        settled()
        assertEquals("the other ones come", listOf("account.b-1x", "account.c", "local.a"), posted())
        // The phone was first.
        reminders.isSaid { it == "b" }
        settled()
        assertEquals(setOf("a", "c"), system.shown.map { it.split('.')[2] }.toSet())
        at(70)
        assertEquals("another time of it is another reminder", listOf("account.a-2y"), posted())
    }
}
