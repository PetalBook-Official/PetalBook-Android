package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartTest {
    private var now = 0L
    private val due = mutableListOf<Pair<Long, () -> Unit>>()
    private var left = 0
    private val start = start(moves = true)

    private fun start(moves: Boolean) = Start(moves, { milliseconds, act ->
        val one = now + milliseconds to act
        due += one
        ({ due -= one })
    }) { left++ }

    private fun pass(milliseconds: Long) {
        now += milliseconds
        due.filter { it.first <= now }.forEach { due -= it; it.second() }
    }

    @Test fun thePageIsThereBeforeTheMotionHasEnded() {
        assertTrue(start.begins())
        start.pageIsThere()
        assertEquals(0, left)
        assertEquals(Start.Step.MOVES, start.step)
        start.rests()
        assertEquals(1, left)
        assertEquals(Start.Step.LEAVES, start.step)
    }

    @Test fun thePageIsThereAfterTheMotion() {
        start.begins()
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
        assertTrue(start.begins())
        assertEquals(0, left)
        start.rests()
        assertEquals(1, left)
    }

    @Test fun theSystemsOwnScreenGoesLate() {
        start.begins()
        assertTrue(start.isUncovered())
        assertEquals(Start.Step.MOVES, start.step)
        start.rests()
        assertTrue(start.isUncovered())
        start.pageIsThere()
        assertEquals(0, left)
        start.rests()
        assertEquals(1, left)
        assertFalse(start.isUncovered())
        start.gone()
        assertFalse(start.isUncovered())
    }

    @Test fun nothingMovesWithoutAnimationsWhenTheSystemsOwnScreenGoes() {
        assertFalse(start(moves = false).isUncovered())
    }

    @Test fun thePageNeverSaysAnything() {
        start.begins()
        start.rests()
        pass(Start.LONGEST - 1)
        assertEquals(0, left)
        pass(1)
        assertEquals(1, left)
    }

    @Test fun norIsTheMotionWaitedForLongerThanThat() {
        pass(Start.LONGEST)
        assertEquals(1, left)
        // What comes late changes nothing any more.
        assertFalse(start.begins())
        start.rests()
        start.pageIsThere()
        assertEquals(1, left)
    }

    /** Its process has ended, and the app loads it again. */
    @Test fun aPageThatIsLoadedAgainHasToSayItAgain() {
        start.begins()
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
        start.begins()
        start.rests()
        pass(Start.LONGEST - 1)
        start.pageBegins()
        pass(1)
        assertEquals(1, left)
    }

    @Test fun itLeavesOnce() {
        start.begins()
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
        assertTrue(start.begins())
        assertFalse(start.begins())
        start.rests()
        assertFalse(start.begins())
    }

    @Test fun withoutMotionItRestsFromTheFirstPictureOn() {
        val still = start(moves = false)
        assertEquals(Start.Step.RESTS, still.step)
        assertFalse(still.begins())
        still.pageIsThere()
        assertEquals(1, left)
    }
}
