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
}
