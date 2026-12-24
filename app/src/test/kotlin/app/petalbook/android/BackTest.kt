package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackTest {
    private val shell = BackState(BackState.Does.SHELL, false)
    private val none = BackState(BackState.Does.NONE, false)
    private fun Back.now(keyboardUp: Boolean = false, gestureRuns: Boolean = false) = decide(keyboardUp, gestureRuns)

    @Test fun backIsTheSystemsUntilThePageSaysOtherwise() {
        val back = Back()
        assertFalse(back.now())
        back.said(shell)
        assertTrue(back.now())
        back.said(none)
        assertFalse(back.now())
    }

    @Test fun aNewDocumentHasSaidNothing() {
        val back = Back()
        back.said(shell)
        back.now()
        back.documentStarts()
        assertEquals(BackState.UNKNOWN, back.state)
        assertFalse(back.now())
    }

    @Test fun nothingIsRegisteredWhileTheKeyboardIsUp() {
        val back = Back()
        back.said(shell)
        assertFalse(back.now(keyboardUp = true))
        assertTrue(back.now())
        // What is there stays there, and may go.
        assertTrue(back.now(keyboardUp = true))
        back.said(none)
        assertFalse(back.now(keyboardUp = true))
        back.said(shell)
        assertFalse(back.now(keyboardUp = true))
    }

    @Test fun nothingChangesInTheMiddleOfAGesture() {
        val back = Back()
        back.said(shell)
        back.now()
        back.said(none)
        assertTrue(back.now(gestureRuns = true))
        assertFalse(back.now())
    }

    @Test fun aPressIsSettledOnce() {
        val back = Back()
        val first = back.press()!!
        assertNull(back.press())
        assertTrue(back.settle(first))
        assertFalse(back.settle(first))
        val second = back.press()!!
        assertFalse(back.settle(first))
        assertTrue(back.settle(second))
    }

    @Test fun afterTheAppWasLeftNoPressIsOpen() {
        val back = Back()
        val press = back.press()!!
        back.forget()
        assertFalse(back.settle(press))
    }

    @Test fun aNewDocumentOwesNoAnswer() {
        val back = Back()
        val press = back.press()!!
        back.documentStarts()
        assertFalse(back.settle(press))
        assertTrue(back.press() != null)
    }

    @Test fun thePageStopsBeforeTheAppLeaves() = assertTrue(Back.PAGE < Back.APP)
}
