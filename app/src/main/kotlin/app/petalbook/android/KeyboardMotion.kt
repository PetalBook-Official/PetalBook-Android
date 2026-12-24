package app.petalbook.android

import kotlin.math.abs

/** `keyboard`, the event: Core's docs/design/apps.md §7.8. */
data class KeyboardMove(
    /** How much of the web view is covered from its lower edge when the movement is over, in the system's pixels. */
    val height: Int,
    /** In milliseconds. 0: it is there at once. */
    val duration: Int = 0,
    val curve: Curve? = null,
    /** When the system began to move it, in milliseconds since 1970: the page's clock too. Null: nothing moves. */
    val began: Long? = null,
)

/**
 * Whether the keyboard can be as high as the system says, [height] in a window of [windowWidth] by [windowHeight]. Android 11
 * takes the first one after a turn for much too high, if the one before was closed while the phone lay on its side: it
 * measures from where that one's upper edge was. The page would have next to no height for half a second, and stay shifted.
 *
 * All is in the system's pixels. Only of an upright window as tall as a phone's can this be told: in a low one a keyboard may
 * well take that much.
 */
fun isKeyboard(height: Int, windowWidth: Int, windowHeight: Int, density: Float) =
    windowHeight <= windowWidth || windowHeight < 600 * density || height * 3 <= windowHeight * 2

/** The four numbers of a cubic Bézier. The system does not name its curve, it only says where it is at a time. */
data class Curve(val x1: Double, val y1: Double, val x2: Double, val y2: Double) {
    fun at(time: Double): Double {
        // `x` only grows: the part of the way at which it is [time] is found by halving.
        var low = 0.0
        var high = 1.0
        repeat(30) { ((low + high) / 2).let { if (bend(x1, x2, it) < time) low = it else high = it } }
        return bend(y1, y2, low)
    }

    companion object {
        private fun bend(a: Double, b: Double, s: Double) = 3 * (1 - s) * (1 - s) * s * a + 3 * (1 - s) * s * s * b + s * s * s

        /** Those that Android moves the keyboard with, now or in another version. */
        private val known = listOf(Curve(0.2, 0.0, 0.0, 1.0), Curve(0.4, 0.0, 1.0, 1.0), Curve(0.0, 0.0, 0.2, 1.0), Curve(0.4, 0.0, 0.2, 1.0), Curve(0.0, 0.0, 1.0, 1.0))
        private val times = (1..19).map { it / 20.0 }

        /** Null: none of these. */
        fun of(way: (Float) -> Float): Curve? = known.firstOrNull { curve -> times.all { abs(curve.at(it) - way(it.toFloat())) < 0.01 } }
    }
}

/**
 * Turns what the system says of the keyboard into messages for the page, sent before anything moves. The system says first
 * that a movement is coming, then what the window's insets are at its end, then how long it takes.
 */
class KeyboardMotion(private val after: (Long, () -> Unit) -> () -> Unit, private val tell: (KeyboardMove) -> Unit) {
    /** Where it is, or will be when what moves now is over. */
    private var height = 0
    private var told = 0
    /** The movements that are coming or under way: one that turns back overlaps with the one before. */
    private val moving = mutableSetOf<Any>()
    val isMoving get() = moving.isNotEmpty()
    private var stopWaiting: (() -> Unit)? = null

    fun comes(movement: Any) {
        moving += movement
    }

    fun covers(height: Int) {
        this.height = height
        if (moving.isEmpty()) settle()
    }

    /**
     * [now]: in milliseconds since 1970. [duration] below 0: a finger leads it, and nobody knows where it ends. What it comes
     * to is told then.
     */
    fun starts(duration: Long, curve: Curve?, now: Long) {
        if (duration >= 0) say(if (duration > 0) KeyboardMove(height, duration.toInt(), curve, now) else KeyboardMove(height))
    }

    fun ends(movement: Any) {
        moving -= movement
        if (moving.isEmpty()) settle()
    }

    /** It has another height, and nothing moved. While a phone turns, it is said to be gone for a moment. */
    private fun settle() {
        if (height > 0 || told == 0) return say(KeyboardMove(height))
        if (stopWaiting == null) stopWaiting = after(GONE) {
            stopWaiting = null
            if (moving.isEmpty()) say(KeyboardMove(height))
        }
    }

    private fun say(move: KeyboardMove) {
        stopWaiting?.invoke()
        stopWaiting = null
        if (move.height == told) return
        told = move.height
        tell(move)
    }

    companion object {
        const val GONE = 100L
    }
}
