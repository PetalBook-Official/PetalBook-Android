package app.petalbook.android

import app.petalbook.android.BarSlide.HERE
import app.petalbook.android.BarSlide.TIME
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BarSlideTest {
    @Test fun anOpenedPageCoversTheBarOfTheOneBefore() {
        val away = BarSlide.away(opens = true, comes = false)
        assertEquals(1f, BarSlide.at(HERE, away, 0).seen, 0f)
        val end = BarSlide.at(HERE, away, TIME)
        assertEquals(-1f / 3, end.x, 0.001f)
        // Its left third is beside the window by then, and nothing of the rest is seen.
        assertEquals(0f, end.edge, 0.001f)
        assertEquals(0.1f, end.shade, 0.001f)
        // Back is the same the other way round.
        assertEquals(away, BarSlide.away(opens = false, comes = true))
    }

    @Test fun theBarOfAPageOnTopGoesTheWholeWidthAndIsNotCovered() {
        val away = BarSlide.away(opens = true, comes = true)
        assertEquals(away, BarSlide.away(opens = false, comes = false))
        assertEquals(1f, away.x, 0f)
        for (passed in 0..TIME step 20) BarSlide.at(away, HERE, passed).run {
            assertEquals(1f, seen, 0.001f)
            assertEquals(0f, shade, 0f)
        }
    }

    @Test fun itHasTheTimeAndTheCurveOfThePage() {
        // Worked out from cubic-bezier(0.32, 0.72, 0, 1).
        val away = BarSlide.away(opens = false, comes = false)
        assertEquals(0.777f, BarSlide.at(HERE, away, TIME / 4).x, 0.02f)
        assertEquals(1f, BarSlide.at(HERE, away, TIME).x, 0.001f)
        assertEquals(1f, BarSlide.at(HERE, away, TIME * 5).x, 0.001f)
        assertEquals(HERE, BarSlide.at(HERE, away, -5))
    }

    @Test fun aStepBeginsWithThePagesFirstPicture() {
        val step = PageStep.of(0, 1, 1000)!!
        assertTrue(step.opens)
        // Still the page before.
        step.pictured(1010)
        assertNull(step.began(1020))
        step.heard(true, 1028, null, 1030)
        assertNull(step.began(1040))
        step.pictured(1050)
        step.pictured(1200)
        assertEquals(1028L, step.began(1070))
        // The page says it better, once it has time.
        step.heard(true, null, 1044, 1200)
        step.pictured(1210)
        assertEquals(1044L, step.began(1210))
        assertFalse(step.isStill)
        assertFalse(step.isOver(1000 + PageStep.LONGEST))
        assertTrue(step.isOver(1001 + PageStep.LONGEST))
    }

    @Test fun aLatePictureIsNotSkippedOver() {
        val step = PageStep.of(0, 1, 1000)!!
        step.heard(true, 1028, null, 1030)
        step.pictured(1300)
        assertEquals(1300 - PageStep.MOMENT, step.began(1300))
    }

    @Test fun aClockThatWasSetIsNotFollowed() {
        assertEquals(1230L, PageStep.of(0, 1, 1000)!!.apply { heard(true, null, 90_000, 1230) }.began(1300))
        assertEquals(1000L, PageStep.of(0, 1, 1000)!!.apply { heard(true, null, -90_000, 1230) }.began(1300))
    }

    @Test fun aPageThatDoesNotSlideTakesNothingAlong() {
        val step = PageStep.of(0, 1, 1000)!!
        step.heard(false, null, null, 1020)
        step.pictured(1030)
        assertTrue(step.isStill)
        assertNull(step.began(1040))
    }

    @Test fun nothingWaitsForAWordThatNeverComes() {
        val step = PageStep.of(1, 0, 1000)!!
        assertEquals(2000L, step.began(2000))
        assertEquals(2000L, step.began(2016))
    }

    @Test fun onlyAStepInTheHistoryHasAWay() {
        assertFalse(PageStep.of(2, 1, 0)!!.opens)
        assertNull(PageStep.of(1, 1, 0))
        assertNull(PageStep.of(null, 1, 0))
        assertNull(PageStep.of(1, null, 0))
    }
}
