package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BrowserTest {
    private val old = Browser.Found("old", false, false)
    private val tabs = Browser.Found("tabs", true, false)
    private val auth = Browser.Found("auth", true, true)
    private val own = Browser.Found("own", true, true)

    @Test fun whichOneIsOpened() {
        assertEquals(tabs, Browser.pick(listOf(auth, tabs, old), "tabs", "own"))
        assertEquals(old, Browser.pick(listOf(auth, old), "old", "own"))
        // None is set: the system would ask with a list of its own.
        assertEquals(auth, Browser.pick(listOf(old, tabs, auth), "android", "own"))
        assertEquals(tabs, Browser.pick(listOf(old, tabs), null, "own"))
        assertEquals(old, Browser.pick(listOf(own, old), "own", "own"))
        assertNull(Browser.pick(listOf(own), "own", "own"))
        assertNull(Browser.pick(emptyList(), null, "own"))
    }
}
