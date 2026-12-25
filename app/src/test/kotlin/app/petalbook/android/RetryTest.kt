package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RetryTest {
    private var animates = true
    private val there = mutableListOf<String>()
    private val ways = mutableListOf<() -> Unit>()
    private val busy = mutableListOf<String>()
    private var opened = 0
    private val notices = Presence(Moving.FAILURE_COMES, Moving.FAILURE_GOES, { animates }, object : Presence.Window<String> {
        override fun comes(view: String, timing: Timing) = Unit
        override fun goes(view: String, timing: Timing, gone: () -> Unit) { ways += gone }
        override fun remove(view: String) { there -= view }
    })
    private val retry = Retry(notices) { busy += it }

    private fun failed(view: String) {
        there += view
        retry.failed(view)
    }
    private fun press() = retry.press { opened++ }

    @Test fun theNoticeStaysBusyUntilThePageIsSeen() {
        failed("a")
        press()
        assertEquals("a", notices.shown)
        assertEquals(listOf("a"), busy)
        assertEquals(1, opened)
        retry.pictured()
        assertNull(notices.shown)
        ways.single()()
        assertEquals(emptyList<String>(), there)
    }

    @Test fun itTakesNoSecondPress() {
        failed("a")
        press()
        press()
        assertEquals(1, opened)
    }

    @Test fun aNewFailureTakesItsPlace() {
        failed("a")
        press()
        failed("b")
        assertEquals(listOf("b"), there)
        // Its own page was not tried yet.
        retry.pictured()
        assertEquals("b", notices.shown)
        press()
        assertEquals(2, opened)
    }

    @Test fun drawnAnewItIsAsBusyAsBefore() {
        failed("a")
        press()
        there += "b"
        retry.redrawn("b")
        assertEquals(listOf("b"), there)
        assertEquals(listOf("a", "b"), busy)
        retry.pictured()
        assertNull(notices.shown)
    }

    @Test fun withoutAnimationsItGoesAtOnce() {
        animates = false
        failed("a")
        press()
        retry.pictured()
        assertEquals(emptyList<String>(), there)
        assertEquals(emptyList<() -> Unit>(), ways)
    }
}
