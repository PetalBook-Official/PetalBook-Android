package app.petalbook.android.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HandoverTest {
    private val did = mutableListOf<String>()
    private val handover = Handover<String> { did += "abandoned $it" }
    private fun opens(by: String, id: Int = 7) = handover.opens(by) { did += "opened $id"; id }
    private fun commits(by: String) = handover.commits(by) { did += "committed" }

    @Test fun whoTurnsBackWhileThePackageIsReadGetsNoInstallation() {
        handover.begins("a")
        assertTrue(handover.leaves("a"))
        assertNull(opens("a"))
        assertFalse(commits("a"))
        assertEquals(emptyList<String>(), did)
    }

    @Test fun andNoneThatWasBegun() {
        handover.begins("a")
        assertEquals(7, opens("a"))
        assertTrue(handover.leaves("a"))
        assertFalse(commits("a"))
        assertEquals(listOf("opened 7", "abandoned 7"), did)
        assertFalse("its answer is nobody's", handover.isOf(7))
    }

    @Test fun onceItIsWithAndroidNobodyTurnsBackUntilItHasSpoken() {
        handover.begins("a")
        opens("a")
        assertTrue(commits("a"))
        assertFalse(handover.leaves("a"))
        assertTrue(handover.isWanted("a"))
        assertEquals("a", handover.asks())
        assertTrue(handover.leaves("a"))
        assertEquals(listOf("opened 7", "committed", "abandoned 7"), did)
    }

    /** Pressed again while the thread is still at the one that was left. */
    @Test fun theOneBeforeDoesNotGoOnForTheNext() {
        handover.begins("a")
        opens("a")
        handover.leaves("a")
        handover.begins("b")
        assertFalse(commits("a"))
        assertNull(opens("a", 8))
        assertEquals(9, opens("b", 9))
        assertTrue("one that is no more takes nothing from it", handover.leaves("a"))
        assertTrue(commits("b"))
        assertEquals("b", handover.ends())
        assertNull(handover.ends())
    }

    @Test fun aWindowThatIsGoneWaitsForNothing() {
        handover.begins("a")
        opens("a")
        commits("a")
        handover.gone("a")
        assertFalse(handover.isWanted("a"))
        assertNull(handover.asks())
    }

    @Test fun aQuestionWaitsForTheWindowToBeInFront() {
        val asked = InFront<String> { did += it }
        asked.takes("1")
        assertEquals(emptyList<String>(), did)
        asked.resumed()
        asked.takes("2")
        asked.paused()
        asked.takes("3")
        assertEquals(listOf("1", "2"), did)
        asked.resumed()
        asked.paused()
        asked.resumed()
        assertEquals("each once", listOf("1", "2", "3"), did)
    }
}
