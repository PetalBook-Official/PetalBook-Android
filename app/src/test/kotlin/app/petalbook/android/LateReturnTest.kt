package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LateReturnTest {
    private val server = FakeServer().works()
    private val file = Memory()
    private val jar = FakeJar()
    private val made = FakeMade()
    private var now = 1_000_000L
    private val app = AppSignIn(server, Account(server, Vault(file)) { now }, jar, made) { now }
    private val outside = Outside(app, { it() }, { it() }) { now }
    private val late = LateReturn(OURS) { now }
    private val back = "$OURS${ProviderRequest.CALLBACK}"
    private val used = "$back?code=c&state=s&iss=$OURS"

    @Test fun toNoSignInAtAll() {
        // Android has ended the app: nothing of it is there yet.
        assertTrue(late.comes(used, null, null))
        assertTrue(late.take())
        assertTrue(late.comes(used, outside, app))
        assertTrue(late.take())
        assertTrue(late.comes("$back?iss=https%3A%2F%2Fapp.petalbook.test&state=s&code=c%2B1", outside, app))
        assertTrue(late.comes("$back?error=access_denied&state=s&iss=$OURS", outside, app))
        assertTrue(late.comes("$back?error=expired&iss=$OURS", outside, app))
        assertTrue(server.asked.isEmpty())
        assertNull(app.attempt)
    }

    @Test fun severalAreSaidOnce() {
        repeat(3) { assertTrue(late.comes(used, outside, app)) }
        assertTrue(late.take())
        assertFalse(late.take())
    }

    @Test fun whatIsNotTheServersReturnIsIgnored() {
        val rest = "code=c&state=s&iss=$OURS"
        for (address in listOf(
            "", back, "$back?", "$back?code=c", "$back?$rest#x", "$back/?$rest", "$back/x?$rest", "$OURS/app/callback/ios?$rest", "$OURS/?$rest", "$OURS:8443${ProviderRequest.CALLBACK}?$rest",
            "$OURS:443${ProviderRequest.CALLBACK}?$rest", "http://app.petalbook.test${ProviderRequest.CALLBACK}?$rest", "https://x@app.petalbook.test${ProviderRequest.CALLBACK}?$rest",
            "https://app.petalbook.test.evil.test${ProviderRequest.CALLBACK}?$rest", "https://evil.test${ProviderRequest.CALLBACK}?$rest", "petalbook://callback?$rest",
            "$back?code=c&state=s&iss=https://evil.test", "$back?$rest&iss=x", "$back?$rest&code=d", "$back?%zz", "$back?$rest&x=" + "y".repeat(5000),
        )) assertFalse(address, late.comes(address, outside, app))
        assertFalse(late.take())
    }

    @Test fun anOpenOneIsNotDisturbed() {
        val said = mutableListOf<Map<String, Any?>>()
        var closed = 0
        val opened = mutableListOf<String>()
        outside.window = object : Outside.Window {
            override fun open(url: String): Boolean { opened += url; return true }
            override fun close() { closed++ }
            override fun after(milliseconds: Long, work: () -> Unit) = {}
            override fun looksAgain() {}
            override fun saysUnsupported() {}
        }
        outside.begin(AppSignIn.Way("acme")) { said += it; true }
        outside.left()
        assertFalse(late.comes(used, outside, app))
        assertFalse(late.take())
        assertEquals(0, closed)
        assertTrue(said.isEmpty())
        val state = Regex("state=([^&]+)").find(opened.single())!!.groupValues[1]
        assertTrue(outside.takes("$back?code=c&state=$state&iss=$OURS"))
    }

    /** Of somebody who is signed in, who proves who they are or links an account: it is open at the provider alone. */
    @Test fun anOpenOneOfTheDeviceIsNotDisturbedEither() {
        signIn()
        val waiting = mutableListOf<() -> Unit>()
        val outside = Outside(app, { waiting += it }, { it() }) { now }
        outside.window = object : Outside.Window {
            override fun open(url: String) = true
            override fun close() {}
            override fun after(milliseconds: Long, work: () -> Unit) = {}
            override fun looksAgain() {}
            override fun saysUnsupported() {}
        }
        outside.begin(AppSignIn.Way("acme", isAgain = true)) { true }
        // Also before the server has answered.
        assertFalse(late.comes(used, outside, app))
        waiting.toList().forEach { it() }
        assertNull(app.attempt)
        assertFalse(late.comes(used, outside, app))
        outside.cancel()
        assertTrue(late.comes(used, outside, app))
    }

    @Test fun oneThatIsJustBeginningIsOpen() {
        var isOpen = false
        server.off("/api/app/signin").on("/api/app/signin") { isOpen = !late.comes(used, outside, app); FakeServer.no(503, "busy") }
        app.begin(false)
        assertTrue(isOpen)
        assertTrue(late.comes(used, outside, app))
    }

    @Test fun whatWasNotSaidSoonIsNotSaidAtAll() {
        late.comes(used, outside, app)
        now += LateReturn.SOON
        assertFalse(late.take())
    }

    @Test fun oneByPasswordIsOpenToo() {
        app.begin(false)
        assertFalse(late.comes(used, outside, app))
        // The server has forgotten it by then.
        now += 29 * 60_000
        assertFalse(late.comes(used, outside, app))
        now += 60_000
        assertTrue(late.comes(used, outside, app))
    }

    // ---- Somebody signs in while it is still said

    private var isSaid = false
    private val told = mutableListOf<String>()

    private fun says() {
        app.hearer = Entering(object : AppSignIn.Hearer {
            override fun carries(carries: Boolean) {}
            override fun changed(user: String?) { told += "changed $user" }
            override fun isThere(who: Who?) {}
            override fun clears(whose: String, by: Who) { told += "clears $whose" }
            override fun replaced(old: String?, new: String) {}
        }) { isSaid = false }
        assertTrue(late.comes(used, outside, app))
        isSaid = late.take() && app.isNobody()
        assertTrue(isSaid)
    }

    @Test fun itGoesWhenTheFirstPersonEverSignsIn() {
        says()
        signIn()
        assertEquals(listOf("changed u1"), told)
        assertFalse(isSaid)
    }

    @Test fun itGoesWhenTheSamePersonSignsInAgain() {
        signIn()
        app.leave()
        jar.session = null
        says()
        signIn()
        // Nothing is cleared for them, so that does not take it away.
        assertEquals(listOf("changed u1"), told)
        assertFalse(isSaid)
    }

    @Test fun itStaysWhileNobodyHasSignedIn() {
        says()
        app.begin(false)
        app.answer("POST", "/api/login", null, emptyMap(), "{}".toByteArray())
        assertTrue(isSaid)
    }

    // ---- Whether there is anybody

    private fun signIn() {
        app.begin(false)
        app.answer("POST", "/api/login", null, emptyMap(), "{}".toByteArray())
        assertEquals("done", app.finish()["result"])
    }

    @Test fun nobody() {
        assertTrue(app.isNobody())
        signIn()
        assertFalse(app.isNobody())
        app.leave()
        jar.session = null
        assertTrue(app.isNobody())
    }

    @Test fun aSignInThatWasCutOffIsNobody() {
        app.begin(false)
        app.answer("POST", "/api/login", null, emptyMap(), "{}".toByteArray())
        val again = AppSignIn(server, Account(server, Vault(file)) { now }, jar, made) { now }
        assertTrue(again.isNobody())
        // Also where there is a damaged file from before.
        file.isUseless = true
        assertTrue(again.isNobody())
    }

    @Test fun aSessionOfThePagesOwnIsSomebody() {
        jar.session = "own"
        assertFalse(app.isNobody())
    }

    @Test fun nothingIsSaidWhereItIsNotSure() {
        signIn()
        file.isBusy = true
        assertFalse(app.isNobody())
        file.isBusy = false
        // Damaged: the page goes on while its session holds.
        file.isUseless = true
        assertFalse(app.isNobody())
        jar.session = null
        assertTrue(app.isNobody())
        val asked = server.asked.size
        app.isNobody()
        assertEquals(asked, server.asked.size)
    }
}
