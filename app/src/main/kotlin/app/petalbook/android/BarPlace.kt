package app.petalbook.android

import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** A round corner of the screen at the window's lower edge: its [radius], and how far its middle is from the window's side ([across]) and from the lower edge ([up]). */
data class Corner(val radius: Int, val across: Int, val up: Int) {
    companion object { val NONE = Corner(0, 0, 0) }
}

/** Where the bar floats: a capsule over the page, clear of the window's sides and of what the system has there. All in the system's pixels, the measures in dp. */
object BarPlace {
    const val HEIGHT = 64
    /** Under the capsule, and over it to what the page keeps free. */
    const val GAP = 8
    /** What the page keeps free for it, over what is under the bar. */
    const val ROOM = GAP + HEIGHT + GAP
    private const val SIDE = 16
    private const val NARROW = 360
    private const val NARROW_SIDE = 12
    private const val WIDEST = 480
    /** Between the ground of the chosen entry and the capsule's edge. */
    const val INSIDE = 4

    /** From where to where, in a window [width] wide. [system]: what the system has at the sides. [under]: what lies under the capsule. */
    fun across(width: Int, density: Float, system: Sides, under: Int, left: Corner, right: Corner): IntRange {
        val side = ((if (width < NARROW * density) NARROW_SIDE else SIDE) * density).roundToInt()
        val from = maxOf(system.left + side, clear(left, density, under))
        val to = width - maxOf(system.right + side, clear(right, density, under))
        val wide = minOf(to - from, (WIDEST * density).roundToInt()).coerceAtLeast(0)
        val begin = from + (to - from - wide) / 2
        return begin..begin + wide
    }

    /** How far from the window's side the capsule has to stay for its own round end to keep [GAP] from the screen's round [corner]. */
    fun clear(corner: Corner, density: Float, under: Int): Int {
        if (corner.radius <= 0) return 0
        val end = HEIGHT * density / 2
        val above = maxOf(0f, corner.up - (under + GAP * density + end))
        // The two middles may be this far apart.
        val apart = corner.radius - end - GAP * density
        val aside = if (apart > above) sqrt(apart * apart - above * above) else 0f
        return maxOf(0f, corner.across - end - aside).roundToInt()
    }

    /** Whether a finger at [x], [y] is on the capsule of [width] by [height], and not beside its round ends. */
    fun isOn(x: Float, y: Float, width: Int, height: Int): Boolean {
        val end = minOf(width, height) / 2f
        val aside = maxOf(0f, end - x, x - (width - end))
        return x >= 0 && x <= width && y >= 0 && y <= height && (aside == 0f || hypot(aside, y - height / 2f) <= end)
    }

    /** The size of all names: [size], or as much less as the [widest] of them needs in the [room] of one entry, but not under [least]. */
    fun nameSize(size: Float, least: Float, widest: Float, room: Float) = if (widest <= room || widest <= 0) size else (size * room / widest).coerceIn(minOf(least, size), size)
}
