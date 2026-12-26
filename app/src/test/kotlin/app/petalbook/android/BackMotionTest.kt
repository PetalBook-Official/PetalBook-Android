package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackMotionTest {
    private fun of(isWide: Boolean = false, animates: Boolean = true, asks: Boolean = false, isKnown: Boolean = true) = BackMotion.of(isWide, animates, asks, isKnown)

    @Test fun eachWindowHasItsWay() {
        assertEquals(BackMotion.SLIDE, of())
        assertEquals(BackMotion.NUDGE, of(isKnown = false))
        assertEquals(BackMotion.LITTLE, of(asks = true))
        assertEquals(BackMotion.LITTLE, of(asks = true, isKnown = false))
        assertEquals(BackMotion.FADE, of(isWide = true))
        assertEquals(BackMotion.STILL, of(isWide = true, asks = true))
        for (wide in listOf(true, false)) assertEquals(BackMotion.STILL, of(isWide = wide, animates = false))
    }

    @Test fun thePageIsWhereTheFingerIs() {
        assertEquals(0.4f, BackMotion.SLIDE.held(0.4f, 0.04f).page)
        assertEquals(0.02f, BackMotion.LITTLE.held(0.5f, 0.04f).page)
        assertEquals(0f, BackMotion.FADE.held(0.5f, 0.04f).page)
        for (motion in BackMotion.entries) assertEquals(0f, motion.held(0f, 0.04f).page)
    }

    @Test fun thePageBeforeEndsInItsPlace() {
        for (motion in BackMotion.entries) assertEquals(0f to 0f, motion.gone.run { before to shade })
    }

    @Test fun thePageBeforeStandsAsUnderAPageThatSlides() {
        val below = BackMotion.SLIDE.held(0f, 0.04f)
        assertEquals(-1f / 3, below.before)
        assertEquals(0.1f, below.shade)
    }

    @Test fun letGoItIsAsInTheWeb() {
        val enter = Curve(0.22, 1.0, 0.36, 1.0)
        for (motion in listOf(BackMotion.SLIDE, BackMotion.NUDGE, BackMotion.FADE)) assertEquals(Timing(200, enter), motion.lets.takes(true))
        // What would ask first is back before the question.
        assertEquals(Timing(150, enter), BackMotion.LITTLE.lets.takes(true))
        // The picture that fades off the page that has arrived.
        assertEquals(Timing(150, Curve(0.0, 0.0, 0.58, 1.0)), Moving.LIFT.takes(true))
    }

    @Test fun withoutAnimationsNothingMovesOrTakesTime() {
        assertEquals(BackMotion.STILL, of(animates = false))
        for (motion in BackMotion.entries) assertNull(motion.lets.takes(false))
        assertNull(Moving.LIFT.takes(false))
    }

    @Test fun nothingBlankSlidesOut() {
        for (motion in listOf(BackMotion.SLIDE, BackMotion.NUDGE, BackMotion.FADE)) {
            assertEquals(BackGesture.Hold.YES, motion.holds(hasPicture = true, isTaken = false))
            assertEquals(BackGesture.Hold.YES, motion.holds(hasPicture = true, isTaken = true))
            assertEquals(BackGesture.Hold.SOON, motion.holds(hasPicture = false, isTaken = true))
            assertEquals(BackGesture.Hold.NO, motion.holds(hasPicture = false, isTaken = false))
        }
        // It only gives way a little, and needs none.
        assertEquals(BackGesture.Hold.YES, BackMotion.LITTLE.holds(hasPicture = false, isTaken = false))
        assertEquals(BackGesture.Hold.NO, BackMotion.STILL.holds(hasPicture = true, isTaken = false))
    }
}
