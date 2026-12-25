package app.petalbook.android

import app.petalbook.android.BarSlide.HERE
import app.petalbook.android.BarSlide.TIME
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test fun aSlideBeginsWhenThePageSays() {
        val step = PageStep(true, 990, 1000)
        step.pictured(1010)
        step.pictured(1200)
        assertEquals(990L, step.began)
        assertFalse(step.isOver(1000 + PageStep.LONGEST))
        assertTrue(step.isOver(1001 + PageStep.LONGEST))
    }

    @Test fun aLatePictureIsNotSkippedOver() {
        val step = PageStep(true, 990, 1000)
        step.pictured(1300)
        step.pictured(1400)
        assertEquals(1300 - PageStep.MOMENT, step.began)
    }

    @Test fun aClockThatWasSetIsNotFollowed() {
        assertEquals(1000L, PageStep(false, 90_000, 1000).began)
        assertEquals(1000 - PageStep.LONGEST, PageStep(false, -90_000, 1000).began)
    }
}
