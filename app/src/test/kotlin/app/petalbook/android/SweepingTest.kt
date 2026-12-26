package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SweepingTest {
    private val happened = mutableListOf<String>()
    private val said = mutableListOf<(Boolean) -> Unit>()
    private val sweeping = Sweeping({ happened += "sweep"; said += it }) { happened += "gone" }
    private fun begin() = sweeping.begin { happened += "open" }

    @Test fun noPageIsOpenedBeforeTheAnswersAreGone() {
        begin()
        assertEquals(listOf("sweep"), happened)
        assertTrue(sweeping.isBusy)
        said[0](true)
        said[0](true)
        assertEquals(listOf("sweep", "gone", "open"), happened)
        assertFalse(sweeping.isBusy)
    }

    /** The page opens without the word of who was signed in, so the app can be used; the next start sweeps again. */
    @Test fun whereItFailsThePageOpensAtOnceAndItIsNotSaidToBeDone() {
        begin()
        said[0](false)
        assertEquals(listOf("sweep", "open"), happened)
        assertFalse(sweeping.isBusy)
    }

    @Test fun oneThatWasBegunAnewOrDroppedSaysNothingMore() {
        begin()
        begin()
        said[0](true)
        assertEquals(listOf("sweep", "sweep"), happened)
        sweeping.drop()
        said[1](true)
        assertEquals(listOf("sweep", "sweep"), happened)
    }
}
