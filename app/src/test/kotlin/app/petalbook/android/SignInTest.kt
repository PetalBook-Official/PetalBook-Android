package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SignInTest {
    @Test fun whatMayChangeTheSessionIsKnown() {
        for (path in listOf("/api/login", "/api/auth/email/finish", "/api/setup", "/api/account/password", "//api//login")) assertEquals(path, SignIn.Step.IN, SignIn.Step.of("POST", path))
        for (path in listOf("/api/logout", "/api/logout/", "//api/logout")) assertEquals(SignIn.Step.OUT, SignIn.Step.of("POST", path))
        assertEquals(SignIn.Step.DELETION, SignIn.Step.of("POST", "/api/account/deletion"))
        for (path in listOf("/api/spaces/x/pages/logout", "/api/logout/x", "/logout", "/api", "/apis/logout")) assertNull(path, SignIn.Step.of("POST", path))
        for (method in listOf("GET", "HEAD")) for (path in listOf("/api/logout", "/api/session")) assertNull(SignIn.Step.of(method, path))
    }

    @Test fun theCookiesAreNamed() {
        assertEquals(listOf("pb_guest", "a"), SignIn.namesIn("pb_guest=1=2; a="))
        assertEquals(emptyList<String>(), SignIn.namesIn(null))
    }

    @Test fun theSessionIsFoundAmongTheCookies() {
        assertEquals("abc=", SignIn.sessionIn("pb_guest=1; __Host-petalbook_session=abc="))
        for (none in listOf(null, "", "pb_guest=1", "petalbook_session=abc", "x__Host-petalbook_session=abc", "__Host-petalbook_session=")) assertNull(SignIn.sessionIn(none))
    }

    @Test fun whatMayBringAnotherPerson() {
        for (path in listOf("/api/login", "/api/auth/email/finish", "/api/register/confirm", "/api/invites/accept")) assertTrue(path, SignIn.Step.isNew(path))
        for (path in listOf("/api/session/reverify/password", "/api/account", "/api/password", "/api")) assertFalse(path, SignIn.Step.isNew(path))
    }
}
