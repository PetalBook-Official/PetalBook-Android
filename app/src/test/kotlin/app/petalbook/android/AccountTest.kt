package app.petalbook.android

import java.io.IOException
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountTest {
    private val server = FakeServer().works()
    private val file = Memory()
    private val vault = Vault(file)
    private var now = 1_000_000L
    private var account = Account(server, vault) { now }

    private fun signedIn(refresh: String = "old") { vault.change { Vault.Held("d1", "u1", refresh) } }
    private fun trouble(work: () -> Unit): String = try { work(); "none" } catch (_: Account.Trouble.Offline) { "offline" } catch (e: Account.Trouble.Ended) { "ended ${e.reason}" }

    @Test fun theNewTokenIsWrittenBeforeAnythingIsAskedWithTheOther() {
        signedIn()
        server.off("/api/app/session").on("/api/app/session") {
            assertEquals("pbr_1", vault.read().refresh)
            AppServer.Answer(204, null, listOf(FakeServer.cookie("s")))
        }
        assertEquals("s", account.session().value)
        assertEquals("old", server.to("/oauth/token").single().field("refresh_token"))
        assertEquals("$OURS/oauth/clients/android", server.to("/oauth/token").single().field("client_id"))
        assertEquals("Bearer access-1", server.to("/api/app/session").single().headers["Authorization"])
    }

    @Test fun oneThatCannotBeWrittenIsNotUsed() {
        signedIn()
        file.refusesWrites = true
        assertEquals("offline", trouble { account.token() })
        file.refusesWrites = false
        // The one before is asked with again, which the server allows as the new one was never used.
        assertEquals("access-2", account.token())
        assertEquals(listOf("old", "old"), server.to("/oauth/token").map { it.field("refresh_token") })
    }

    @Test fun endedBetweenTheAnswerAndTheWriting() {
        signedIn()
        val before = file.bytes
        account.token()
        // Another start finds what was there before.
        file.bytes = before
        assertEquals("access-2", Account(server, vault) { now }.token())
        assertEquals("old", server.to("/oauth/token").last().field("refresh_token"))
    }

    @Test fun aTokenHoldsAsLongAsTheServerSaysByAClockNobodySets() {
        signedIn()
        assertEquals("access-1", account.token())
        now += 569_000
        assertEquals("access-1", account.token())
        now += 2_000
        assertEquals("access-2", account.token())
        assertEquals("access-3", account.token(refused = "access-2"))
    }

    @Test fun anEndIsTheEnd() {
        for (reason in listOf("device_signed_out", "expired", "reuse_detected", "replaced", "account_deleted")) {
            signedIn()
            server.off("/oauth/token").on("/oauth/token") { FakeServer.refused(reason) }
            assertEquals("ended $reason", trouble { account.token() })
            assertNull(vault.read().refresh)
            assertEquals("d1", account.device)
        }
    }

    @Test fun whatMayPassKeepsTheToken() {
        for (reason in listOf("account_disabled", "app_refused", "something_new", null)) {
            signedIn()
            server.off("/oauth/token").on("/oauth/token") { FakeServer.refused(reason) }
            account = Account(server, vault) { now }
            assertEquals("ended $reason", trouble { account.token() })
            assertEquals("old", vault.read().refresh)
        }
        // One that the server does not know is asked with once in a start.
        val asked = server.to("/oauth/token").size
        assertEquals("ended null", trouble { account.token() })
        assertEquals(asked, server.to("/oauth/token").size)
    }

    @Test fun whatIsNotTheServersWordSignsNobodyOut() {
        signedIn()
        for (answer in listOf(AppServer.Answer(500), AppServer.Answer(502), FakeServer.no(503, "temporarily_unavailable"), FakeServer.no(429, "temporarily_unavailable"), FakeServer.no(426, "client_too_old", "min" to "9.9.9"), AppServer.Answer(400), AppServer.Answer(302), AppServer.Answer(200),
            FakeServer.no(400, "invalid_client"), FakeServer.no(401, "invalid_grant"))) {
            server.off("/oauth/token").on("/oauth/token") { answer }
            assertEquals("offline", trouble { account.token() })
        }
        server.off("/oauth/token")
        assertEquals("offline", trouble { account.token() })
        assertEquals("old", vault.read().refresh)
    }

    @Test fun aKeystoreThatDoesNotAnswerIsNotNobody() {
        signedIn()
        file.isBusy = true
        assertEquals("offline", trouble { account.token() })
        file.isBusy = false
        assertTrue(account.isSignedIn)
    }

    @Test fun aKeyThatIsGoneIsNobody() {
        signedIn()
        file.isUseless = true
        assertEquals("ended null", trouble { account.token() })
        assertFalse(account.isSignedIn)
        assertTrue(server.asked.isEmpty())
        // The next sign-in makes it good.
        assertTrue(account.adopt(account.turn, "d2", Account.Tokens("a", "r", 600)))
        assertEquals("r", vault.read().refresh)
    }

    @Test fun whatIsNoneOfOursIsNobody() {
        file.bytes = "\\u00zz".toByteArray()
        assertNull(vault.read().refresh)
    }

    @Test fun aRefusedAccessTokenIsRenewedOnce() {
        signedIn()
        server.off("/api/app/session").on("/api/app/session") { FakeServer.no(401, "token_expired") }
        assertEquals("offline", trouble { account.session() })
        assertEquals(2, server.to("/oauth/token").size)
    }

    @Test fun noSession() {
        for ((answer, said) in listOf(FakeServer.no(403, "app_refused") to "ended app_refused", AppServer.Answer(403) to "offline", AppServer.Answer(401) to "offline", FakeServer.no(429, "rate_limited") to "offline", FakeServer.no(426, "client_too_old") to "offline", FakeServer.no(426, "something_new") to "offline", AppServer.Answer(204) to "offline")) {
            signedIn()
            server.off("/api/app/session").on("/api/app/session") { answer }
            assertEquals(said, trouble { account.session() })
            assertTrue(account.isSignedIn)
        }
    }

    @Test fun signingOutWithoutANetworkRevokesLater() {
        signedIn()
        server.off("/oauth/revoke")
        account.signOut(null)
        assertEquals("ended null", trouble { account.token() })
        account.revokeWaiting()
        assertEquals(listOf("token:old"), vault.read().revoke)
        // Whoever signs in before that is not touched by it.
        account.adopt(account.turn, "d1", Account.Tokens("a", "new", 600))
        server.on("/oauth/revoke") { FakeServer.ok() }
        Account(server, vault) { now }.revokeWaiting()
        assertEquals("old", server.to("/oauth/revoke").last().field("token"))
        assertTrue(vault.read().revoke.isEmpty())
        assertEquals("new", vault.read().refresh)
    }

    @Test fun whatIsNotTheServersWordRevokesNothing() {
        signedIn()
        account.signOut("own")
        for (answer in listOf(AppServer.Answer(200), AppServer.Answer(302), AppServer.Answer(500), FakeServer.no(429, "rate_limited"))) {
            server.off("/oauth/revoke").on("/oauth/revoke") { answer }
            account.revokeWaiting()
            assertTrue("token:old" in vault.read().revoke)
        }
        server.works()
        account.revokeWaiting()
        assertEquals("${Cookie.SESSION}=own", server.to("/api/logout").single().headers["Cookie"])
        assertTrue(vault.read().revoke.isEmpty())
    }

    @Test fun aSignOutDuringARenewal() {
        signedIn()
        val isAsked = CountDownLatch(1)
        val answers = CountDownLatch(1)
        server.off("/oauth/token").on("/oauth/token") { isAsked.countDown(); answers.await(); FakeServer.tokens(7) }
        var said = ""
        val asking = thread { said = trouble { account.token() } }
        isAsked.await()
        account.signOut(null)
        answers.countDown()
        asking.join()
        assertEquals("offline", said)
        assertFalse(account.isSignedIn)
        assertEquals(listOf("token:old", "token:pbr_7"), vault.read().revoke)
        assertEquals("ended null", trouble { account.token() })
    }

    @Test fun signingOutWhereNothingCanBeRead() {
        signedIn()
        file.isBusy = true
        account.signOut(null)
        // Nobody, at once and at any later start, and the server is told as soon as that is possible.
        assertEquals("ended null", trouble { Account(server, vault) { now }.token() })
        file.isBusy = false
        assertFalse(account.isSignedIn)
        account.revokeWaiting()
        assertEquals("old", server.to("/oauth/revoke").single().field("token"))
        assertNull(file.left)
        assertTrue(vault.read().revoke.isEmpty())
    }

    @Test fun aNewSignInIsNotTakenForTheOneThatWasLeft() {
        signedIn()
        file.isBusy = true
        account.signOut(null)
        file.isBusy = false
        account.adopt(account.turn, "d2", Account.Tokens("a", "new", 600))
        assertEquals(listOf("new", listOf("token:old")), vault.read().run { listOf(refresh, revoke) })
        // The word is away before the new one is there, whenever the app is ended.
        assertFalse("refresh=new" in file.history[file.history.size - 2]!!.decodeToString())
    }

    @Test fun aSilentKeystoreLosesNothing() {
        signedIn()
        file.isBusy = true
        repeat(3) { assertThrows(IOException::class.java) { account.adopt(account.turn, "d2", Account.Tokens("a", "new", 600)) } }
        file.isBusy = false
        assertEquals("old", vault.read().refresh)
        assertEquals("d1", vault.read().device)
    }

    @Test fun aSignOutWhileTheKeystoreIsSilentIsWholeAllTheSame() {
        signedIn()
        file.isBusy = true
        account.signOut("own", keep = true)
        // The window goes on with it.
        account.signOut("own")
        account.revokeWaiting()
        // The page's own session is only known now, so the server hears of it now.
        assertEquals("${Cookie.SESSION}=own", server.to("/api/logout").single().headers["Cookie"])
        file.isBusy = false
        assertEquals("u1", vault.read().leftover)
        account.revokeWaiting()
        assertEquals("old", server.to("/oauth/revoke").single().field("token"))
        assertEquals(1, server.to("/api/logout").size)
    }

    @Test fun withoutRoomTheServerIsToldAllTheSame() {
        signedIn()
        vault.change { it.with(revoke = listOf("token:older")) }
        file.refusesWrites = true
        file.refusesWord = true
        account.signOut(null)
        assertFalse(account.isSignedIn)
        account.refuse(Account.Tokens("a", "late", 600))
        account.revokeWaiting()
        assertEquals(setOf("older", "old", "late"), server.to("/oauth/revoke").map { it.field("token") }.toSet())
    }

    @Test fun oneWhoseNameIsNotKnownLeavesSomethingToo() {
        account.adopt(account.turn, "d1", Account.Tokens("a", "r1", 600))
        account.adopt(account.turn, "d2", Account.Tokens("a", "r2", 600))
        assertEquals(Vault.UNKNOWN, vault.read().leftover)
        server.works(user = "u2")
        account.identify()
        assertEquals(Vault.UNKNOWN, vault.read().leftover)
    }

    @Test fun norIsOneWithoutANameForgottenWhoLeft() {
        for (leaves in listOf<() -> Unit>({ account.signOut(null, keep = true) }, {
            server.off("/oauth/token").on("/oauth/token") { FakeServer.refused("device_signed_out") }
            now += 3_600_000
            assertThrows(Account.Trouble.Ended::class.java) { account.token() }
        })) {
            vault.change { Vault.Held() }
            account.adopt(account.turn, "d1", Account.Tokens("a", "r1", 600))
            leaves()
            account.adopt(account.turn, "d2", Account.Tokens("a", "r2", 600))
            assertEquals(Vault.UNKNOWN, vault.read().leftover)
        }
    }

    /** Signs in on a device of their own, with the name if the server has said it by then. */
    private fun comes(user: String, isNamed: Boolean = true) {
        account.adopt(account.turn, "of-$user", Account.Tokens("a", "r-$user", 600))
        server.works(user = user)
        if (isNamed) account.identify()
    }

    @Test fun twoWhoseTextsStay() {
        for (isNamed in listOf(true, false)) {
            vault.change { Vault.Held() }
            comes("a")
            account.signOut(null, keep = true)
            comes("b", isNamed)
            assertEquals("a", vault.read().leftover)
            account.signOut(null, keep = true)
            assertEquals(Vault.UNKNOWN, vault.read().leftover)
            // The page has done what it was asked for the first, but the second has left meanwhile.
            account.cleared("a", "of-b")
            comes("c")
            assertEquals(Vault.UNKNOWN, vault.read().leftover)
            account.cleared(Vault.UNKNOWN, "of-c")
            assertNull(vault.read().leftover)
        }
    }

    @Test fun theFirstOfTwoComesBack() {
        comes("a")
        account.signOut(null, keep = true)
        comes("b")
        account.signOut(null, keep = true)
        comes("a")
        assertEquals("a", account.user)
        // Of the second there may still be something.
        assertEquals(Vault.UNKNOWN, vault.read().leftover)
    }

    @Test fun oneWhoIsReplacedBesideOneWhoLeft() {
        comes("a")
        account.signOut(null, keep = true)
        comes("b")
        comes("c")
        assertEquals(Vault.UNKNOWN, vault.read().leftover)
        account.cleared(Vault.UNKNOWN, "of-c")
        // The same device again leaves nothing, and nobody who left stays as they were.
        comes("c")
        assertNull(vault.read().leftover)
    }

    @Test fun oneWhomTheServerEndedBesideOneWhoLeft() {
        comes("a")
        account.signOut(null, keep = true)
        comes("b", isNamed = false)
        server.off("/oauth/token").on("/oauth/token") { FakeServer.refused("device_signed_out") }
        now += 3_600_000
        assertThrows(Account.Trouble.Ended::class.java) { account.token() }
        assertEquals(Vault.UNKNOWN, vault.read().leftover)
    }

    @Test fun whatWasClearedForOneWhoHasLeftIsNotAll() {
        vault.change { Vault.Held(leftover = Vault.UNKNOWN) }
        comes("b")
        account.signOut(null, keep = true)
        // Told of what was there before the second left, some 30 s late.
        account.cleared(Vault.UNKNOWN, "of-b")
        assertEquals(Vault.UNKNOWN, vault.read().leftover)
        comes("c")
        account.cleared(Vault.UNKNOWN, "of-b")
        assertEquals(Vault.UNKNOWN, vault.read().leftover)
        account.cleared(Vault.UNKNOWN, "of-c")
        assertNull(vault.read().leftover)
    }

    @Test fun oneThatTheServerSaysNothingOfIsNotInTheWay() {
        signedIn()
        account.signOut("own")
        server.off("/oauth/revoke").on("/oauth/revoke") { FakeServer.no(403, "forbidden") }
        account.revokeWaiting()
        assertEquals(listOf("token:old"), vault.read().revoke)
    }

    @Test fun whoseTextsStayIsRemembered() {
        signedIn()
        account.signOut(null, keep = true)
        // The window goes on with it, by then with nobody signed in.
        account.signOut(null)
        account.adopt(account.turn, "d2", Account.Tokens("a", "r2", 600))
        assertEquals("u1", vault.read().leftover)
        // The same person again: nothing of theirs goes.
        assertEquals("u1", account.identify())
        assertNull(vault.read().leftover)
    }

    @Test fun anotherDeviceEndsTheOneBefore() {
        signedIn()
        account.adopt(account.turn, "d2", Account.Tokens("a", "r2", 600), former = "own")
        vault.read().run {
            assertEquals(listOf("d2", null, "r2", "u1"), listOf(device, user, refresh, leftover))
            assertEquals(listOf("token:old", "session:own"), revoke)
        }
        server.works(user = "u2")
        assertEquals("u2", account.identify())
        assertEquals("u1", vault.read().leftover)
        account.cleared("u1")
        assertNull(vault.read().leftover)
        // All of it is one write: there is no time at which one of the tokens is nowhere.
        assertTrue(file.history.size >= 3)
    }

    @Test fun theSameDeviceOrPersonLeavesNothingBehind() {
        signedIn()
        account.adopt(account.turn, "d1", Account.Tokens("a", "r2", 600))
        vault.read().run { assertEquals(listOf("u1", "r2", null, 0), listOf(user, refresh, leftover, revoke.size)) }
        account.adopt(account.turn, "d2", Account.Tokens("a", "r3", 600))
        assertEquals("u1", account.identify())
        assertNull(vault.read().leftover)
    }

    @Test fun aSignInThatComesAfterASignOutIsNotTaken() {
        signedIn()
        val turn = account.turn
        account.signOut(null)
        assertFalse(account.adopt(turn, "d2", Account.Tokens("a", "r", 600)))
        assertFalse(account.isSignedIn)
    }

    @Test fun noTokenIsInATextOfTheApps() {
        signedIn("pbr_secret")
        val all = listOf(vault.read(), Account.Tokens("access-secret", "pbr_secret", 1), account, FakeServer.tokens(1), Cookie("v-secret", "s", null), AppSignIn.Attempt("pbs_secret", "a", 0),
            Account.Trouble.Ended(Engine.End("expired")), Account.Trouble.Offline())
        for (one in all) assertFalse(one.toString(), "secret" in one.toString() || "pbr_" in one.toString() || "access-" in one.toString())
    }

    @Test fun cookies() {
        assertEquals("v=", Cookie.session(listOf("a=b", "${Cookie.SESSION}=v=; Path=/; max-age=60"))?.value)
        assertEquals(60L, Cookie.session(listOf("${Cookie.SESSION}=v; Max-Age=60"))?.seconds)
        for (none in listOf("a=b", "${Cookie.SESSION}=; Max-Age=0", "${Cookie.SESSION}=v; Max-Age=0", "petalbook_session=v", "x${Cookie.SESSION}=v")) assertNull(none, Cookie.session(listOf(none)))
    }

    @Test fun whatTheServerSaysOfTheCopiesIsKeptWithTheEndOfTheSignIn() {
        signedIn()
        server.off("/oauth/token").on("/oauth/token") { FakeServer.no(400, "invalid_grant", "petalbook_reason" to "device_signed_out", "copies" to "release", "remove" to listOf("s1", "s2")) }
        val end = Engine.End("device_signed_out", "release", listOf("s1", "s2"))
        assertEquals(end, assertThrows(Account.Trouble.Ended::class.java) { account.token() }.end)
        assertEquals(end, Vault(file).read().ended)
        // The next sign-in, and a sign-out, begin without it.
        assertTrue(account.adopt(account.turn, "d1", Account.Tokens("a", "r", 600)))
        assertNull(vault.read().ended)
        vault.change { it.with(refresh = null, ended = end) }
        account.signOut(null)
        assertNull(vault.read().ended)
    }

    @Test fun anEndThatMayPassIsNotKept() {
        signedIn()
        server.off("/oauth/token").on("/oauth/token") { FakeServer.no(400, "invalid_grant", "petalbook_reason" to "account_disabled", "copies" to "keep") }
        assertEquals("keep", assertThrows(Account.Trouble.Ended::class.java) { account.token() }.end?.copies)
        assertNull(vault.read().ended)
        assertEquals("old", vault.read().refresh)
    }
}
