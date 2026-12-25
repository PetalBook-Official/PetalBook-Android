package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OutsideTest {
    private val server = FakeServer().works().on("/api/app/signin/code") { AppServer.Answer(204, null, listOf(FakeServer.cookie("signin-u1"))) }
    private val jar = FakeJar()
    private var now = 0L
    private val app = AppSignIn(server, Account(server, Vault(Memory())) { now }, jar, FakeMade()) { now }
    /** What waits for the server, where a test wants it to. */
    private var waiting: MutableList<() -> Unit>? = null
    private val outside = Outside(app, { work -> waiting?.add(work) ?: work() }, { it() }) { now }

    private inner class Screen(val hasBrowser: Boolean = true) : Outside.Window {
        val opened = mutableListOf<String>()
        var closed = 0
        var looks = 0
        var timer: Pair<Long, () -> Unit>? = null
        override fun open(url: String): Boolean { opened += url; return hasBrowser }
        override fun close() { closed++ }
        override fun after(milliseconds: Long, work: () -> Unit): () -> Unit {
            val mine = now + milliseconds to work
            timer = mine
            return { if (timer === mine) timer = null }
        }
        override fun looksAgain() { looks++ }
        var saidUnsupported = 0
        override fun saysUnsupported() { saidUnsupported++ }
        fun pass(milliseconds: Long) { now += milliseconds; timer?.takeIf { it.first <= now }?.let { timer = null; it.second() } }
        fun back(more: String = "code=c", state: String = Regex("state=([^&]+)").find(opened.last())!!.groupValues[1]) = "$OURS${ProviderRequest.CALLBACK}?$more&state=$state&iss=$OURS"
    }

    private var screen = Screen().also { outside.window = it }
    private val said = mutableListOf<Map<String, Any?>>()
    private var isPageThere = true
    private fun begin(way: AppSignIn.Way = AppSignIn.Way("acme")) = outside.begin(way) { if (isPageThere) said += it; isPageThere }
    private fun failed(code: String?) = AppSignIn.failed(code)
    private val canceled = mapOf("result" to "canceled")

    @Test fun thereAndBack() {
        begin()
        outside.left()
        assertTrue(outside.takes(screen.back()))
        outside.returned()
        assertEquals(listOf(mapOf("result" to "signedIn")), said)
        assertEquals("signin-u1", jar.session)
        assertNull(screen.timer)
        // Once.
        assertFalse(outside.takes(screen.back()))
        assertEquals(1, server.to("/api/app/signin/code").size)
    }

    @Test fun aServerWithoutASignInForAppsHasNoProvidersForThem() {
        server.off("/api/app/signin").on("/api/app/signin") { FakeServer.no(404, "not_found") }
        begin()
        assertEquals(listOf(canceled), said)
        assertEquals(1, screen.saidUnsupported)
        assertTrue(screen.opened.isEmpty())
    }

    @Test fun anOrganizationThatThePersonHasLeft() {
        begin()
        outside.takes(screen.back())
        app.finish()
        server.off("/api/app/signin").on("/api/app/signin") { FakeServer.no(404, "not_found") }
        begin(AppSignIn.Way("acme", tenant = "acme", isAgain = true))
        assertEquals(failed("not_found"), said.last())
        assertEquals(0, screen.saidUnsupported)
    }

    @Test fun whatNobodyAskedForChangesNothing() {
        assertFalse(outside.takes("$OURS${ProviderRequest.CALLBACK}?code=c&state=s&iss=$OURS"))
        begin()
        outside.left()
        for (address in listOf(screen.back(state = "forged"), screen.back("error=access_denied", "forged"), "https://evil.test/", "")) assertFalse(outside.takes(address))
        assertTrue(said.isEmpty())
        assertEquals(0, screen.closed)
        assertTrue(outside.takes(screen.back()))
    }

    @Test fun closingTheBrowser() {
        begin()
        // It is on its way: that the app is in front says nothing yet.
        outside.returned()
        assertTrue(said.isEmpty())
        outside.left()
        outside.returned()
        assertEquals(listOf(canceled), said)
        assertNull(app.attempt)
        assertFalse(outside.takes(screen.back()))
    }

    @Test fun theCodeIsOnItsWayAsTheAppComesToTheFront() {
        begin()
        outside.left()
        waiting = mutableListOf()
        outside.takes(screen.back())
        outside.returned()
        outside.answered(null)
        assertTrue(said.isEmpty())
        waiting!!.forEach { it() }
        assertEquals(listOf(mapOf("result" to "signedIn")), said)
    }

    @Test fun noBrowserAndNoTimeLeft() {
        outside.window = Screen(hasBrowser = false)
        begin()
        assertEquals(failed(null), said.last())
        screen = Screen().also { outside.window = it }
        begin()
        screen.pass(Outside.TO_OPEN)
        assertEquals(failed(null), said.last())
        begin()
        outside.left()
        screen.pass(Outside.TO_OPEN)
        assertEquals(2, said.size)
        screen.pass(Outside.TO_RETURN)
        assertEquals(failed("expired"), said.last())
        assertNull(app.attempt)
    }

    @Test fun anotherOneOrASignOutEndsIt() {
        begin()
        begin()
        assertEquals(listOf(canceled), said)
        outside.cancel()
        assertEquals(listOf(canceled, canceled), said)
        assertFalse(outside.takes(screen.back()))
        assertNull(jar.session)
    }

    @Test fun theServerRefusesOrTheBrowserFails() {
        begin()
        outside.takes(screen.back("error=provider_unavailable"))
        assertEquals(failed("provider_unavailable"), said.last())
        begin()
        outside.answered("")
        assertEquals(failed(null), said.last())
    }

    // ---- Android has taken the window away meanwhile

    private fun windowGoes() { outside.window = null; isPageThere = false }

    @Test fun whatComesBackIsKeptUntilThereIsAWindow() {
        begin()
        outside.left()
        windowGoes()
        assertTrue(outside.takes(screen.back()))
        assertEquals("signin-u1", jar.session)
        // The new page may have been opened before that was there, so it looks once more.
        val new = Screen().also { outside.window = it }
        outside.returned()
        assertEquals(1, new.looks)
        assertEquals(mapOf("result" to "done"), app.finish())
        Screen().also { outside.window = it }.run { assertEquals(0, looks) }
    }

    @Test fun aNewWindowDoesNotEndWhatIsAlreadyBack() {
        begin()
        outside.left()
        windowGoes()
        waiting = mutableListOf()
        assertTrue(outside.takes(screen.back()))
        now += Outside.TO_RETURN
        val new = Screen().also { outside.window = it }
        assertNull(new.timer)
        waiting!!.toList().forEach { it() }
        assertEquals(1, new.looks)
    }

    @Test fun orItComesWhenTheNewWindowIsThere() {
        begin()
        outside.left()
        val address = screen.back()
        windowGoes()
        now += 1000
        val new = Screen().also { outside.window = it }
        assertEquals(Outside.TO_RETURN, new.timer!!.first)
        // Of an Auth Tab the system gives it to the window, first of all.
        outside.answered(address)
        outside.returned()
        assertEquals(1, new.looks)
        assertNull(new.timer)
    }

    @Test fun orThePersonClosedIt() {
        begin()
        outside.left()
        windowGoes()
        val new = Screen().also { outside.window = it }
        outside.returned()
        assertEquals(0, new.looks)
        assertNull(app.attempt)
        assertFalse(outside.takes(screen.back()))
    }

    @Test fun provingWhoOneIsNeedsNoNewLook() {
        app.begin(false)
        app.answer("POST", "/api/login", null, emptyMap(), "{}".toByteArray())
        app.finish()
        server.off("/api/app/signin/code").on("/api/app/signin/code") { AppServer.Answer(204) }
        begin(AppSignIn.Way("acme", link = "ticket"))
        outside.left()
        windowGoes()
        outside.takes(screen.back())
        assertEquals(0, Screen().also { outside.window = it }.looks)
    }
}
