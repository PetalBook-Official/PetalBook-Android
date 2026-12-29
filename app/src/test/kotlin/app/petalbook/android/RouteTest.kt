package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteTest {
    @Test fun apiIsTheServers() {
        for (path in listOf("/api", "/api/", "/api/meta", "//api/meta", "/api/a.html")) assertEquals(Route.Server, Route.of(path))
    }

    @Test fun whatIsTheAppsIsNotThePages() {
        for (path in listOf("/api/app", "/api/app/", "/api/app/session", "//api//app/signin", "/API/App/session", "/oauth/token", "/OAuth/authorize", "//oauth", "/oauth/clients/android")) assertEquals(path, Route.Nothing, Route.of(path))
        for (path in listOf("/api/apps", "/api/spaces/app")) assertEquals(path, Route.Server, Route.of(path))
    }

    @Test fun onlyTheCallsOfASignInAreTheApps() {
        for ((method, path) in listOf("POST" to "/api/login", "POST" to "/api/invites/accept", "GET" to "/api/session")) assertTrue(path, Route.isSignIn(method, path))
        for ((method, path) in listOf("GET" to "/api/login", "PUT" to "/api/login", "POST" to "/api/login/x", "POST" to "/api/spaces", "POST" to "/api/app/session", "PUT" to "/api/spaces/s/pages/p", "post" to "/api/login")) assertFalse(path, Route.isSignIn(method, path))
        for ((_, paths) in Route.signIns) for (path in paths) assertEquals(path, Route.Server, Route.of(path))
    }

    /** The server's `heldAlways` and `heldForPassword`: what a sign-in still reaches that waits for a new password. */
    @Test fun aSignInThatWaitsForAPassword() {
        val held = listOf("GET /api/session", "GET /api/meta", "GET /api/auth/providers", "GET /api/account", "POST /api/logout", "POST /api/account/password", "GET /api/session/reverify", "POST /api/session/reverify/password",
            "POST /api/session/reverify/passkey/begin", "POST /api/session/reverify/passkey/finish", "POST /api/session/reverify/email/begin", "POST /api/session/reverify/email/finish", "POST /api/session/reverify/signin/start")
        for (route in held) assertTrue(route, route.split(' ').let { (method, path) -> Route.isSignIn(method, path) })
        for (path in listOf("/api/session/reverify", "/api/session/reverify/x", "/api/session/verify/passkey/begin", "/api/session/emergency/begin")) assertFalse(path, Route.isSignIn("POST", path))
    }

    @Test fun pagesAreTheInterfacesOwn() {
        for (path in listOf("/", "", "/me", "/s/default/p/01F", "/s/default/f/a.b", "/p/x.y", "/apis")) assertEquals(Route.File("index.html"), Route.of(path))
    }

    @Test fun whereNobodyHasToBeSignedIn() {
        for (path in listOf("/login", "/login/sso", "/register/confirm", "/invite", "/reset-password")) assertTrue(path, Route.isSignInPage(path))
        for (path in listOf("/", "/s/login", "/s/default/p/login", "/me", "/logins")) assertFalse(path, Route.isSignInPage(path))
        for (path in listOf("/rules", "/l/x", "/shared/s/p")) assertTrue(path, Route.isOpenPage(path))
        for (path in listOf("/", "/shared", "/s/l", "/me")) assertFalse(path, Route.isOpenPage(path))
    }

    @Test fun onlyPagesAreTheInterface() {
        for (path in listOf("/", "/me", "/s/default/f/a.b")) assertTrue(Route.isInterface(path))
        for (path in listOf("/x.txt", "/device/x", "/api/meta", "/assets/a.js")) assertFalse(Route.isInterface(path))
    }

    @Test fun filesAreFiles() {
        assertEquals(Route.File("assets/index-1.js"), Route.of("/assets/index-1.js"))
        assertEquals(Route.File("favicon.svg"), Route.of("/favicon.svg"))
    }

    @Test fun nothingLeavesTheFolder() {
        for (path in listOf("/../bridge.js", "/assets/../../bridge.js", "/s/..", "/./x.js", "/a\\..\\b.js", "/a\u0000.js", "/device", "/device/api", "/device/api/", "/device/x", "//device/api/spaces", "/device/api/../x")) assertEquals(Route.Nothing, Route.of(path))
    }

    @Test fun whatWouldBeShownIsKnown() {
        assertTrue(Route.isShown(true, emptyMap()))
        assertTrue(Route.isShown(false, mapOf("Accept" to "text/html,application/xhtml+xml")))
        assertTrue(Route.isShown(false, mapOf("accept" to "text/html")))
        assertTrue(Route.isShown(false, mapOf("Accept" to "*/*", "sec-fetch-dest" to "iframe")))
        assertFalse(Route.isShown(false, mapOf("Accept" to "*/*", "Sec-Fetch-Dest" to "empty")))
        assertFalse(Route.isShown(false, mapOf("Accept" to "application/json")))
    }

    @Test fun aFileOfASpace() {
        for (file in listOf("/api/spaces/s/files/assets/a/x.pdf", "/api/shared/s/p/files/x.png")) assertTrue(file, Route.isFile(file))
        for (other in listOf("/api/spaces/s/files", "/api/spaces/s/pages/files/x", "/api/auth/oidc/files/start", "/api/shared/s/files/x", "/s/s/files/x", "/api/spaces/s/files/../x", "/api")) assertFalse(other, Route.isFile(other))
    }

    @Test fun theEnginesIsNeitherAFileNorTheServers() {
        for (path in listOf("/device/api/spaces", "/device/api/spaces/s1/files/a.png", "/device/api/session")) {
            assertEquals(Route.Device, Route.of(path))
            assertFalse(Route.isInterface(path))
        }
        assertTrue(Route.isFile("/device/api/spaces/s1/files/a.png"))
        assertFalse(Route.isFile("/device/api/spaces"))
    }

    @Test fun thePagesOfThisDeviceHaveAnAddressOfTheirOwnForAnAccount() {
        for (path in listOf("/device/local/api/spaces", "/device/local/api/handover/u1", "/device/local/api/spaces/s/files/a.png")) {
            assertEquals(path, Route.DeviceLocal, Route.of(path))
            assertFalse(path, Route.isInterface(path))
            assertFalse(path, Route.isFile(path))
        }
        for (path in listOf("/device/local", "/device/local/api", "/device/local/api/", "/device/local/x/y", "//device/local/api/spaces", "/device/local/api/../../api/spaces")) assertEquals(path, Route.Nothing, Route.of(path))
        assertEquals("/device/api/spaces/s/export?folder=&top=0", Route.ofLocal("/device/local/api/spaces/s/export?folder=&top=0"))
        for (path in listOf("/device/api/spaces", "/device/loc%61l/api/spaces", "/api/spaces")) assertEquals(path, null, Route.ofLocal(path))
    }

    @Test fun anAccountsPageWritesNothingThereButWhatWasCopied() {
        assertTrue(Route.isHandover("PUT", "/device/local/api/handover/u-1_A"))
        for ((method, path) in listOf("POST" to "/device/local/api/handover/u1", "PUT" to "/device/local/api/handover/", "PUT" to "/device/local/api/handover/a/b", "PUT" to "/device/local/api/handover/a?x", "PUT" to "/device/local/api/spaces/s", "PUT" to "/device/api/handover/u1"))
            assertFalse("$method $path", Route.isHandover(method, path))
    }

    @Test fun aSharedFileIsAskedForByItsItemAndNumberAlone() {
        assertEquals(Route.Shared("0a-1", 0), Route.of("/device/share/0a-1/0"))
        assertEquals(Route.Shared("0a-1", 19), Route.of("/device/share/0a-1/19"))
        for (path in listOf("/device/share/0a-1", "/device/share/0a-1/0/x", "/device/share/0a-1/-1", "/device/share/0a-1/01", "/device/share/../0", "/device/share/A/0", "/device/share//0a-1/0", "/device/share/0a-1/item.json", "/device/share/0a-1/100"))
            assertEquals(path, Route.Nothing, Route.of(path))
    }
}
