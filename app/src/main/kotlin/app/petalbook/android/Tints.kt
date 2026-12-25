package app.petalbook.android

import kotlin.math.roundToInt

/**
 * What the app colors itself, the ground and the bar, goes over from one to the next. The first is there at once, and so is
 * every one without animations or while nobody sees it.
 */
class Tints(
    private val animates: () -> Boolean,
    /** Goes from 0 to 1 in that time, and says how to stop it. */
    private val runs: (Timing, (Float) -> Unit) -> () -> Unit,
    private val draws: (Tint) -> Unit,
) {
    data class Tint(val ground: Int, val bar: Look.Bar)

    private var shown: Tint? = null
    private var wanted: Tint? = null
    private var stop: (() -> Unit)? = null

    fun to(tint: Tint, isSeen: Boolean) {
        // Said again, as for a bar that is new: whatever runs goes on.
        if (tint == wanted) return again()
        wanted = tint
        stop?.invoke()
        stop = null
        val from = shown
        val timing = Moving.THEME.takes(animates())
        if (from == null || timing == null || !isSeen) return put(tint)
        put(from)
        stop = runs(timing) { put(mix(from, tint, it)) }
    }

    /** Draws once more what is seen now. */
    fun again() {
        shown?.let(draws)
    }

    fun end() {
        stop?.invoke()
        stop = null
        wanted?.let(::put)
    }

    private fun put(tint: Tint) {
        shown = tint
        draws(tint)
    }

    companion object {
        fun mix(a: Int, b: Int, part: Float): Int {
            fun of(shift: Int): Int { val from = a shr shift and 255; return (from + ((b shr shift and 255) - from) * part).roundToInt() shl shift }
            return of(24) or of(16) or of(8) or of(0)
        }

        private fun mix(a: Tint, b: Tint, part: Float): Tint {
            fun of(color: Look.Bar.() -> Int) = mix(a.bar.color(), b.bar.color(), part)
            return Tint(mix(a.ground, b.ground, part), Look.Bar(of { ground }, of { pill }, of { chosen }, of { muted }, of { count }, of { onCount }))
        }
    }
}
