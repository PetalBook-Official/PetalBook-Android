package app.petalbook.android

import java.io.IOException
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSignInTest {
    private val server = FakeServer().works()
    private val file = Memory()
    private val vault = Vault(file)
    private var now = 1_000_000L
    private val jar = FakeJar()
    private val made = FakeMade()
    private val told = mutableListOf<String>()
    private val list = OwnedDownloads()
    private val forgetting = Forgetting(list::isThere) {}
    private var app = start()

    /** Another start of the app: what is on the disk is all that is left. */
    private fun start() = AppSignIn(server, Account(server, vault) { now }, jar, made) { now }.also {
        it.hearer = object : AppSignIn.Hearer {
            override fun carries(carries: Boolean) { told += "carries $carries" }
            override fun isThere(who: Who?) { forgetting.isThere(who) }
            override fun changed(user: String?) { told += "changed $user" }
            override fun clears(whose: String, by: Who) {
                told += "clears $whose"
                list.dropOthers(by)
            }
            override fun replaced(old: String?, new: String) {}
        }
    }

    private fun login(headers: Map<String, String> = emptyMap()) = app.answer("POST", "/api/login", null, headers, "{}".toByteArray())
    private fun signIn() {
        assertEquals("ok", app.begin(false)["result"])
        login()
        assertEquals(mapOf("result" to "done"), app.finish())
    }
    private val refresh get() = vault.read().refresh

    // ---- A sign-in

    @Test fun fromBeginToEnd() {
        assertEquals(mapOf("result" to "ok"), app.begin(false))
        val body = server.to("/api/app/signin").single()
        assertNull(body.headers["Authorization"])
        assertEquals("android", body.field("client"))
        val secret = app.attempt!!.secret
        login()
        assertEquals("signin-u1", jar.session)
        assertTrue(app.isBetween)
        assertEquals(mapOf("result" to "done"), app.finish())
        val end = server.to("/api/app/signin/finish").single()
        assertEquals(listOf(secret, "${Cookie.SESSION}=signin-u1"), listOf(end.headers[AppSignIn.SECRET], end.headers["Cookie"]))
        assertEquals("page-u1-1", jar.session)
        assertEquals("pbr_0", refresh)
        assertNull(app.attempt)
        assertEquals("changed u1", told.last())
        assertFalse(app.isBetween)
    }

    @Test fun anOpenOneIsKeptAndAnotherBegunOnlyWhenThePageSaysSo() {
        app.begin(false)
        val first = app.attempt
        app.begin(false)
        assertEquals(first, app.attempt)
        app.begin(true)
        assertFalse(first === app.attempt)
        assertEquals(2, server.to("/api/app/signin").size)
        now += 26 * 60_000
        app.begin(false)
        assertEquals(3, server.to("/api/app/signin").size)
    }

    @Test fun whatNoBeginningSays() {
        for ((answer, said) in listOf(
            AppServer.Answer(500) to mapOf("result" to "offline"), FakeServer.no(429, "rate_limited") to mapOf("result" to "offline"), AppServer.Answer(403) to mapOf("result" to "offline"), AppServer.Answer(302) to mapOf("result" to "offline"),
            FakeServer.no(403, "app_refused") to mapOf("result" to "refused", "code" to "app_refused"),
            // The page has words for two codes, and any other of a 426 means the first.
            FakeServer.no(426, "client_too_old", "min" to "9.9.9") to mapOf("result" to "refused", "code" to "client_too_old"),
            FakeServer.no(426, "interface_too_old") to mapOf("result" to "refused", "code" to "interface_too_old"),
            FakeServer.no(426, "something_new") to mapOf("result" to "refused", "code" to "client_too_old"),
            AppServer.Answer(426) to mapOf("result" to "refused", "code" to "client_too_old"),
        )) {
            server.off("/api/app/signin").on("/api/app/signin") { answer }
            assertEquals(said, app.begin(false))
            assertNull(app.attempt)
        }
        server.off("/api/app/signin")
        assertEquals(mapOf("result" to "offline"), app.begin(false))
    }

    @Test fun aServerWithoutASignInForApps() {
        server.off("/api/app/signin").on("/api/app/signin") { FakeServer.no(404, "not_found") }
        assertEquals(mapOf("result" to "ended"), app.begin(false))
        // The page signs in by itself, and the app has no hand in it.
        assertNull(login())
        jar.set(FakeServer.cookie("own"))
        assertEquals(mapOf("result" to "done"), app.finish())
        assertEquals("ended", app.renew())
        assertEquals("own", jar.session)
        assertEquals(null to "not_found", app.ask(AppSignIn.Way("acme")))
        app.leave()
        assertEquals(listOf("session:own"), vault.read().revoke)
    }

    @Test fun whatIsStillNeeded() {
        app.begin(false)
        login()
        server.off("/api/app/signin/finish").on("/api/app/signin/finish") { FakeServer.no(409, "signin_unfinished", "needs" to "terms", "layer" to "site", "version" to "3", "termsUrl" to "https://t", "access_token" to "x", "message" to "m") }
        assertEquals(mapOf("needs" to "terms", "layer" to "site", "termsUrl" to "https://t", "version" to "3"), app.finish())
        server.works()
        assertEquals(mapOf("result" to "done"), app.finish())
    }

    @Test fun whyThereIsNoEnd() {
        for ((error, said) in listOf("device_limit" to "device_limit", "forbidden" to "different_account", "signin_expired" to "signin_expired")) {
            app.begin(true)
            login()
            server.off("/api/app/signin/finish").on("/api/app/signin/finish") { FakeServer.no(409, error) }
            assertEquals(mapOf("result" to "failed", "code" to said), app.finish())
        }
        assertFalse(app.account.isSignedIn)
    }

    @Test fun anAnswerThatWasLostIsAskedForAgain() {
        app.begin(false)
        login()
        server.off("/api/app/signin/finish").on("/api/app/signin/finish") { throw IOException() }
        assertEquals(mapOf("result" to "failed"), app.finish())
        assertEquals("offline", app.renew())
        server.works()
        assertEquals(mapOf("result" to "done"), app.finish())
        assertEquals("pbr_0", refresh)
    }

    @Test fun whatWasStoredBeforeIsNotTriedWhileTheAnswerIsOpen() {
        signIn()
        val asked = app.ask(AppSignIn.Way("acme", isAgain = true)).first!!
        server.on("/api/app/signin/code") { AppServer.Answer(204, null, listOf(FakeServer.cookie("proof"))) }
        server.off("/api/app/signin/finish").on("/api/app/signin/finish") { throw IOException() }
        assertEquals(mapOf("result" to "failed"), app.back(asked, "c") { false })
        val before = server.to("/oauth/token").size
        assertEquals("offline", app.renew())
        assertEquals(before, server.to("/oauth/token").size)
        now += 56_000
        assertEquals("ok", app.renew())
    }

    @Test fun aFinishThatCannotBeWrittenIsNotDone() {
        app.begin(false)
        login()
        file.refusesWrites = true
        repeat(2) { assertEquals(mapOf("result" to "failed"), app.finish()) }
        // The server is not asked: it would make a device that nothing here knows of.
        assertTrue(server.to("/api/app/signin/finish").isEmpty())
        file.refusesWrites = false
        assertEquals(mapOf("result" to "done"), app.finish())
    }

    /** Writing fails from the moment the server gives the tokens. */
    private fun givesWhatCannotBeWritten(tokens: AppServer.Answer) { server.off("/api/app/signin/finish").on("/api/app/signin/finish") { file.refusesWrites = true; tokens } }

    @Test fun whatCannotBeWrittenAfterTheAnswer() {
        app.begin(false)
        login()
        givesWhatCannotBeWritten(FakeServer.tokens(7, "device" to mapOf("id" to "d1")))
        assertEquals(mapOf("result" to "failed"), app.finish())
        // However late it can be: the app has it, and need not ask again.
        now += 40_000
        assertEquals("offline", app.renew())
        file.refusesWrites = false
        now += 30_000
        assertEquals(mapOf("result" to "done"), app.finish())
        assertEquals("pbr_7", refresh)
        assertEquals(1, server.to("/api/app/signin/finish").size)
    }

    @Test fun aDeviceThatCannotBeKeptIsEndedOnTheServer() {
        app.begin(false)
        login()
        givesWhatCannotBeWritten(FakeServer.tokens(7, "device" to mapOf("id" to "d1")))
        app.finish()
        app.account.revokeWaiting()
        assertTrue(server.to("/oauth/revoke").isEmpty())
        now += 56_000
        app.settle()
        // Still nothing can be written, and the server hears of it all the same.
        app.account.revokeWaiting()
        assertEquals("pbr_7", server.to("/oauth/revoke").single().field("token"))
        assertFalse(app.account.isSignedIn)
        assertEquals("signin_expired", app.finish()["code"])
    }

    @Test fun theOnlyGoodTokenOfTheDeviceIsNotEnded() {
        signIn()
        val asked = app.ask(AppSignIn.Way("acme", isAgain = true)).first!!
        answers("proof")
        givesWhatCannotBeWritten(FakeServer.tokens(7, "device" to mapOf("id" to "d1")))
        assertEquals("failed", app.back(asked, "c") { false }["result"])
        now += 300_000
        assertEquals("offline", app.renew())
        app.account.revokeWaiting()
        assertTrue(server.to("/oauth/revoke").isEmpty())
        file.refusesWrites = false
        assertEquals("ok", app.renew())
        assertEquals("pbr_7", refresh)
    }

    @Test fun aSignOutBeforeItCouldBeWritten() {
        app.begin(false)
        login()
        givesWhatCannotBeWritten(FakeServer.tokens(7, "device" to mapOf("id" to "d1")))
        app.finish()
        signOut()
        app.settle()
        app.account.revokeWaiting()
        assertEquals("pbr_7", server.to("/oauth/revoke").single().field("token"))
        file.refusesWrites = false
        assertEquals("ended", app.renew())
    }

    @Test fun aSignOutAfterHalfAnEnd() {
        app.begin(false)
        login()
        server.off("/api/app/session").on("/api/app/session") { AppServer.Answer(503) }
        assertEquals(mapOf("result" to "failed"), app.finish())
        // The account is this device's by now, so leaving is a whole sign-out.
        assertFalse(app.isBetween)
        app.leave()
        jar.session = null
        server.works()
        assertEquals("ended", app.renew())
        assertEquals(listOf("token:pbr_0"), vault.read().revoke)
        assertNull(jar.session)
    }

    @Test fun halfAnEndIsBroughtToItsEnd() {
        app.begin(false)
        login()
        server.off("/api/app/session").on("/api/app/session") { AppServer.Answer(503) }
        app.finish()
        server.works()
        assertFalse(app.renewIfDue())
        assertTrue(jar.session!!.startsWith("page-u1"))
        assertEquals(mapOf("result" to "done"), app.finish())
        assertNull(app.attempt)
    }

    @Test fun whatTheAppBroughtToItsEndIsNotOpenAnyMore() {
        app.begin(false)
        login()
        server.off("/api/app/session").on("/api/app/session") { AppServer.Answer(503) }
        app.finish()
        server.works()
        assertEquals("ok", app.renew())
        assertNull(app.attempt)
        assertEquals("signin_expired", login()?.error)
        // The page had not heard of it, and asks once more.
        assertEquals(mapOf("result" to "done"), app.finish())
    }

    /** As the window does it. */
    private fun signOut() { app.leaveUnfinished { jar.session = null }?.invoke() ?: run { app.leave(); jar.session = null } }

    @Test fun aSignOutAtTheMomentOfTheEnd() {
        app.begin(false)
        login()
        var leaving: Thread? = null
        file.onWrite = {
            // Not the write before it, which only shows that there can be one.
            if (refresh != null) {
                file.onWrite = null
                leaving = thread { signOut() }
                // It decides while the tokens are being stored.
                Thread.sleep(200)
            }
        }
        app.finish()
        leaving!!.join()
        server.works()
        assertFalse(app.account.isSignedIn)
        assertEquals("ended", app.renew())
        assertNull(jar.session)
    }

    /** An app that is too old, by whatever word: the person is still signed in, and what waited goes on after the update. */
    @Test fun nobodyIsSignedOutOfAnAppThatIsTooOld() {
        signIn()
        val before = file.bytes!!.toList()
        val session = jar.session
        for (code in listOf("client_too_old", "interface_too_old", "something_new")) {
            for (path in listOf("/oauth/token", "/api/app/session", "/api/session")) server.off(path).on(path) { FakeServer.no(426, code, "min" to "9.9.9") }
            now += 3_600_000
            assertEquals(code, "offline", app.renew())
            assertEquals(code, Engine.Token.None, app.token("u1", null))
            assertEquals(listOf(before, session, true), listOf(file.bytes!!.toList(), jar.session, app.account.isSignedIn))
        }
        server.works()
        assertEquals("ok", app.renew())
        assertTrue(app.token("u1", null) is Engine.Token.Is)
    }

    // ---- The page's requests

    @Test fun theSecretGoesWithTheCallsOfASignInAloneAndThePageDoesNotSeeIt() {
        app.begin(false)
        val answer = login(mapOf("PetalBook-Signin" to "pbs_forged", "cookie" to "a=b", "Authorization" to "Bearer x", "Origin" to "https://evil.test", "PetalBook-Body" to "1", "PetalBook-Client" to "android/1"))!!
        val sent = server.to("/api/login").single().headers
        assertEquals(app.attempt!!.secret, sent[AppSignIn.SECRET])
        assertEquals(OURS, sent["Origin"])
        assertEquals("android/1", sent["PetalBook-Client"])
        assertEquals(setOf("Origin", AppSignIn.SECRET, "PetalBook-Client"), sent.keys)
        assertFalse(answer.headers.keys.any { it.equals("Set-Cookie", ignoreCase = true) })
        // Everything else is the web view's, whatever the page's script says or hands over.
        val asked = server.asked.size
        for ((method, path) in listOf("PUT" to "/api/spaces/s/pages/p", "POST" to "/api/spaces/s/pages", "POST" to "/api/app/session", "POST" to "/api/app/signin/finish", "POST" to "/oauth/token", "POST" to "/api/login/", "POST" to "/api//login",
            "POST" to "/API/login", "DELETE" to "/api/account", "POST" to "/api/account/tokens", "GET" to "/api/spaces", "GET" to "/api/ping"))
            assertNull("$method $path", app.answer(method, path, null, emptyMap(), "{}".toByteArray()))
        assertEquals(asked, server.asked.size)
    }

    @Test fun noSessionOfABrowserIsMadeInTheApp() {
        val makes = listOf("/api/setup", "/api/login", "/api/register/confirm", "/api/invites/accept", "/api/auth/passkey/finish", "/api/auth/email/finish", "/api/auth/email/signup")
        fun refused(body: ByteArray?) = makes.forEach { path ->
            val answer = app.answer("POST", path, null, emptyMap(), body)
            // What the page takes for: begin once more, and ask again.
            assertEquals(path, listOf(409, "signin_expired", """{"error":"signin_expired"}"""), listOf(answer?.status, answer?.error, answer?.body?.decodeToString()))
            // Without this the page takes it for something on the way, and says that nobody knows what became of it.
            assertEquals(path, listOf("application/json", "1"), listOf(answer!!.headers["Content-Type"], answer.headers["PetalBook-API"]))
        }
        // Before there is a sign-in, and after it was dropped between its beginning and the request.
        refused("{}".toByteArray())
        app.begin(false)
        server.off("/api/session").on("/api/session") { FakeServer.no(409, "signin_expired") }
        app.answer("GET", "/api/session", null, emptyMap(), null)
        refused("{}".toByteArray())
        // The app was not handed what it carries.
        app.begin(false)
        val asked = server.asked.size
        refused(null)
        assertEquals(asked, server.asked.size)
        // What makes none goes on without the secret, as before.
        for (path in listOf("/api/account/password", "/api/logout")) assertNull(path, app.answer("POST", path, null, emptyMap(), null))
    }

    @Test fun aServerThatForgotTheSignIn() {
        app.begin(false)
        server.off("/api/session").on("/api/session") { FakeServer.no(409, "signin_expired") }
        assertNull(app.answer("GET", "/api/session", null, emptyMap(), null))
        assertNull(app.attempt)
        app.begin(false)
        server.off("/api/login").on("/api/login") { FakeServer.no(409, "signin_expired") }
        assertEquals("signin_expired", login()?.error)
        assertNull(app.attempt)
        server.works()
        assertEquals("ok", app.begin(true)["result"])
        assertNotNull(login())
        // Another refusal is no end of it.
        server.off("/api/login").on("/api/login") { FakeServer.no(401, "invalid_credentials") }
        login()
        assertNotNull(app.attempt)
    }

    @Test fun aRedirectIsNoAnswer() {
        app.begin(false)
        server.off("/api/login").on("/api/login") { AppServer.Answer(302, null, listOf(FakeServer.cookie("x"))) }
        assertThrows(IOException::class.java) { login() }
        assertNull(jar.session)
    }

    @Test fun aSignInThatWasLeftSignsNobodyIn() {
        app.begin(false)
        server.off("/api/login").on("/api/login") { app.leave(); FakeServer.ok(set = "late") }
        assertThrows(IOException::class.java) { login() }
        assertNull(jar.session)
        signedOutMeanwhile()
    }

    private fun signedOutMeanwhile() {
        server.works()
        app.begin(false)
        login()
        server.off("/api/app/signin/finish").on("/api/app/signin/finish") { app.leave(); FakeServer.tokens(9, "device" to mapOf("id" to "d9")) }
        assertEquals(mapOf("result" to "failed", "code" to "signin_expired"), app.finish())
        assertFalse(app.account.isSignedIn)
        assertTrue("token:pbr_9" in vault.read().revoke)
    }

    // ---- Renewing

    @Test fun renewing() {
        assertEquals("ended", app.renew())
        signIn()
        assertEquals("ok", app.renew())
        assertEquals("page-u1-2", jar.session)
        server.off("/api/app/session")
        assertEquals("offline", app.renew())
        assertEquals("page-u1-2", jar.session)
        server.works().off("/oauth/token").on("/oauth/token") { FakeServer.refused("device_signed_out") }
        now += 3_600_000
        assertEquals("ended", app.renew())
        // Nothing is taken away for it.
        assertEquals("page-u1-2", jar.session)
        assertFalse(told.any { it.startsWith("clears") })
    }

    @Test fun beforeTheSessionIsTooOld() {
        signIn()
        val sessions = { server.to("/api/app/session").size }
        assertFalse(app.renewIfDue())
        now += 19 * 3_600_000L
        app.renewIfDue()
        assertEquals(1, sessions())
        now += 2 * 3_600_000L
        app.renewIfDue()
        assertEquals(2, sessions())
        // Another start goes by the clock on the wall, and rather once too often when that was set.
        app = start()
        app.renewIfDue()
        assertEquals(2, sessions())
        app = start()
        made.at = System.currentTimeMillis() + 3_600_000
        app.renewIfDue()
        assertEquals(3, sessions())
        app = start()
        jar.session = null
        app.renewIfDue()
        assertEquals(4, sessions())
        server.off("/oauth/token").on("/oauth/token") { FakeServer.refused("expired") }
        now += 21 * 3_600_000L
        assertTrue(app.renewIfDue())
    }

    @Test fun anotherStartIsStillSignedIn() {
        signIn()
        app = start()
        assertEquals("ok", app.renew())
        assertEquals("pbr_0", server.to("/oauth/token").first().field("refresh_token"))
    }

    // ---- Signing out

    @Test fun signingOut() {
        signIn()
        app.leave()
        assertFalse(app.account.isSignedIn)
        assertEquals(listOf("token:pbr_0"), vault.read().revoke)
        assertEquals("ended", app.renew())
        // The server knows the device again, and nothing says whose it was.
        assertEquals("d1", app.account.device)
        assertNull(app.account.user)
        app = start()
        app.account.revokeWaiting()
        assertEquals("pbr_0", server.to("/oauth/revoke").single().field("token"))
    }

    @Test fun signingOutWithTheKeyGone() {
        signIn()
        file.isUseless = true
        val session = jar.session
        app.leave()
        // The token cannot be read, so the page's session is all that the server can be told of.
        assertEquals(listOf("session:$session"), vault.read().revoke)
    }

    @Test fun aRenewalThatIsOnItsWay() {
        signIn()
        val isAsked = CountDownLatch(1)
        val answers = CountDownLatch(1)
        server.off("/api/app/session").on("/api/app/session") { isAsked.countDown(); answers.await(); AppServer.Answer(204, null, listOf(FakeServer.cookie("late"))) }
        var said = ""
        val asking = thread { said = app.renew() }
        isAsked.await()
        app.leaves(true)
        app.leave()
        jar.session = null
        app.leaves(false)
        answers.countDown()
        asking.join()
        assertEquals("ended", said)
        assertNull(jar.session)
    }

    @Test fun anUnfinishedSignInIsLeftAlone() {
        signIn()
        app.begin(false)
        server.works("u2", "d2")
        login()
        assertEquals("signin-u2", jar.session)
        assertEquals("ended", app.renew())
        assertEquals("signin-u2", jar.session)
        app.leaveUnfinished { jar.session = null }!!()
        assertEquals("${Cookie.SESSION}=signin-u2", server.to("/api/logout").single().headers["Cookie"])
        assertNotNull(server.to("/api/logout").single().headers[AppSignIn.SECRET])
        server.works()
        assertEquals("ok", app.renew())
        assertTrue(jar.session!!.startsWith("page-u1"))
        assertTrue(vault.read().revoke.isEmpty())
    }

    // ---- Two people

    @Test fun somebodyElseTakesThePlaceOnlyAtTheEnd() {
        signIn()
        server.works("u2", "d2")
        app.begin(false)
        login()
        assertEquals("d1", app.account.device)
        assertEquals(mapOf("result" to "done"), app.finish())
        assertEquals("u2", app.account.user)
        assertEquals(listOf("token:pbr_0"), vault.read().revoke)
        assertTrue(told.toString(), told.containsAll(listOf("clears u1", "changed u2")))
        // Until the web view has written it: an app that is ended before does it again.
        app = start()
        told.clear()
        app.clearLeftover()
        assertEquals(listOf("clears u1"), told)
        app.account.cleared("u1")
        told.clear()
        app.clearLeftover()
        assertTrue(told.isEmpty())
    }

    @Test fun theSamePersonKeepsWhatIsStored() {
        signIn()
        signIn()
        assertFalse(told.any { it.startsWith("clears") })
    }

    // ---- From before the app had its own sign-in

    @Test fun aSessionOfThePagesOwnGoesOn() {
        jar.session = "own"
        assertFalse(app.renewIfDue())
        assertEquals("own", jar.session)
        assertTrue(server.asked.isEmpty())
        // The server has ended it: the page asks for a sign-in, and nothing was taken away.
        assertEquals("ended", app.renew())
        assertTrue(told.isEmpty())
        signIn()
        assertEquals(listOf("session:own"), vault.read().revoke)
        assertTrue(jar.session!!.startsWith("page-u1"))
    }

    @Test fun leavingASignInGivesItBack() {
        jar.session = "own"
        app.begin(false)
        login()
        app.leaveUnfinished { jar.session = null }!!()
        assertEquals("own", jar.session)
        assertTrue(vault.read().revoke.isEmpty())
    }

    @Test fun itIsNotForgottenWithTheAttempt() {
        jar.session = "own"
        for (isLeft in listOf(true, false)) {
            app.begin(false)
            login()
            app.begin(true)
            login()
            if (isLeft) app.leaveUnfinished { jar.session = null }!!() else app.finish()
            if (isLeft) assertEquals("own", jar.session) else assertEquals(listOf("session:own"), vault.read().revoke)
        }
    }

    @Test fun whatWasKeptGoesWithSomebodyElse() {
        signIn()
        app.leave(keep = true)
        jar.session = null
        server.works("u2", "d2")
        signIn()
        assertTrue("clears u1" in told)
        // The page may not have been there yet: so again, until it has done it.
        told.clear()
        app.clearLeftover()
        assertEquals(listOf("clears u1"), told)
    }

    @Test fun whoeverHadTheirSessionInThePageBefore() {
        jar.session = "own"
        // No network yet: that somebody was here is known all the same.
        server.off("/api/session")
        app.noteOwn()
        assertEquals(Vault.OWN, vault.read().leftover)
        server.works()
        app.noteOwn()
        assertEquals("u1", vault.read().leftover)
        assertEquals("${Cookie.SESSION}=own", server.to("/api/session").last().headers["Cookie"])
        app.clearLeftover()
        assertTrue(told.none { it.startsWith("clears") })
        // The server has ended it, and somebody else comes.
        jar.session = null
        server.works("u2", "d2")
        signIn()
        assertTrue("clears u1" in told)
    }

    @Test fun andTheSamePersonLosesNothing() {
        jar.session = "own"
        app.noteOwn()
        jar.session = null
        signIn()
        assertTrue(told.none { it.startsWith("clears") })
        assertNull(vault.read().leftover)
    }

    @Test fun twoWhoHadTheirSessionInThePage() {
        jar.session = "own"
        app.noteOwn()
        server.works("u2", "d2")
        jar.session = "own2"
        app.noteOwn()
        assertEquals(Vault.UNKNOWN, vault.read().leftover)
        // Nothing of the one who is in the page goes.
        jar.session = null
        signIn()
        assertTrue("clears ${Vault.UNKNOWN}" in told)
    }

    @Test fun anAppThatIsEndedInAnotherPersonsSignIn() {
        signIn()
        server.works("u2", "d2")
        app.begin(false)
        login()
        app = start()
        // What is in the page is still of that sign-in, and nobody's who was here before.
        app.noteOwn()
        assertNull(vault.read().leftover)
        assertEquals("failed", app.finish()["result"])
        app.leaveUnfinished { jar.session = null }!!()
        assertTrue(app.account.isSignedIn)
        server.works()
        assertEquals("ok", app.renew())
        assertTrue(told.none { it.startsWith("clears") })
    }

    @Test fun whoItIsIsAskedAgain() {
        server.off("/api/session").on("/api/session") { AppServer.Answer(503) }
        signIn()
        assertNull(app.account.user)
        server.works()
        app.clearLeftover()
        assertEquals("u1", app.account.user)
    }

    private fun save(name: String) { list.add(Download(list.all.size + 1, name)) }
    private val shown get() = list.shown.map { it.name }

    /** The server ends the sign-in of whoever is there. */
    private fun ends() {
        server.off("/oauth/token").on("/oauth/token") { FakeServer.refused("device_signed_out") }
        now += 3_600_000
        assertEquals("ended", app.renew())
        jar.session = null
    }

    @Test fun whatTheOneBeforeSavedIsHiddenWhereTheServerDoesNotSayWhoCame() {
        signIn()
        save("ann.txt")
        ends()
        assertEquals(emptyList<String>(), shown)
        server.works("u2", "d2").off("/api/session").on("/api/session") { AppServer.Answer(503) }
        signIn()
        assertNull(app.account.user)
        assertEquals(emptyList<String>(), shown)
        save("bob.txt")
        assertEquals(listOf("bob.txt"), shown)
        assertEquals(2, list.all.size)
        server.works("u2", "d2")
        app.clearLeftover()
        assertEquals(listOf("bob.txt"), list.all.map { it.name })
        assertEquals(listOf("bob.txt"), shown)
    }

    @Test fun whoIsHeardOfOnAPageWithoutASignInKeepsWhatTheySaved() {
        signIn()
        save("ann.txt")
        ends()
        forgetting.isAt("/login")
        server.works("u2", "d2").off("/api/session").on("/api/session") { AppServer.Answer(503) }
        signIn()
        forgetting.isAt("/s/default")
        save("bob.txt")
        // An invitation to somewhere else.
        forgetting.isAt("/invite")
        assertEquals(emptyList<String>(), shown)
        server.works("u2", "d2")
        app.clearLeftover()
        assertEquals(listOf("bob.txt"), list.all.map { it.name })
        forgetting.isAt("/s/default")
        assertEquals(listOf("bob.txt"), shown)
    }

    @Test fun whatTheOneBeforeStillWaitedForIsNotAskedForWithTheNextSession() {
        signIn()
        save("ann.txt")
        assertTrue(list.mayStart(1))
        ends()
        assertFalse(list.mayStart(1))
        // It is said before the page has a session of theirs.
        var atSession: String? = null
        server.works("u2", "d2").off("/api/app/session").on("/api/app/session") { atSession = list.who?.key; AppServer.Answer(204, null, listOf(FakeServer.cookie("page-u2"))) }
        signIn()
        assertEquals("d2", atSession)
        assertFalse(list.mayStart(1))
    }

    @Test fun whatTheOneBeforeStillWaitedForIsNotAskedForWithASignInThatIsNotFinished() {
        signIn()
        save("ann.txt")
        val may = mutableListOf<Boolean>()
        jar.sees = { may += list.mayStart(1) }
        app.begin(false)
        login()
        assertEquals(listOf(false), may)
    }

    @Test fun aCredentialThatTheServerDoesNotKnowIsSaidToBeRefused() {
        signIn()
        save("ann.txt")
        server.off("/oauth/token").on("/oauth/token") { FakeServer.no(400, "invalid_grant") }
        now += 3_600_000
        assertEquals("ended", app.renew())
        assertTrue(app.account.isSignedIn)
        assertEquals(true, list.who?.isRefused)
        forgetting.isAt("/login")
        forgetting.isAt("/s/default")
        assertEquals(emptyList<String>(), shown)
        server.works()
        signIn()
        assertEquals(false, list.who?.isRefused)
        assertEquals(listOf("ann.txt"), shown)
    }

    @Test fun theSamePersonFindsWhatTheySavedAgain() {
        // As the same device it is known at once; as another one when the server says it.
        for (device in listOf("d1", "d3")) {
            server.works()
            signIn()
            save("$device.txt")
            val before = shown
            ends()
            assertEquals(emptyList<String>(), shown)
            server.works("u1", device).off("/api/session").on("/api/session") { AppServer.Answer(503) }
            signIn()
            assertEquals(if (device == "d1") before else emptyList(), shown)
            server.works("u1", device)
            app.clearLeftover()
            assertEquals(before, shown)
        }
    }

    @Test fun inASignInThatIsNotFinishedNobodyIsThere() {
        signIn()
        save("ann.txt")
        app.begin(false)
        login()
        assertEquals(emptyList<String>(), shown)
        app.leaveUnfinished { jar.session = null }!!()
        assertEquals(listOf("ann.txt"), shown)
        app.leave()
        jar.session = null
        app.tellWho()
        assertEquals(Who.NOBODY, list.who?.key)
        assertEquals(emptyList<String>(), shown)
    }

    @Test fun aSessionAndACredential() {
        signIn()
        jar.session = "own"
        now += 30 * 3_600_000L
        // Whoever the page shows stays, until the server ends that.
        assertFalse(app.renewIfDue())
        assertEquals("own", jar.session)
        // A sign-out ends both.
        app.leave()
        assertEquals(listOf("token:pbr_0", "session:own"), vault.read().revoke)
    }

    // ---- A provider

    private fun answers(cookie: String? = "signin-u1") = server.off("/api/app/signin/code").on("/api/app/signin/code") { AppServer.Answer(204, null, listOfNotNull(cookie?.let(FakeServer::cookie))) }

    @Test fun aProvider() {
        val asked = app.ask(AppSignIn.Way("acme", address = "n@example.com")).first!!
        assertTrue("attempt=${app.attempt!!.id}" in asked.request.url)
        assertFalse(app.attempt!!.secret in asked.request.url)
        answers()
        assertEquals(mapOf("result" to "signedIn"), app.back(asked, "c1") { false })
        val sent = server.to("/api/app/signin/code").single()
        assertEquals(listOf("c1", asked.request.verifier, app.attempt!!.secret), listOf(sent.field("code"), sent.field("verifier"), sent.headers[AppSignIn.SECRET]))
        assertEquals(mapOf("result" to "done"), app.finish())
    }

    @Test fun whyAProviderFails() {
        for ((answer, said) in listOf(FakeServer.no(409, "signin_failed", "code" to "not_allowed") to "not_allowed", FakeServer.no(409, "signin_expired") to "expired", AppServer.Answer(500) to null)) {
            val asked = app.ask(AppSignIn.Way("acme")).first!!
            server.off("/api/app/signin/code").on("/api/app/signin/code") { answer }
            assertEquals(AppSignIn.failed(said), app.back(asked, "c") { false })
        }
        assertNull(jar.session)
    }

    @Test fun oneThatWasLeftSignsNobodyIn() {
        val asked = app.ask(AppSignIn.Way("acme")).first!!
        answers()
        assertEquals(mapOf("result" to "canceled"), app.back(asked, "c") { true })
        assertNull(jar.session)
        app.givesUp(asked)
        assertNull(app.attempt)
        val next = app.ask(AppSignIn.Way("acme")).first!!
        app.leave()
        assertEquals("failed", app.back(next, "c") { false }["result"])
        assertNull(jar.session)
    }

    @Test fun provingLeavesTheSessionAsItIs() {
        signIn()
        val before = jar.session
        for (way in listOf(AppSignIn.Way("acme", tenant = "acme", isAgain = true), AppSignIn.Way("acme", link = "ticket"))) {
            val asked = app.ask(way).first!!
            assertEquals("Bearer access-0", server.to("/api/app/signin").last().headers["Authorization"])
            answers(null)
            assertEquals(mapOf("result" to "signedIn"), app.back(asked, "c") { false })
        }
        assertEquals(before, jar.session)
        assertNull(app.attempt)
        // The same person again: new tokens for the same device, and the old ones are the server's to end.
        server.off("/api/app/signin/finish").on("/api/app/signin/finish") { FakeServer.tokens(5, "device" to mapOf("id" to "d1")) }
        val asked = app.ask(AppSignIn.Way("acme", isAgain = true)).first!!
        answers("proof")
        assertEquals(mapOf("result" to "signedIn"), app.back(asked, "c") { false })
        assertEquals("pbr_5", refresh)
        assertTrue(vault.read().revoke.isEmpty())
        assertTrue(jar.session!!.startsWith("page-u1"))
    }

    @Test fun provingWithoutASignInForApps() {
        jar.session = "own"
        assertEquals(null to "unauthenticated", app.ask(AppSignIn.Way("acme", isAgain = true)))
    }

    // ---- What the page is told

    @Test fun noAnswerHasACredential() {
        val all = mutableListOf<Any?>(app.begin(false))
        login()
        all += app.finish()
        all += app.renew()
        val asked = app.ask(AppSignIn.Way("acme")).first!!
        answers()
        all += app.back(asked, "code") { false }
        for (word in listOf("pbs_", "pbr_", "access-", "page-", "signin-", asked.request.verifier)) assertFalse(word, word in all.toString() + told)
    }

    // ---- For the engine

    private fun said(token: Engine.Token) = when (token) { is Engine.Token.Is -> token.token; is Engine.Token.Ended -> "ended ${token.end.reason}"; Engine.Token.None -> "none" }

    @Test fun theEngineGetsATokenOfItsPersonAlone() {
        signIn()
        val first = said(app.token("u1", null))
        assertTrue(first, first.startsWith("access-"))
        assertEquals(first, said(app.token("u1", null)))
        assertFalse(first == said(app.token("u1", first)))
        assertEquals("none", said(app.token("u2", null)))
        app.leave()
        assertEquals("none", said(app.token("u1", null)))
    }

    @Test fun onlyWhatTheServerSaysIsAnEndForTheEngine() {
        signIn()
        val who = mutableListOf<Who?>()
        app.follower = { who += it }
        now += 3_600_000
        server.off("/oauth/token").on("/oauth/token") { throw IOException("no network") }
        assertEquals("none", said(app.token("u1", null)))
        server.off("/oauth/token").on("/oauth/token") { FakeServer.refused("expired") }
        assertEquals("ended expired", said(app.token("u1", null)))
        assertEquals(Who.NOBODY, who.last()?.key)
        // Also after the next start, and without asking again.
        val asked = server.to("/oauth/token").size
        app = start()
        assertEquals("ended expired", said(app.token("u1", null)))
        assertEquals(asked, server.to("/oauth/token").size)
    }

    @Test fun aTokenThatTheServerDoesNotKnowSaysNothingOfTheCopies() {
        signIn()
        now += 3_600_000
        server.off("/oauth/token").on("/oauth/token") { FakeServer.refused(null) }
        assertEquals("none", said(app.token("u1", null)))
    }

    @Test fun whoIsThereIsSaidWithoutAWindowToo() {
        val who = mutableListOf<Who?>()
        app.hearer = null
        app.follower = { who += it }
        signIn()
        assertTrue(null in who)
        assertEquals("u1", who.last()?.user)
        app.leave()
        // As the window does it.
        jar.session = null
        app.tellWho()
        assertEquals(Who.NOBODY, who.last()?.key)
    }

    // ---- Whose what another app shares is

    @Test fun aSessionOfThePagesOwnIsOnePersonsAlone() {
        jar.session = "ann"
        app.noteOwn()
        val ann = app.person()!!
        assertEquals("u1", ann.user)
        app.leave(keep = true)
        jar.session = "bob"
        val bob = app.person()!!
        assertNull("nobody has asked yet", bob.user)
        assertFalse(ann.key == bob.key)
        server.works("u2")
        app.noteOwn()
        assertEquals("u2", app.person()!!.user)
        assertEquals("the same after a start", bob.key, start().person()!!.key)
    }

    @Test fun whoeverTheServerRefusedOwnsWhatTheyShare() {
        signIn()
        server.off("/oauth/token").on("/oauth/token") { FakeServer.refused(null) }
        now += 3_600_000
        app.renew()
        assertEquals(listOf("d1", "u1"), app.owner().run { listOf(key, user) })
        assertFalse(app.person()!!.isPerson)
        // For good, and they have to sign in again: they did not sign out.
        app = start()
        server.off("/oauth/token").on("/oauth/token") { FakeServer.refused("expired") }
        app.renew()
        assertNull(refresh)
        assertEquals(listOf("d1", "u1"), app.owner().run { listOf(key, user) })
        assertFalse(app.person()!!.isPerson)
        assertNull(app.deleted())
        app.leave()
        jar.session = null
        assertEquals(Who.NOBODY, app.owner().key)
    }

    @Test fun anAccountThatIsNoMoreIsNamedForWhatIsLeftOfIt() {
        signIn()
        server.off("/oauth/token").on("/oauth/token") { FakeServer.refused("account_deleted") }
        now += 3_600_000
        app.renew()
        assertEquals("also after a start", "u1", start().deleted()?.user)
        assertEquals(Who.NOBODY, app.owner().key)
        app.leave()
        assertNull(app.deleted())
    }

    @Test fun whereTheKeystoreDoesNotAnswerSomebodyWasThere() {
        assertEquals(Who.NOBODY, app.owner().key)
        signIn()
        val mark = SigningOut.markOf(jar.session)
        file.isBusy = true
        assertEquals(Who.ofSession(mark), app.owner().key)
        jar.session = null
        assertEquals(Who.UNKNOWN, app.owner().key)
        assertFalse(app.person()?.isPerson == true)
        file.isBusy = false
        jar.session = "page-u1-1"
        assertEquals(mark, app.owner().session)
        file.isUseless = true
        assertEquals(Who.ofSession(mark), app.owner().key)
    }

    @Test fun inTheMiddleOfASignInItIsOfWhoWasThereBefore() {
        app.begin(false)
        login()
        assertEquals("nobody was", Who.NOBODY, app.owner().key)
        app.finish()
        app.begin(false)
        login()
        assertEquals("d1", app.owner().key)
        assertNull("and the page, which may be another's by now, sees nothing of it", app.person())
    }

    @Test fun inTheMiddleOfASignInOverASessionOfThePagesOwn() {
        jar.session = "own"
        val before = app.person()!!.key
        app.begin(false)
        login()
        assertEquals(before, app.owner().key)
        assertNull(app.person())
    }
}
