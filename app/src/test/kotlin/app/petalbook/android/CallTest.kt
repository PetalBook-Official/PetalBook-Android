package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CallTest {
    private val ids = setOf("home", "search", "new", "notifications", "me")
    private fun read(name: String, vararg payload: Pair<String, Any?>) = Call.read(name, mapOf(*payload), ids)
    private fun refused(name: String, vararg payload: Pair<String, Any?>) = (runCatching { read(name, *payload) }.exceptionOrNull() as? Refusal)?.code

    private val bar = arrayOf<Pair<String, Any?>>("active" to "home", "visible" to true, "unread" to 3, "canCreate" to true)

    @Test fun theBarIsRead() {
        assertEquals(Call.Bar(NavBar("home", true, 3, true, null)), read("nav.bar", *bar))
        assertEquals(Call.Bar(NavBar("home", true, 3, true, false)), read("nav.bar", *bar, "room" to false))
    }

    @Test fun aBarThatIsNotRightIsRefused() {
        for (wrong in listOf("active" to "calendar", "active" to null, "visible" to 1, "visible" to "true", "unread" to -1, "unread" to 1.5, "unread" to "3", "unread" to true, "canCreate" to null, "room" to 0, "room" to "false")) {
            assertEquals("denied", refused("nav.bar", *bar, wrong))
        }
    }

    @Test fun backAndThemeAreChecked() {
        assertEquals(Call.BackState(true), read("nav.back.state", "canGoBack" to true))
        assertEquals("denied", refused("nav.back.state"))
        assertEquals("denied", refused("nav.back.state", "canGoBack" to 1))
        assertEquals(Call.SetTheme(Theme.DARK), read("theme.set", "mode" to "dark"))
        assertEquals("denied", refused("theme.set", "mode" to "DARK"))
        assertEquals("denied", refused("link.openExternal", "url" to 1))
    }

    @Test fun theGroundIsOpaqueAndKnowsHowBrightItIs() {
        assertEquals(Call.Painted(Ground(0xFF0A0A0A.toInt(), true)), read("document.painted", "r" to 10, "g" to 10, "b" to 10))
        assertEquals(Call.Painted(Ground(0xFFFDF6E3.toInt(), false)), read("document.painted", "r" to 253, "g" to 246, "b" to 227))
        assertEquals("denied", refused("document.painted", "r" to 256, "g" to 0, "b" to 0))
        assertEquals(Call.WentBack(3), read("back.went", "press" to 3))
        assertEquals("denied", refused("back.went", "press" to "3"))
        assertEquals("denied", refused("document.painted", "r" to 1, "g" to 0))
    }

    @Test fun whatIsNotMadeIsUnsupported() {
        for (name in listOf("", "share.send", "statusbar.share", "nav.layers", "page.print")) assertEquals("unsupported", refused(name))
        // Everything the page is told of is known here.
        for (name in Call.names) assertTrue(name, refused(name) != "unsupported")
    }
}
