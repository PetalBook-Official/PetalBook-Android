package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LookTest {
    private val default = Palette.DEFAULT
    /** Another palette: every color of the default one, a little on its way to blue. */
    private val other = Palette(default.light.toward(default.dark, 0.2f).copy(ground = 0xFFECEFF4.toInt()), default.dark.copy(ground = 0xFF2E3440.toInt(), accent = 0xFF88C0D0.toInt()))
    private val light = Look(default.light, false)
    private val dark = Look(default.dark, true)

    @Test fun theFormIsTheOneThatTheWebChoseOrTheSystems() {
        assertEquals(light, Look.of(default, Theme.SYSTEM, night = false))
        assertEquals(dark, Look.of(default, Theme.SYSTEM, night = true))
        // Chosen in the web: the system's look does not matter.
        assertEquals(dark, Look.of(default, Theme.DARK, night = false))
        assertEquals(light, Look.of(default, Theme.LIGHT, night = true))
        assertEquals(Look(other.dark, true), Look.of(other, Theme.SYSTEM, night = true))
        assertEquals(Look(other.light, false), Look.of(other, Theme.LIGHT, night = true))
    }

    /** The app is started: the theme and the colors that were kept give the first frame, with no page to ask. */
    @Test fun atAStartItIsWhatWasKept() {
        val kept = other.toKeep()
        assertEquals(0xFF2E3440.toInt(), Look.of(Palette.kept(kept), Theme.of("dark")!!, night = false).ground)
        assertEquals(0xFFECEFF4.toInt(), Look.of(Palette.kept(kept), Theme.of("system")!!, night = false).ground)
        // Never started before, or by an app that kept none.
        assertEquals(light, Look.of(Palette.kept(null), Theme.SYSTEM, night = false))
        assertEquals(dark, Look.of(Palette.kept(null), Theme.SYSTEM, night = true))
    }

    @Test fun aLookHasTheColorsOfItsForm() {
        assertEquals(default.light.accent, light.accent)
        assertEquals(default.dark.onChosen, dark.onChosen)
        assertEquals(default.dark.ground, dark.ground)
    }

    /** Core's `--popover`, `--bar-ground` and `--secondary`, in the default palette. */
    @Test fun whatLiesOverThePageHasCoresGrounds() {
        fun hex(vararg colors: Int) = colors.map { "%08X".format(it) }
        light.run { assertEquals(listOf("FFFFFFFF", "FFFFFFFF", "FFF5F5F5"), hex(sheet, floating, quiet)) }
        dark.run { assertEquals(listOf("FF171717", "FF242424", "FF262626"), hex(sheet, floating, quiet)) }
    }

    @Test fun ofAPaletteTheyKeepItsColor() {
        val rose = Look(default.light.copy(ground = 0xFFFFF0F0.toInt()), false)
        assertEquals(rose.ground, rose.sheet)
        val blue = Look(default.dark.copy(ground = 0xFF1E1E2E.toInt()), true).sheet
        assertTrue((blue and 255) > (blue shr 16 and 255))
    }

    // ---- From one to another

    private val next = Look(other.light, false)

    @Test fun itGoesOverInTheTimeOfThePage() {
        val fade = Fade(light)
        assertEquals(light, fade.at(0))
        assertTrue(fade.isOver(0))
        fade.go(next, 1_000, moves = true)
        assertEquals(next, fade.to)
        assertEquals(light, fade.at(1_000))
        assertFalse(fade.isOver(1_199))
        assertTrue(fade.isOver(1_200))
        assertEquals(next, fade.at(1_200))
        assertEquals(next, fade.at(9_000))
        assertEquals(200L, Fade.TIME)
    }

    /** `ease-out`: fast first. After half the time two thirds of the way are done. */
    @Test fun onTheWayEveryColorIsBetweenTheTwo() {
        val fade = Fade(light)
        fade.go(next, 0, moves = true)
        val part = Fade.CURVE.at(0.5).toFloat()
        assertEquals(0.68f, part, 0.01f)
        assertEquals(light.colors.toward(next.colors, part), fade.at(100).colors)
        var before = 0xFF
        for (time in 0..200L step 10) {
            val blue = fade.at(time).ground and 0xFF
            assertTrue("$time", blue in 0xF4..before)
            before = blue
        }
    }

    private fun parts(color: Int) = listOf(16, 8, 0).map { color shr it and 255 }
    private fun all(look: Look) = look.run { listOf(ground, text, muted, accent, onAccent, bar, chosen, onChosen, danger, onDanger, sheet, floating, line, quiet) }

    /** Also from light to dark, and what is made of the ground and the text: nothing jumps at the start, nor at the end. */
    @Test fun fromLightToDarkNothingJumps() {
        for ((from, to) in listOf(light to dark, dark to light, light to next, dark to Look(other.light, false))) {
            val fade = Fade(from)
            fade.go(to, 0, moves = true)
            assertEquals(all(from), all(fade.at(0)))
            assertEquals(all(to), all(fade.at(200)))
            for (time in 0..200L step 5) all(fade.at(time)).forEachIndexed { which, color ->
                parts(color).forEachIndexed { part, value ->
                    val ends = listOf(parts(all(from)[which])[part], parts(all(to)[which])[part])
                    assertTrue("$which at $time", value in ends.min()..ends.max())
                }
                assertEquals(0xFF, color ushr 24)
            }
            // A picture later it has moved a little, and not half the way.
            all(fade.at(5)).zip(all(from)).forEach { (now, start) -> parts(now).zip(parts(start)).forEach { (a, b) -> assertTrue(kotlin.math.abs(a - b) <= 40) } }
        }
    }

    @Test fun withTheSystemsAnimationsOffItIsThereAtOnce() {
        val fade = Fade(light)
        fade.go(next, 1_000, moves = false)
        assertEquals(next, fade.at(1_000))
        assertTrue(fade.isOver(1_000))
        fade.go(dark, 1_000, moves = false)
        assertEquals(dark, fade.at(1_000))
    }

    @Test fun lightOrDarkIsTheNewOnesFromTheStart() {
        val fade = Fade(light)
        fade.go(dark, 0, moves = true)
        assertTrue(fade.at(0).dark)
        assertEquals(light.colors, fade.at(0).colors)
        assertTrue(fade.at(100).dark)
    }

    @Test fun turnedRoundHalfwayItGoesOnFromWhereItIs() {
        val fade = Fade(light)
        fade.go(next, 0, moves = true)
        val halfway = fade.at(60)
        fade.go(light, 60, moves = true)
        assertEquals(halfway.colors, fade.at(60).colors)
        assertFalse(fade.isOver(259))
        assertEquals(light, fade.at(260))
    }

    @Test fun toTheSameColorsThereIsNoWay() {
        val fade = Fade(light)
        fade.go(light, 500, moves = true)
        assertTrue(fade.isOver(500))
    }
}
