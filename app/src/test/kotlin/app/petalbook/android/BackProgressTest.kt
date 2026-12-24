package app.petalbook.android

import app.petalbook.android.BackGesture.Edge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackProgressTest {
    private fun near(expected: Float, is_: Float) = assertTrue("expected $expected but was $is_", is_ - expected in -0.001f..0.001f)

    @Test fun theFingersPlaceCountsAndNotTheSpring() {
        val way = BackProgress(60f, 1000, Edge.LEFT)
        near(0.1f, way.at(160f, 0.02f))
        near(0.5f, way.at(560f, 0.2f))
        near(0.5f, way.at(560f, 0.4f))
        // Back again, with the spring still ahead.
        near(0.1f, way.at(160f, 0.45f))
        near(0.1f, way.at(160f, 0.2f))
        near(0f, way.at(20f, 0.1f))
    }

    @Test fun fromTheRightItGoesTheOtherWay() = near(0.4f, BackProgress(940f, 1000, Edge.RIGHT).at(540f, 0.1f))

    @Test fun givenUpItRunsBackFromWhereItIs() {
        val way = BackProgress(0f, 1000, Edge.LEFT)
        near(0.6f, way.at(600f, 0.3f))
        // Let go before the spring was there: no jump.
        near(0.5f, way.at(600f, 0.25f))
        near(0.2f, way.at(600f, 0.1f))
        assertEquals(0f, way.at(600f, 0f))
    }

    @Test fun whatIsNoFingerHasTheSystemsProgress() {
        assertEquals(0f, BackProgress(Float.NaN, 1000, Edge.LEFT).at(Float.NaN, 0f))
        assertEquals(0.3f, BackProgress(Float.NaN, 1000, Edge.LEFT).at(Float.NaN, 0.3f))
        // The system says nothing yet.
        assertEquals(0f, BackProgress(0f, 1000, Edge.LEFT).at(100f, 0f))
    }
}
