package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartTest {
    private var now = 0L
    private val due = mutableListOf<Pair<Long, () -> Unit>>()
    private var left = 0
    private var sets = 0
    private val start = start(moves = true)

    private fun start(moves: Boolean) = Start(moves, { milliseconds, act ->
        val one = now + milliseconds to act
        due += one
        ({ due -= one })
    }, { sets++ }) { left++ }

    /** The motion begins as it does where the system has no screen of its own. */
    private fun begins(of: Start = start) {
        of.pictureIsThere { false }
        pass(Start.NO_SCREEN)
    }

    private fun pass(milliseconds: Long) {
        now += milliseconds
        due.filter { it.first <= now }.forEach { due -= it; it.second() }
    }

    @Test fun thePageIsThereBeforeTheMotionHasEnded() {
        begins()
        start.pageIsThere()
        assertEquals(0, left)
        assertEquals(Start.Step.MOVES, start.step)
        start.rests()
        assertEquals(1, left)
        assertEquals(Start.Step.LEAVES, start.step)
    }

    @Test fun thePageIsThereAfterTheMotion() {
        begins()
        start.rests()
        pass(5_000)
        assertEquals(Start.Step.RESTS, start.step)
        assertEquals(0, left)
        start.pageIsThere()
        assertEquals(1, left)
    }

    @Test fun thePageIsThereBeforeTheSystemsOwnScreenHasGone() {
        start.pageIsThere()
        assertEquals(0, left)
        begins()
        assertEquals(0, left)
        start.rests()
        assertEquals(1, left)
    }

    @Test fun theSystemsOwnScreenGoesLate() {
        begins()
        start.isUncovered()
        assertEquals(2, sets)
        assertEquals(Start.Step.MOVES, start.step)
        start.rests()
        start.isUncovered()
        assertEquals(3, sets)
        start.pageIsThere()
        assertEquals(0, left)
        start.rests()
        assertEquals(1, left)
        start.isUncovered()
        start.gone()
        start.isUncovered()
        assertEquals(3, sets)
    }

    @Test fun nothingMovesWithoutAnimationsWhenTheSystemsOwnScreenGoes() {
        start(moves = false).isUncovered()
        assertEquals(0, sets)
    }

    @Test fun thePageNeverSaysAnything() {
        begins()
        start.rests()
        pass(Start.LONGEST - Start.NO_SCREEN - 1)
        assertEquals(0, left)
        pass(1)
        assertEquals(1, left)
    }

    @Test fun norIsTheMotionWaitedForLongerThanThat() {
        pass(Start.LONGEST)
        assertEquals(1, left)
        // What comes late changes nothing any more.
        begins()
        start.rests()
        start.pageIsThere()
        assertEquals(1, left)
    }

    /** Its process has ended, and the app loads it again. */
    @Test fun aPageThatIsLoadedAgainHasToSayItAgain() {
        begins()
        start.pageIsThere()
        start.pageBegins()
        start.rests()
        assertEquals(0, left)
        pass(3_000)
        start.pageBegins()
        start.pageIsThere()
        assertEquals(1, left)
    }

    @Test fun aPageThatIsLoadedAgainHasNoMoreTimeThanTheFirst() {
        begins()
        start.rests()
        pass(Start.LONGEST - Start.NO_SCREEN - 1)
        start.pageBegins()
        pass(1)
        assertEquals(1, left)
    }

    @Test fun itLeavesOnce() {
        begins()
        start.rests()
        start.pageIsThere()
        start.pageIsThere()
        pass(Start.LONGEST)
        start.rests()
        assertEquals(1, left)
        assertTrue(start.isUp)
        start.gone()
        assertFalse(start.isUp)
        start.pageIsThere()
        assertEquals(1, left)
        assertTrue(due.isEmpty())
    }

    @Test fun itMovesOnce() {
        begins()
        begins()
        start.rests()
        begins()
        pass(Start.LONGEST_WAIT)
        assertEquals(1, sets)
    }

    @Test fun noPictureComes() {
        pass(Start.LONGEST_WAIT - 1)
        assertEquals(0, sets)
        pass(1)
        assertEquals(1, sets)
        assertEquals(Start.Step.MOVES, start.step)
        start.rests()
        start.pageIsThere()
        assertEquals(1, left)
    }

    @Test fun theSystemsOwnScreenIsStillThereAfterThePicture() {
        start.pictureIsThere { true }
        pass(Start.NO_SCREEN)
        assertEquals(0, sets)
        start.isUncovered()
        assertEquals(1, sets)
        pass(Start.LONGEST_WAIT)
        assertEquals(1, sets)
    }

    /** Not even that one may hold it. */
    @Test fun theSystemsOwnScreenNeverGoes() {
        start.pictureIsThere { true }
        pass(Start.LONGEST_WAIT)
        assertEquals(1, sets)
    }

    @Test fun nothingBeginsInAWindowThatHasGone() {
        start.pictureIsThere { false }
        start.gone()
        pass(Start.LONGEST)
        assertEquals(0, sets)
    }

    @Test fun withoutMotionItRestsFromTheFirstPictureOn() {
        start.gone()
        val still = start(moves = false)
        assertEquals(Start.Step.RESTS, still.step)
        begins(still)
        pass(Start.LONGEST_WAIT)
        assertEquals(0, sets)
        still.pageIsThere()
        assertEquals(1, left)
    }
}
