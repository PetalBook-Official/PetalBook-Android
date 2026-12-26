package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SweepingTest {
    private val happened = mutableListOf<String>()
    private val said = mutableListOf<(Boolean?) -> Unit>()
    private val sweeping = Sweeping({ happened += "sweep"; said += it }, { happened += "open" }, { happened += "fail" })

    @Test fun noPageIsOpenedBeforeTheAnswersAreGone() {
        sweeping.begin(isSignedIn = false)
        assertEquals(listOf("sweep"), happened)
        assertTrue(sweeping.isBusy)
        said[0](true)
        said[0](true)
        assertEquals(listOf("sweep", "open"), happened)
        assertFalse(sweeping.isBusy)
    }

    @Test fun nothingIsTakenFromSomebodyWhoHasSignedInSince() {
        sweeping.begin(isSignedIn = true)
        assertEquals(listOf("open"), happened)
    }

    @Test fun whatFailedIsTriedOnceMore() {
        sweeping.begin(isSignedIn = false)
        said[0](null)
        said[1](true)
        assertEquals(listOf("sweep", "sweep", "open"), happened)
    }

    @Test fun whereSomethingIsLeftThePageOpensWithoutTheOneWhoWasThere() {
        sweeping.begin(isSignedIn = false)
        said[0](false)
        said[1](false)
        assertEquals(listOf("sweep", "sweep", "open"), happened)
    }

    @Test fun whereNothingCouldBeDoneNoPageIsOpenedUntilItIsAskedFor() {
        sweeping.begin(isSignedIn = false)
        said[0](null)
        said[1](null)
        assertEquals(listOf("sweep", "sweep", "fail"), happened)
        sweeping.begin(isSignedIn = false)
        said[2](true)
        assertEquals("open", happened.last())
    }

    @Test fun oneThatWasBegunAnewOrDroppedSaysNothingMore() {
        sweeping.begin(isSignedIn = false)
        sweeping.begin(isSignedIn = false)
        said[0](true)
        assertEquals(listOf("sweep", "sweep"), happened)
        sweeping.drop()
        said[1](true)
        assertEquals(listOf("sweep", "sweep"), happened)
    }
}
