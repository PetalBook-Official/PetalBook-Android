package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TintsTest {
    private var animates = true
    private var seen = true
    private var drawn = mutableListOf<Tints.Tint>()
    /** The change that runs. */
    private var step: ((Float) -> Unit)? = null
    private var time = 0L
    private val tints = Tints({ animates }, { timing, next -> time = timing.time; step = next; { step = null } }) { drawn += it }

    private val light = Tints.Tint(0xFFFFFFFF.toInt(), Look.of(false).bar)
    private val dark = Tints.Tint(0xFF000000.toInt(), Look.of(true).bar)
    private fun last() = drawn.last()

    @Test fun theFirstIsThereAtOnce() {
        tints.to(light, seen)
        assertEquals(light, last())
        assertNull(step)
    }

    @Test fun theGroundAndTheBarGoOverTogether() {
        tints.to(light, seen)
        tints.to(dark, seen)
        assertEquals(200, time)
        assertEquals(light, last())
        step!!(0.5f)
        assertEquals(0xFF808080.toInt(), last().ground)
        assertEquals(mixed(light.bar.ground, dark.bar.ground), last().bar.ground)
        assertEquals(mixed(light.bar.pill, dark.bar.pill), last().bar.pill)
        step!!(1f)
        assertEquals(dark, last())
    }

    private fun mixed(a: Int, b: Int) = Tints.mix(a, b, 0.5f)

    @Test fun theSameAgainDoesNotStartOver() {
        tints.to(light, seen)
        tints.to(dark, seen)
        step!!(0.5f)
        val half = last()
        val running = step
        tints.to(dark, seen)
        assertEquals(half, last())
        assertEquals(running, step)
    }

    @Test fun anotherOneGoesOnFromWhereItIs() {
        tints.to(light, seen)
        tints.to(dark, seen)
        step!!(0.5f)
        val half = last()
        tints.to(light, seen)
        assertEquals(half, last())
        step!!(1f)
        assertEquals(light, last())
    }

    @Test fun withoutAnimationsAndUnseenItIsThereAtOnce() {
        tints.to(light, seen)
        animates = false
        tints.to(dark, seen)
        assertEquals(dark, last())
        assertNull(step)
        animates = true
        tints.to(light, isSeen = false)
        assertEquals(light, last())
        assertNull(step)
    }

    @Test fun endedItIsTheOneThatWasWanted() {
        tints.to(light, seen)
        tints.to(dark, seen)
        tints.end()
        assertNull(step)
        assertEquals(dark, last())
    }
}
