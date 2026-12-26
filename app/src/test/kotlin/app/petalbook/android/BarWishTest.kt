package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The orders in which the page and the system say what concerns the bar while one types. */
class BarWishTest {
    private var timer: (() -> Unit)? = null
    private var changes = 0
    private val wish = BarWish({ _, act -> timer = act; { timer = null } }) { changes++ }
    private fun late() = timer.also { timer = null }?.invoke()

    private fun home() {
        wish.isOn("home")
        wish.says(true)
    }

    private fun types() {
        wish.keyboardComes()
        wish.says(false)
    }

    @Test fun theBarIsWantedAsTheKeyboardBeginsToGo() {
        home()
        types()
        assertFalse(wish.isWanted)
        wish.keyboardGoes(moves = true)
        assertTrue(wish.isWanted)
        // The page answers only after the keyboard has gone.
        wish.keyboardIsGone()
        assertTrue(wish.isWanted)
        wish.says(true)
        assertTrue(wish.isWanted)
        assertEquals(null, timer)
        assertEquals(0, changes)
    }

    @Test fun theSearchKeepsTheBarUnderTheKeyboard() {
        home()
        wish.layer(true)
        wish.says(true)
        wish.keyboardComes()
        assertTrue(wish.isWanted)
        wish.says(true)
        wish.keyboardGoes(moves = true)
        wish.keyboardIsGone()
        late()
        assertTrue(wish.isWanted)
        // From a document it is without a bar, and stays so.
        wish.layer(false)
        wish.isOn("document")
        wish.says(false)
        wish.layer(true)
        wish.keyboardComes()
        wish.keyboardGoes(moves = true)
        assertFalse(wish.isWanted)
        assertEquals(0, changes)
    }

    @Test fun theAnswerToTheKeyboardMayComeAfterItHasGone() {
        home()
        wish.keyboardComes()
        wish.keyboardGoes(moves = true)
        wish.says(false)
        assertTrue(wish.isWanted)
        wish.keyboardIsGone()
        wish.says(true)
        assertTrue(wish.isWanted)
        assertEquals(0, changes)
    }

    @Test fun aPageThatNeverWantsItBackIsBelievedInTheEnd() {
        home()
        types()
        wish.keyboardGoes(moves = true)
        wish.keyboardIsGone()
        late()
        assertFalse(wish.isWanted)
        assertEquals(1, changes)
        // Nor is it taken to be wanted the next time.
        types()
        wish.keyboardGoes(moves = true)
        assertFalse(wish.isWanted)
    }

    @Test fun aDialogsKeyboardGoesAndTheBarStaysAway() {
        home()
        wish.layer(true)
        wish.says(false)
        types()
        wish.keyboardGoes(moves = true)
        assertFalse(wish.isWanted)
    }

    @Test fun aDialogOpenedWithTheKeyboardUpKeepsTheBarAway() {
        home()
        types()
        wish.layer(true)
        wish.keyboardGoes(moves = true)
        assertFalse(wish.isWanted)
        // Or it is heard of only as the keyboard goes.
        wish.layer(false)
        wish.says(true)
        types()
        wish.keyboardGoes(moves = true)
        wish.layer(true)
        assertFalse(wish.isWanted)
        assertEquals(1, changes)
    }

    @Test fun aDocumentHasNoBarWhateverTheKeyboardDoes() {
        home()
        wish.isOn("document")
        wish.says(false)
        types()
        wish.keyboardGoes(moves = true)
        assertFalse(wish.isWanted)
    }

    @Test fun aDocumentOpenedWithTheKeyboardUpHasNoBar() {
        home()
        types()
        wish.isOn("document")
        wish.keyboardGoes(moves = true)
        assertFalse(wish.isWanted)
    }

    @Test fun aDocumentHeardOfAsTheKeyboardGoesHasNoBar() {
        home()
        types()
        wish.keyboardGoes(moves = true)
        wish.isOn("document")
        assertFalse(wish.isWanted)
        assertEquals(1, changes)
    }

    @Test fun aKeyboardAwayForAMomentWhileThePhoneTurnsBringsNoBar() {
        home()
        types()
        wish.keyboardGoes(moves = false)
        assertFalse(wish.isWanted)
        wish.keyboardComes()
        wish.keyboardGoes(moves = true)
        assertTrue(wish.isWanted)
    }

    @Test fun openedAgainBeforeThePageHasAnswered() {
        home()
        types()
        wish.keyboardGoes(moves = true)
        wish.keyboardComes()
        assertFalse(wish.isWanted)
        // The answer to the first closing comes now, then the one to the second opening.
        wish.says(true)
        wish.says(false)
        wish.keyboardGoes(moves = true)
        assertTrue(wish.isWanted)
    }

    @Test fun aPageLoadedAgainStartsWithoutABar() {
        home()
        types()
        wish.forget()
        wish.keyboardGoes(moves = true)
        assertFalse(wish.isWanted)
    }
}
