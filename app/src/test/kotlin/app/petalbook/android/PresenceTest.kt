package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PresenceTest {
    private var animates = true
    /** What lies in the window. */
    private val there = mutableListOf<String>()
    private val came = mutableListOf<Pair<String, Long>>()
    private val ways = mutableListOf<() -> Unit>()
    private val presence = Presence(Moving.NOTICE_COMES, Moving.NOTICE_GOES, { animates }, object : Presence.Window<String> {
        override fun comes(view: String, timing: Timing) { came += view to timing.time }
        override fun goes(view: String, timing: Timing, gone: () -> Unit) { ways += gone }
        override fun remove(view: String) { there -= view }
    })

    private fun show(view: String, moves: Boolean = true) {
        there += view
        presence.show(view, moves)
    }

    @Test fun itComesAndGoesWithMotion() {
        show("a")
        assertEquals(listOf("a" to 200L), came)
        presence.hide()
        assertEquals(listOf("a"), there)
        assertNull(presence.shown)
        ways.single()()
        assertEquals(emptyList<String>(), there)
    }

    @Test fun aQuickSecondOneLeavesOneView() {
        show("a")
        show("b")
        assertEquals(listOf("b"), there)
        presence.hide()
        show("c")
        assertEquals(listOf("c"), there)
        // The end of a way that was cut short takes nothing with it.
        ways.single()()
        assertEquals(listOf("c"), there)
    }

    @Test fun toHideTwiceIsToHideOnce() {
        show("a")
        presence.hide()
        presence.hide()
        assertEquals(1, ways.size)
    }

    @Test fun droppedItIsGoneAtOnceAlsoOnItsWayOut() {
        show("a")
        presence.hide()
        presence.drop()
        assertEquals(emptyList<String>(), there)
        show("b")
        presence.drop()
        assertEquals(emptyList<String>(), there)
    }

    @Test fun withoutAnimationsItIsThereAndGoneAtOnce() {
        animates = false
        show("a")
        assertEquals(emptyList<Pair<String, Long>>(), came)
        presence.hide()
        assertEquals(emptyList<String>(), there)
        assertEquals(emptyList<() -> Unit>(), ways)
    }

    @Test fun oneThatIsDrawnAnewDoesNotComeAgain() {
        show("a", moves = false)
        assertEquals(emptyList<Pair<String, Long>>(), came)
        assertEquals("a", presence.shown)
    }
}
