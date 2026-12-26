package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BarMoveTest {
    @Test fun theBarStandsStillWhileTheKeyboardMoves() {
        assertEquals(BarMove.UNDER_KEYBOARD, BarMove.of(wasTyping = false, isTyping = true, moves = true))
        assertEquals(BarMove.UNDER_KEYBOARD, BarMove.of(wasTyping = true, isTyping = false, moves = true))
    }

    @Test fun aKeyboardThatIsThereAtOnceLeavesNoTimeToMove() =
        assertEquals(BarMove.AT_ONCE, BarMove.of(wasTyping = false, isTyping = true, moves = false))

    @Test fun aKeyboardThatIsGoneWithoutAMovementMayBeBack() =
        // While a phone turns: at once, the bar would flash up.
        assertEquals(BarMove.SLIDES, BarMove.of(wasTyping = true, isTyping = false, moves = false))

    @Test fun thePageWantsTheBarBackWhileTheKeyboardGoes() {
        assertEquals(BarMove.UNDER_KEYBOARD, BarMove.asked(visible = true, moves = true, isTyping = false, withPage = false))
        assertEquals(BarMove.SLIDES, BarMove.asked(visible = true, moves = false, isTyping = false, withPage = false))
    }

    @Test fun aPageWithoutTheBarLetsItSlideAway() {
        assertEquals(BarMove.SLIDES, BarMove.asked(visible = false, moves = true, isTyping = false, withPage = false))
        assertEquals(BarMove.SLIDES, BarMove.asked(visible = false, moves = false, isTyping = false, withPage = false))
    }

    @Test fun whatThePageSaysWhileOneTypesIsNotSeen() {
        // The keyboard comes up over the bar: it is taken away only once it is covered.
        assertEquals(BarMove.UNDER_KEYBOARD, BarMove.asked(visible = false, moves = true, isTyping = true, withPage = false))
        assertEquals(BarMove.AT_ONCE, BarMove.asked(visible = false, moves = false, isTyping = true, withPage = false))
        assertEquals(BarMove.UNDER_KEYBOARD, BarMove.asked(visible = true, moves = true, isTyping = true, withPage = false))
        assertEquals(BarMove.AT_ONCE, BarMove.asked(visible = true, moves = false, isTyping = true, withPage = false))
    }

    @Test fun theBarGoesWithItsPage() {
        assertEquals(BarMove.WITH_PAGE, BarMove.asked(visible = false, moves = false, isTyping = false, withPage = true))
        assertEquals(BarMove.WITH_PAGE, BarMove.asked(visible = true, moves = false, isTyping = false, withPage = true))
        assertEquals(BarMove.WITH_PAGE, BarMove.asked(visible = false, moves = true, isTyping = false, withPage = true))
        assertEquals(BarMove.UNDER_KEYBOARD, BarMove.asked(visible = true, moves = true, isTyping = false, withPage = true))
    }

    @Test fun itRisesAsASheetAndGoesDownSooner() {
        val move = Curve(0.32, 0.72, 0.0, 1.0)
        assertEquals(Timing(320, move), BarMove.timing(shows = true, animates = true))
        assertEquals(Timing(250, move), BarMove.timing(shows = false, animates = true))
    }

    @Test fun withoutAnimationsItIsThereOrGoneAtOnce() {
        for (shows in listOf(true, false)) assertNull(BarMove.timing(shows, animates = false))
    }

    @Test fun otherInsetsMoveItAsThePageDoes() {
        assertEquals(BarMove.SLIDES, BarMove.of(wasTyping = false, isTyping = false, moves = false))
        assertEquals(BarMove.SLIDES, BarMove.of(wasTyping = false, isTyping = false, moves = true))
    }
}
