package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The app's times and curves against the table of Core's docs/design/motion.md. */
class MotionTest {
    private val enter = Curve(0.22, 1.0, 0.36, 1.0)
    private val move = Curve(0.32, 0.72, 0.0, 1.0)
    private val out = Curve(0.0, 0.0, 0.58, 1.0)

    @Test fun theTimesAndCurvesAreCores() {
        assertEquals(listOf(150L, 200L, 250L, 320L), listOf(Motion.FAST, Motion.BASE, Motion.SINK, Motion.RISE))
        assertEquals(listOf(enter, move, out), listOf(Motion.ENTER, Motion.MOVE, Motion.OUT))
    }

    @Test fun aNoticeRisesAndGoesSooner() {
        assertEquals(Timing(200, enter), Moving.NOTICE_COMES.takes(true))
        assertEquals(Timing(150, out), Moving.NOTICE_GOES.takes(true))
    }

    @Test fun withoutAnimationsNothingTakesTime() {
        for (moving in Moving.entries) assertNull(moving.name, moving.takes(false))
    }
}
