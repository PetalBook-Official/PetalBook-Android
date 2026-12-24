package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The orders in which the system says things of the keyboard. */
class KeyboardMotionTest {
    private val said = mutableListOf<KeyboardMove>()
    private var timer: (() -> Unit)? = null
    private val curve = Curve(0.2, 0.0, 0.0, 1.0)
    private val motion = KeyboardMotion({ _, act -> timer = act; { timer = null } }, said::add)
    private fun drain() = said.toList().also { said.clear() }
    private fun late() = timer.also { timer = null }?.invoke()

    private fun move(name: String, height: Int, duration: Long = 285) {
        motion.comes(name)
        motion.covers(height)
        motion.starts(duration, curve, NOW)
    }

    @Test fun itIsToldWhereItGoesAsItBegins() {
        motion.comes("in")
        motion.covers(1008)
        assertEquals(emptyList<KeyboardMove>(), drain())
        motion.starts(285, curve, NOW)
        assertEquals(listOf(KeyboardMove(1008, 285, curve, NOW)), drain())
        // The insets come once more, and at the end: nothing new.
        motion.covers(1008)
        motion.ends("in")
        move("out", 0, 200)
        motion.ends("out")
        late()
        assertEquals(listOf(KeyboardMove(0, 200, curve, NOW)), drain())
    }

    @Test fun whenItTurnsBackTheLastWordCounts() {
        move("in", 1008)
        motion.comes("out")
        // The end of the first comes when the second is announced already.
        motion.ends("in")
        motion.covers(0)
        motion.starts(200, curve, NOW)
        motion.ends("out")
        assertEquals(listOf(KeyboardMove(1008, 285, curve, NOW), KeyboardMove(0, 200, curve, NOW)), drain())
    }

    @Test fun anotherHeightWithoutAMovementIsToldAtOnce() {
        move("in", 1008)
        motion.ends("in")
        drain()
        motion.covers(1140)
        assertEquals(listOf(KeyboardMove(1140)), drain())
    }

    @Test fun onlyAMovementHasABeginning() {
        move("in", 1008)
        motion.ends("in")
        motion.covers(1140)
        assertEquals(listOf(NOW, null), drain().map { it.began })
    }

    @Test fun withoutAnimationsItIsThereAtOnce() {
        move("in", 1008, 0)
        assertEquals(listOf(KeyboardMove(1008)), drain())
    }

    @Test fun whileThePhoneTurnsItIsNotSaidToBeGone() {
        motion.covers(1008)
        drain()
        motion.covers(0)
        motion.covers(700)
        late()
        assertEquals(listOf(KeyboardMove(700)), drain())
        motion.covers(0)
        assertEquals(emptyList<KeyboardMove>(), drain())
        late()
        assertEquals(listOf(KeyboardMove(0)), drain())
    }

    @Test fun whereAFingerLeadsItOnlyTheEndIsTold() {
        motion.covers(1008)
        drain()
        motion.comes("finger")
        motion.starts(-1, null, NOW)
        motion.ends("finger")
        assertEquals(emptyList<KeyboardMove>(), drain())
        motion.comes("finger")
        motion.starts(-1, null, NOW)
        motion.covers(0)
        motion.ends("finger")
        late()
        assertEquals(listOf(KeyboardMove(0)), drain())
    }

    @Test fun aKeyboardThatFloatsCoversNothing() {
        move("in", 0)
        motion.ends("in")
        assertEquals(emptyList<KeyboardMove>(), drain())
    }

    @Test fun theCurveIsFoundByItsPoints() {
        val system = Curve(0.2, 0.0, 0.0, 1.0)
        assertEquals(system, Curve.of { system.at(it.toDouble()).toFloat() })
        assertEquals(Curve(0.0, 0.0, 1.0, 1.0), Curve.of { it })
        assertNull(Curve.of { it * it * it * it })
        assertEquals(0.5, Curve(0.0, 0.0, 1.0, 1.0).at(0.5), 0.0001)
    }

    private companion object { const val NOW = 1_800_000_000_000L }
}
