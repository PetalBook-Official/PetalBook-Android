package app.petalbook.android

import java.io.IOException
import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PushingTest {
    private var now = 1_000_000_000L

    private val google = object : PushAddresses {
        override var isPossible = true
        var isAway = false
        var number = 1
        var asked = 0
        override fun get(): String { asked++; if (isAway) throw IOException("away"); return "fid$number" }
        override fun giveUp() { check(isPossible); if (isAway) throw IOException("away"); number++ }
    }
    private val system = object : PushNotices {
        var standing = Standing.ON
        val list = mutableListOf<PushNotices.Shown>()
        val said = mutableListOf<String>()
        override fun standing() = standing
        override fun name() {}
        override fun post(one: Pushed.Notice, details: Pushed.Details?): Collection<String> {
            said += details?.title ?: one.sentence.orEmpty()
            list.removeAll { it.tag == one.replaces }
            list += PushNotices.Shown(one.replaces, one.id, now)
            return listOf(one.replaces)
        }
        /** What was just posted is not in Android's list yet. It can be taken away all the same. */
        var isLate = false
        override fun shown() = if (isLate) emptyList() else list.toList()
        override fun remove(tags: Collection<String>) { list.removeAll { it.tag in tags } }
    }
    private val store = object : PushStore {
        var keys: PushKeys? = null
        override fun read() = keys
        override fun write(keys: PushKeys) { this.keys = keys }
        override fun destroy() { keys = null }
    }
    private val kept = object : Pushing.Kept { override var state = Pushing.State() }
    private class Asked(val user: String, val method: String, val body: Map<String, String>?)
    private val asked = mutableListOf<Asked>()
    private var answers: () -> AppServer.Answer? = { AppServer.Answer(204) }
    private var who: Pushing.Sitting = Pushing.Sitting.Somebody("d1", "ann", 1)
    private var reminds: Reminders.Reminds? = null
    private var leaves = 0
    /** Runs at once, or holds what it is given. */
    private var isHeld = false
    private val held = ArrayDeque<Runnable>()
    private val steps = Executor { if (isHeld) held += it else it.run() }
    private val later = mutableListOf<Pair<Long, () -> Unit>>()
    private fun app() = Pushing(google, system, store, kept, { who }, { user, method, body -> asked += Asked(user, method, body); answers() }, { reminds }, { leaves++ }, steps, { wait, then -> later += wait to then }) { now }
    private var app = app()
    private fun asked() = asked.map { "${it.method} ${it.user} ${it.body?.get("address") ?: ""}".trim() }.also { asked.clear() }

    private fun came(vararg data: Pair<String, String>) = app.came(mapOf(*data)) { }
    private fun one(id: String, vararg more: Pair<String, String>) = came("n" to id, "g" to "shares", "s" to "New share or invitation", *more)

    // ---- What the server is told

    @Test fun theAddressIsToldAtEachStartAndWhenSomethingChanged() {
        app.look(); app.look()
        assertEquals(listOf("PUT ann fid1"), asked())
        val key = kept.state.told
        app = app()
        app.look()
        assertEquals("a new start", listOf("PUT ann fid1"), asked())
        assertEquals(key, kept.state.told)
        google.number = 7
        now += 60_000
        app.registered("fid7")
        assertEquals("Google has another one", listOf("PUT ann fid7"), asked())
        reminds = Reminders.Reminds("2027-01-15T08:00:00.123Z", 1_800_000_000_000)
        app.look()
        val body = asked.single().body!!
        assertEquals(listOf("fcm", "2027-01-15T08:00:00.123Z", "2027-01-15T08:00:00Z"), listOf(body["kind"], body["asOf"], body["until"]))
        assertEquals(PushKeys.text(store.keys!!.public) to PushKeys.text(store.keys!!.auth), body["key"] to body["auth"])
        assertEquals(1_800_000_000_000, app.until)
        assertEquals(1, leaves)
    }

    @Test fun googleHearsNothingBeforeSomebodyIsSignedInAndNoticesAreAllowed() {
        system.standing = Standing.UNASKED
        app.look()
        assertEquals("unasked", app.state())
        system.standing = Standing.ON
        for (one in listOf(Pushing.Sitting.Nobody, Pushing.Sitting.Unknown, Pushing.Sitting.Somebody("d1", null, 1))) { who = one; app.look() }
        assertEquals(0, google.asked)
        assertNull(store.keys)
        google.isPossible = false
        who = Pushing.Sitting.Somebody("d1", "ann", 1)
        app.look()
        assertEquals("unavailable", app.state())
        assertEquals(listOf(0, 0), listOf(google.asked, asked.size))
    }

    @Test fun afterALostAnswerTheServerIsToldAgainThoughNothingIsDifferent() {
        app.look()
        asked()
        // It took the DELETE, and nobody heard of it.
        answers = { null }
        system.standing = Standing.OFF
        app.look()
        assertEquals(listOf("DELETE ann"), asked())
        answers = { AppServer.Answer(204) }
        system.standing = Standing.ON
        app.look(); app.look()
        assertEquals("allowed again", listOf("PUT ann fid1"), asked())

        reminds = Reminders.Reminds("2027-01-15T08:00:00.123Z", 100)
        app.look()
        answers = { null }
        reminds = Reminders.Reminds("2027-01-15T08:00:00.123Z", 50)
        app.look()
        answers = { AppServer.Answer(204) }
        reminds = Reminders.Reminds("2027-01-15T08:00:00.123Z", 100)
        asked()
        app.look(); app.look()
        assertEquals("as it was before the lost answer", listOf("PUT ann fid1"), asked())
    }

    @Test fun withoutAnAnswerItIsTriedAgain() {
        for (answer in listOf(null, AppServer.Answer(500), AppServer.Answer(426), AppServer.Answer(429))) {
            answers = { answer }
            app.look()
            assertNull(kept.state.told)
        }
        assertEquals(4, asked().size)
        answers = { AppServer.Answer(204) }
        app.look()
        assertEquals(1, asked().size)
        assertEquals("on", app.state())
    }

    @Test fun aServerWithoutAKeySaysSoOnceForEachStart() {
        answers = { AppServer.Answer(409, mapOf("error" to "provider_not_configured")) }
        app.look(); app.look()
        assertEquals("unavailable", app.state())
        assertEquals(1, asked().size)
        answers = { AppServer.Answer(204) }
        app = app()
        app.look()
        assertEquals("on", app.state())
        assertEquals(1, asked().size)
        // The person's press asks once more, but not what is known.
        var done = 0
        app.enable { done++ }
        assertEquals(1 to 0, done to asked().size)
        kept.state = kept.state.copy(isRefused = true)
        app.enable { done++ }
        assertEquals(2 to 1, done to asked().size)
        assertEquals("on", app.state())
    }

    @Test fun turnedOffTheServerIsToldOnce() {
        app.look(); asked()
        system.standing = Standing.OFF
        app.look(); app.look()
        assertEquals(listOf("DELETE ann"), asked())
        assertEquals("off", app.state())
        assertNull(app.until)
        system.standing = Standing.ON
        app.look()
        assertEquals(listOf("PUT ann fid1"), asked())
    }

    /** A reminder said twice is a pity, one that is never said a fault. */
    @Test fun whileItIsNotKnownWhatTheServerTookThePhoneRemindsOfMore() {
        reminds = Reminders.Reminds("2027-01-15T08:00:00Z", 100_000)
        app.look()
        assertEquals(100_000L, app.until)
        answers = { null }
        reminds = Reminders.Reminds("2027-01-15T08:00:00Z", 50_000)
        app.look()
        assertEquals("the old one may hold", 100_000L, app.until)
        reminds = Reminders.Reminds("2027-01-15T08:00:00Z", 200_000)
        app.look()
        assertEquals("the new one may", 200_000L, app.until)
        reminds = Reminders.Reminds("2027-01-15T08:00:00Z", null)
        app.look()
        assertNull(app.until)
        answers = { AppServer.Answer(204) }
        reminds = Reminders.Reminds("2027-01-15T08:00:00Z", 50_000)
        app.look()
        assertEquals(50_000L, app.until)
    }

    // ---- Whose they are

    @Test fun withoutANetworkASignOutIsSilentAtOnce() {
        app.look(); one("n1"); asked()
        google.isAway = true
        isHeld = true
        app.clear()
        // Before anything else has run.
        assertNull(store.keys)
        assertEquals(0, system.list.size)
        who = Pushing.Sitting.Nobody
        one("n2")
        assertEquals(listOf("New share or invitation"), system.said)
        isHeld = false
        held.forEach { it.run() }
        assertTrue(kept.state.isStale)
        // The next person gets nothing before Google has given the address up, and then another one.
        who = Pushing.Sitting.Somebody("d2", "bob", 2)
        app.look()
        one("n3")
        assertEquals(1, system.said.size)
        assertEquals(emptyList<String>(), asked())
        google.isAway = false
        app.look()
        assertEquals(listOf("PUT bob fid2"), asked())
        one("n4")
        assertEquals(2, system.said.size)
    }

    @Test fun somebodyElseHasOtherKeysAndSeesNothingOfTheOneBefore() {
        app.look(); one("n1")
        val before = PushKeys.text(store.keys!!.bytes())
        // The app was ended in the middle of the sign-out: only the credential is another one.
        who = Pushing.Sitting.Somebody("d2", "bob", 1)
        one("n2")
        assertEquals(1, system.said.size)
        app.look()
        assertEquals(0, system.list.size)
        assertNotEquals(before, PushKeys.text(store.keys!!.bytes()))
        assertEquals("d2", kept.state.of)
        // The same person signs in anew.
        val again = PushKeys.text(store.keys!!.bytes())
        who = Pushing.Sitting.Somebody("d2", "bob", 2)
        app.look()
        assertNotEquals(again, PushKeys.text(store.keys!!.bytes()))
        assertEquals(listOf("PUT ann fid1", "PUT bob fid2", "PUT bob fid3"), asked())
    }

    @Test fun whatWasUnderWayAtTheSignOutIsNotKept() {
        answers = { app.clear(); AppServer.Answer(204) }
        app.look()
        assertNull(kept.state.of)
        assertNull(kept.state.told)
        assertNull(store.keys)
    }

    @Test fun nothingIsConcludedWhereItCannotBeSaidWhoIsThere() {
        app.look(); asked()
        who = Pushing.Sitting.Unknown
        app.look()
        assertNotNull(store.keys)
        one("n1")
        assertEquals(1, system.said.size)
    }

    // ---- What comes

    @Test fun withTheAppInFrontThePageIsToldAndNothingIsShown() {
        app.look()
        var told = 0
        app.front = { told++ }
        one("n1")
        assertEquals(1 to 0, told to system.said.size)
        app.front = null
        one("n1")
        assertEquals(1 to 1, told to system.said.size)
    }

    @Test fun whatIsReadGoes() {
        app.look()
        for (id in listOf("n1", "n2", "announcement:3")) one(id)
        one("")
        came("read" to "n1,announcement:3")
        assertEquals(listOf("n2", null), system.list.map { it.id })
        now += 61_000
        one("n5")
        app.keep(setOf("other"))
        assertEquals("one that came just now stays, and one without an id while something is unread", listOf(null, "n5"), system.list.map { it.id })
        app.keep(emptySet())
        assertEquals(listOf("n5"), system.list.map { it.id })
    }

    @Test fun aToDoIsKnownByItsMark() {
        app.look()
        val said = mutableListOf<Boolean>()
        val hears = { isIt: (String) -> Boolean -> said += listOf(isIt("t1"), isIt("t2")) }
        app.came(mapOf("n" to "n1", "g" to "reminders", "s" to "To-do reminder", "c" to store.keys!!.mark("todo:t1")), hears)
        assertEquals(listOf(true, false), said)
        app.came(mapOf("n" to "n2", "g" to "shares", "s" to "x", "c" to store.keys!!.mark("todo:t1")), hears)
        assertEquals(2, said.size)
    }

    @Test fun aLaterOneTakesThePlaceOfTheEarlier() {
        app.look()
        one("n1", "c" to "0011223344556677")
        one("n2", "c" to "0011223344556677")
        one("n3")
        assertEquals(listOf("n2", "n3"), system.list.map { it.id })
    }

    // ---- What must not go on, and what must not stay

    /** FirebaseMessaging 26.0.3: register() with a registration that is still good says FCM_REGISTERED once more, which is PushService.onRegistered. */
    @Test fun googleSayingTheAddressItHasEndsSomewhere() {
        isHeld = true
        val inner = google
        val loud = object : PushAddresses {
            override val isPossible = true
            override fun get(): String = inner.get().also { app.registered(it) }
            override fun giveUp() = inner.giveUp()
        }
        app = Pushing(loud, system, store, kept, { who }, { user, method, body -> asked += Asked(user, method, body); answers() }, { reminds }, { leaves++ }, steps, { wait, then -> later += wait to then }) { now }
        app.look()
        var runs = 0
        while (held.isNotEmpty() && runs < 1000) { held.removeFirst().run(); runs++ }
        assertEquals("told once", 1, asked.size)
        assertTrue("looked $runs times and goes on", runs < 1000)
    }

    /** Whatever it says, and however often. */
    @Test fun googleIsNotAskedTwiceWithinAMinute() {
        app.look()
        for (id in listOf("fid1", "token:fid1", "token:fid1", "token:fid1", "x", "y")) app.registered(id)
        assertEquals(1 to 1, google.asked to later.size)
        now += later.single().first
        later.removeAt(0).second()
        assertEquals("once more, for the one it said", 2, google.asked)
        app.registered("y"); app.look()
        assertEquals(2 to 0, google.asked to later.size)
        assertEquals("the server knows it", 1, asked().size)
        now += 86_400_000
        app.look()
        assertEquals(3, google.asked)
    }

    @Test fun afterAFailureGoogleIsAskedAgainByItself() {
        google.isAway = true
        app.look(); app.look(); app.look()
        assertEquals(1 to 1, google.asked to later.size)
        google.isAway = false
        now += 60_000
        later.removeAt(0).second()
        assertEquals(listOf("PUT ann fid1"), asked())
    }

    /** Ended after the state was written and before the keys and the notices went. */
    @Test fun aSignOutThatIsCutOffIsFinishedAtTheNextStart() {
        app.look(); one("n1")
        kept.state = Pushing.State(isStale = true)
        who = Pushing.Sitting.Nobody
        app = app()
        app.look()
        assertEquals("notices left, keys left", 0 to true, system.list.size to (store.keys == null))
    }

    @Test fun withoutGoogleThePhoneRemindsOfAll() {
        reminds = Reminders.Reminds("2027-01-15T08:00:00Z", 100_000)
        app.look()
        google.isPossible = false
        reminds = Reminders.Reminds("2027-01-16T08:00:00Z", null)
        app.look()
        assertEquals("unavailable", app.state())
        assertNull(app.until)
    }

    @Test fun withoutTheAddressTheNewListStillCounts() {
        reminds = Reminders.Reminds("2027-01-15T08:00:00Z", 100_000)
        app.look()
        app = app()
        google.isAway = true
        reminds = Reminders.Reminds("2027-01-16T08:00:00Z", null)
        app.look()
        assertNull(app.until)
    }

    @Test fun aNoticeThatAndroidDoesNotListYetGoesWithTheSignOut() {
        app.look()
        system.isLate = true
        one("n1")
        app.clear()
        system.isLate = false
        assertEquals(emptyList<String?>(), system.list.map { it.id })
    }

    /** A build without Google's ids over one that had them: the library cannot be started, and says so in its own way. */
    @Test fun whereGoogleIsNotPossibleItIsNotAskedToGiveUp() {
        app.look(); one("n1")
        google.isPossible = false
        who = Pushing.Sitting.Nobody
        app.clear(); app.look()
        assertEquals(0 to true, system.list.size to (store.keys == null))
        assertTrue(kept.state.isStale)
        google.isPossible = true
        app.look()
        assertEquals(false to 2, kept.state.isStale to google.number)
    }
}
