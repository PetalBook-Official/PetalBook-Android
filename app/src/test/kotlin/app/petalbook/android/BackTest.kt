package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test fun aPageThatTakesNothingIsNotWaitedFor() {
        val back = Back()
        val press = back.press(0)
        assertEquals(Back.PAGE, press.until)
        assertTrue(back.isStuck(press))
        // Said once, and what comes late changes nothing.
        back.took(press.number)
        assertFalse(back.isStuck(press))
    }

    @Test fun aPressThatWasTakenIsOver() {
        val back = Back()
        val press = back.press(0)
        back.took(press.number)
        assertFalse(back.isStuck(press))
        assertEquals(5_000 + Back.PAGE, back.press(5_000).until)
    }

    @Test fun aSecondPressIsSentAndHasNoLongerThanTheFirst() {
        val back = Back()
        val first = back.press(0)
        val second = back.press(600)
        assertTrue(second.number > first.number)
        // Or a page that hangs would go back after the app was left for it.
        assertEquals(first.until, second.until)
        assertTrue(back.isStuck(first))
        assertFalse(back.isStuck(second))
    }

    @Test fun aPageThatTookThePressBeforeIsNotStuck() {
        val back = Back()
        val first = back.press(0)
        val second = back.press(900)
        back.took(first.number)
        // The second came too late for its time, but the page moves.
        assertFalse(back.isStuck(second))
        val third = back.press(3_000)
        assertEquals(3_000 + Back.PAGE, third.until)
        assertTrue(back.isStuck(third))
    }

    @Test fun onePressThatCameTooLateDoesNotSpoilTheNext() {
        val back = Back()
        val first = back.press(0)
        val second = back.press(850)
        back.took(first.number)
        // The page is free again, and never took the second. What comes now has its own time, also before the second's is over.
        val third = back.press(1_200)
        assertEquals(1_200 + Back.PAGE, third.until)
        assertFalse(back.isStuck(second))
        // And if it hangs from here on, the app is left for the third, before which all the others are over.
        assertEquals(third.until, back.press(1_900).until)
        assertTrue(back.isStuck(third))
    }

    @Test fun theLastOfTwoAnswersForBoth() {
        val back = Back()
        val first = back.press(0)
        val second = back.press(10)
        back.took(second.number)
        back.took(first.number)
        assertFalse(back.isStuck(first))
        assertFalse(back.isStuck(second))
    }

    @Test fun afterTheAppWasLeftAndInANewDocumentNoPressIsOpen() {
        for (end in listOf(Back::forget, Back::documentStarts)) {
            val back = Back()
            val press = back.press(0)
            end(back)
            assertFalse(back.isStuck(press))
        }
    }

    @Test fun aPageThatIsAliveAgainIsNotLeftForAPressItMissed() {
        val back = Back()
        val first = back.press(0)
        val second = back.press(300)
        back.took(first.number)
        back.missed(second.number)
        assertFalse(back.isStuck(second))
        // The next has a time of its own.
        assertEquals(5_000 + Back.PAGE, back.press(5_000).until)
        // One that was missed after the app was left, or never sent, is none.
        back.missed(9)
        assertEquals(4, back.press(5_000).number)
    }

    @Test fun ofTwoPressesTheFirstMissedShowsThatThePageLives() {
        val back = Back()
        val first = back.press(0)
        val second = back.press(900)
        back.missed(first.number)
        assertFalse(back.isStuck(second))
        // One that is made now has its whole time.
        assertEquals(1_400 + Back.PAGE, back.press(1_400).until)
    }

    @Test fun everyPressHasTheNextNumberWhateverHappens() {
        val back = Back()
        assertEquals(1, back.press(0).number)
        back.took(1)
        back.documentStarts()
        assertEquals(2, back.press(10).number)
        back.forget()
        assertEquals(3, back.press(20).number)
        // A window that is made anew goes on.
        val next = Back(3)
        val press = next.press(0)
        assertEquals(4, press.number)
        assertEquals(Back.PAGE, press.until)
        next.took(3)
        assertTrue(next.isStuck(press))
    }

    @Test fun thePageStopsBeforeTheAppLeaves() = assertTrue(Back.PAGE < Back.APP)
}
