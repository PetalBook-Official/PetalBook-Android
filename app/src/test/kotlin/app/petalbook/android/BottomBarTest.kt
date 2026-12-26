package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class BottomBarTest {
    private fun light(color: Int) = listOf(16 to 0.2126, 8 to 0.7152, 0 to 0.0722).sumOf { (shift, part) ->
        val c = (color shr shift and 0xFF) / 255.0
        part * if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    private fun contrast(a: Int, b: Int) = listOf(light(a), light(b)).sorted().let { (dark, bright) -> (bright + 0.05) / (dark + 0.05) }
    private fun atLeast(least: Double, a: Int, b: Int) = assertTrue("%.2f".format(contrast(a, b)), contrast(a, b) >= least)

    @Test fun namesIconsAndNumbersAreLegible() {
        assertEquals(21.0, contrast(-1, 0xFF000000.toInt()), 0.01)
        // Of the default palette. Core holds each of its palettes to pairs of its own (`web/src/lib/appColors.test.ts`).
        for (colors in listOf(Palette.DEFAULT.light, Palette.DEFAULT.dark)) colors.run {
            atLeast(4.5, onChosen, bar)
            atLeast(4.5, muted, bar)
            atLeast(3.0, onChosen, chosen)
            atLeast(4.5, onDanger, danger)
            // The number's ground beside the bar's and the pill's.
            atLeast(3.0, danger, bar)
        }
    }
}
