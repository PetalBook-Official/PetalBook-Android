package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Test

class GroundTest {
    private val rose = Ground(0xFFFFF0F0.toInt(), false)

    @Test fun withoutOneItIsThePlainOne() {
        assertEquals(0xFFFFFFFF.toInt(), Ground.before(null, Theme.SYSTEM, night = false).color)
        assertEquals(0xFF0A0A0A.toInt(), Ground.before(null, Theme.SYSTEM, night = true).color)
        assertEquals(0xFF0A0A0A.toInt(), Ground.before(null, Theme.DARK, night = false).color)
    }

    @Test fun theKeptOneIsUsedWhileItsLookHolds() {
        assertEquals(rose, Ground.before(rose, Theme.SYSTEM, night = false))
        // Chosen in the web: the system's look does not matter.
        assertEquals(rose, Ground.before(rose, Theme.LIGHT, night = true))
    }

    @Test fun theKeptOneIsNotUsedAfterTheSystemsLookChanged() {
        assertEquals(Ground.plain(true), Ground.before(rose, Theme.SYSTEM, night = true))
        assertEquals(Ground.plain(false), Ground.before(Ground(0xFF1E1E2E.toInt(), true), Theme.SYSTEM, night = false))
    }

    /** Core's `--popover`, `--bar-ground` and `--secondary`, without a palette. */
    @Test fun whatLiesOverThePageHasCoresGrounds() {
        fun hex(vararg colors: Int) = colors.map { "%08X".format(it) }
        Ground.plain(false).run { assertEquals(listOf("FFFFFFFF", "FFFFFFFF", "FFF5F5F5"), hex(sheet, floating, quiet)) }
        Ground.plain(true).run { assertEquals(listOf("FF171717", "FF242424", "FF262626"), hex(sheet, floating, quiet)) }
    }

    @Test fun ofAPaletteTheyKeepItsColor() {
        assertEquals(rose.color, rose.sheet)
        val blue = Ground(0xFF1E1E2E.toInt(), true).sheet
        assertEquals(true, (blue and 255) > (blue shr 16 and 255))
    }
}
