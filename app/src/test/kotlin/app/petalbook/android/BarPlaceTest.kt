package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class BarPlaceTest {
    private fun across(width: Int, system: Sides = Sides.NONE, under: Int = 24, left: Corner = Corner.NONE, right: Corner = left) = BarPlace.across(width, 1f, system, under, left, right)

    @Test fun itKeepsClearOfTheSidesInWindowsOfAllWidths() {
        assertEquals(12..308, across(320))
        assertEquals(12..347, across(359))
        assertEquals(16..344, across(360))
        assertEquals(16..396, across(412))
        // No wider than 480, and in the middle.
        assertEquals(60..540, across(600))
        assertEquals(143..623, across(767))
        // The same with more pixels.
        assertEquals(48..1032, BarPlace.across(1080, 3f, Sides.NONE, 72, Corner.NONE, Corner.NONE))
    }

    /** The third of the five entries is the capsule's middle: it is the screen's too, whatever the screen is alike on both sides. */
    @Test fun itsMiddleIsTheWindowsOnPhonesOfAllWidths() {
        for (density in listOf(1f, 2f, 2.625f, 2.75f, 3f, 3.5f)) for (dp in 320..480) for (radius in listOf(0, 40, 80)) {
            val width = (dp * density).toInt()
            val corner = Corner((radius * density).toInt(), (radius * density).toInt(), (radius * density).toInt())
            val at = BarPlace.across(width, density, Sides.NONE, (24 * density).toInt(), corner, corner)
            assertEquals("$dp dp at $density, corner $radius", width / 2.0, (at.first + at.last) / 2.0, 0.5)
        }
    }

    @Test fun itKeepsClearOfWhatTheSystemHasAtOneSide() {
        assertEquals(106..396, across(412, Sides(90, 0, 0, 0)))
        assertEquals(16..306, across(412, Sides(0, 0, 90, 0)))
        // In the middle of what is left.
        assertEquals(175..655, across(740, Sides(90, 0, 0, 0)))
        // Where nothing is left there is none, and no error.
        assertEquals(0, across(100, Sides(60, 0, 60, 0)).run { last - first })
    }

    /** Counted from the left, whatever way the language is written: the buttons are at the side where they are. */
    @Test fun aWindowTurnedRoundHasTheMirroredPlace() {
        for (width in listOf(320, 360, 412, 600, 711)) for (side in listOf(0, 48, 90)) {
            val one = across(width, Sides(side, 0, 0, 0), left = Corner(80, 80, 80), right = Corner.NONE, under = 0)
            val other = across(width, Sides(0, 0, side, 0), left = Corner.NONE, right = Corner(80, 80, 80), under = 0)
            assertEquals(one.last - one.first, other.last - other.first)
            assertEquals("$width $side", width - one.last.toDouble(), other.first.toDouble(), 1.0)
        }
    }

    private fun round(radius: Int) = Corner(radius, radius, radius)
    /** How far the capsule's round end is from the corner of the screen. */
    private fun gap(radius: Int, side: Int, under: Int): Double {
        val x = side + 32.0; val y = under + 8 + 32.0
        if (x >= radius || y >= radius) return minOf(side, under + 8).toDouble()
        return radius - hypot(radius - x, radius - y) - 32
    }

    @Test fun roundCornersMoveItOnlyWhereTheyWouldCutIt() {
        for (radius in listOf(0, 20, 30, 40, 48)) assertEquals("$radius", 16..396, across(412, left = round(radius)))
        for (under in listOf(0, 16, 24, 48)) for (radius in 0..160 step 5) {
            val at = across(412, under = under, left = round(radius))
            assertTrue("$radius over $under: $at", gap(radius, at.first, under) >= 7.4)
            assertEquals(412, at.first + at.last)
        }
        // With nothing of the system's under it, a very round one does.
        assertTrue(across(412, under = 0, left = round(80)).first > 16)
        // Only at its side.
        assertEquals(396, across(412, under = 0, left = round(80), right = Corner.NONE).last)
        // A window that begins further up or further in has less of the corner, or nothing.
        assertEquals(16, across(412, under = 0, left = Corner(80, 80, 0)).first)
        assertEquals(16, across(412, under = 0, left = Corner(80, 0, 80)).first)
    }

    @Test fun onlyTheCapsuleTakesAFinger() {
        fun on(x: Int, y: Int) = BarPlace.isOn(x.toFloat(), y.toFloat(), 380, 64)
        for ((x, y) in listOf(0 to 32, 190 to 0, 190 to 64, 380 to 32, 32 to 1, 10 to 10 + 5)) assertTrue("$x $y", on(x, y))
        for ((x, y) in listOf(0 to 0, 4 to 4, 379 to 63, 376 to 4, -1 to 32, 381 to 32, 190 to -1, 190 to 65)) assertFalse("$x $y", on(x, y))
    }

    @Test fun theNamesShrinkTogetherButNotWithoutEnd() {
        assertEquals(12f, BarPlace.nameSize(12f, 10f, 60f, 66f), 0f)
        assertEquals(11f, BarPlace.nameSize(12f, 10f, 72f, 66f), 0.01f)
        assertEquals(10f, BarPlace.nameSize(12f, 10f, 200f, 66f), 0f)
        assertEquals(12f, BarPlace.nameSize(12f, 10f, 0f, 66f), 0f)
    }
}
