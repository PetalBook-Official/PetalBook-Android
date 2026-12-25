package app.petalbook.android

import app.petalbook.android.BarSlide.HERE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BarSlideTest {
    private val TIME = Pace.USUAL.time
    private fun at(from: BarSlide.Look, to: BarSlide.Look, passed: Long, pace: Pace = Pace.USUAL) = BarSlide.at(from, to, passed, pace)

    @Test fun anOpenedPageCoversTheBarOfTheOneBefore() {
        val away = BarSlide.away(opens = true, comes = false)
        assertEquals(1f, at(HERE, away, 0).seen, 0f)
        val end = at(HERE, away, TIME)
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
        for (passed in 0..TIME step 20) at(away, HERE, passed).run {
            assertEquals(1f, seen, 0.001f)
            assertEquals(0f, shade, 0f)
        }
    }

    @Test fun itHasTheTimeAndTheCurveOfThePage() {
        // Worked out from cubic-bezier(0.32, 0.72, 0, 1).
        val away = BarSlide.away(opens = false, comes = false)
        assertEquals(0.777f, at(HERE, away, TIME / 4).x, 0.02f)
        assertEquals(1f, at(HERE, away, TIME).x, 0.001f)
        assertEquals(1f, at(HERE, away, TIME * 5).x, 0.001f)
        assertEquals(HERE, at(HERE, away, -5))
    }

    @Test fun aSlideBeginsWithThePagesFirstPicture() {
        val step = PageStep(true, 990, 1000)
        assertEquals(990L, step.began)
        step.pictured(1030)
        step.pictured(1200)
        assertEquals(1030L, step.began)
        assertFalse(step.isOver(1000 + Pace.USUAL.longest))
        assertTrue(step.isOver(1001 + Pace.USUAL.longest))
    }

    @Test fun aPictureAfterAGapShowsThePageAsItWasBefore() {
        val step = PageStep(true, 990, 1000)
        assertEquals(0L, step.pictured(1030))
        // One after the other, also where every second one is left out.
        assertEquals(16L, step.pictured(1046))
        assertEquals(49L, step.pictured(1079))
        // A gap of 300 ms: not at the end yet, as the page is not. The next one is at the time again.
        assertEquals(83L, step.pictured(1379))
        assertEquals(366L, step.pictured(1396))
        assertFalse(step.isStill(1396 + Pace.USUAL.longest))
        assertTrue(step.isStill(1397 + Pace.USUAL.longest))
    }

    @Test fun itNeverGoesBackHoweverThePicturesCome() {
        val random = java.util.Random(7)
        repeat(200) {
            val step = PageStep(true, 990, 1000)
            var now = 1000L; var before = 0L
            repeat(40) {
                now += random.nextInt(if (random.nextInt(4) == 0) 400 else 20)
                val passed = step.pictured(now)
                assertTrue(passed >= before && passed <= now - step.began)
                before = passed
            }
        }
    }

    @Test fun aClockThatWasSetIsNotFollowed() {
        assertEquals(1000L, PageStep(false, 90_000, 1000).began)
        assertEquals(1000 - Pace.USUAL.longest, PageStep(false, -90_000, 1000).began)
    }

    private val slow = Pace(400, Curve(0.3, 0.35, 0.1, 1.0))

    @Test fun thePageSaysHowLongAndHow() {
        assertEquals(slow, Pace.of(400L, listOf(0.3, 0.35, 0.1, 1L)))
        assertEquals(400L, Pace.of(399.6, null).time)
        val away = BarSlide.away(opens = false, comes = false)
        // Worked out from cubic-bezier(0.3, 0.35, 0.1, 1).
        assertEquals(0.575f, at(HERE, away, 100, slow).x, 0.01f)
        assertTrue(at(HERE, away, 390, slow).x < 1f)
        assertEquals(1f, at(HERE, away, 400, slow).x, 0.001f)
    }

    @Test fun whatIsNotSaidOrCannotBeIsAsBefore() {
        assertEquals(Pace.USUAL, Pace.of(null, null))
        for (ms in listOf("400", 0L, -400L, 99L, 1001L, Double.NaN, Double.POSITIVE_INFINITY, true, listOf(400L))) assertEquals("$ms", slow.copy(time = 320), Pace.of(ms, listOf(0.3, 0.35, 0.1, 1.0)))
        for (curve in listOf("ease", emptyList<Any>(), listOf(0.3, 0.35, 0.1), listOf(0.3, 0.35, 0.1, 1.0, 1.0), listOf(0.3, 0.35, null, 1.0), listOf(0.3, "0", 0.1, 1.0), listOf(-0.1, 0.0, 0.1, 1.0), listOf(0.3, 0.0, 1.1, 1.0), listOf(0.3, 9.0, 0.1, 1.0), listOf(0.3, 0.0, 0.1, Double.NaN)))
            assertEquals("$curve", Pace.USUAL.copy(time = 400), Pace.of(400L, curve))
    }

    @Test fun aSlowerPageHasLonger() {
        val step = PageStep(true, 990, 1000, slow)
        assertFalse(step.isOver(1800))
        assertTrue(step.isOver(1801))
        assertEquals(200L, PageStep(true, -90_000, 1000, slow).began)
    }
}
