package app.petalbook.android

/** Light, dark or the system's, as chosen in the web: `theme.set`. */
enum class Theme {
    LIGHT, DARK, SYSTEM;

    fun isDark(night: Boolean) = this == DARK || this == SYSTEM && night

    companion object {
        fun of(mode: Any?) = when (mode) {
            "light" -> LIGHT
            "dark" -> DARK
            "system" -> SYSTEM
            else -> null
        }
    }
}

/**
 * What lies over the page, by Core's measures, made of the page's ground and its text: on a dark page it is lighter, as a shadow
 * lifts nothing there. [sheet]: Core's `--popover`. [floating]: `--bar-ground`. [line]: its hair line, a full color, as Android
 * draws no shadow under what is seen through. [quiet]: a button on a sheet, `--secondary`.
 */
data class Over(val sheet: Int, val floating: Int, val line: Int, val quiet: Int) {
    fun toward(to: Over, part: Float) = Over(Colors.mix(sheet, to.sheet, part), Colors.mix(floating, to.floating, part), Colors.mix(line, to.line, part), Colors.mix(quiet, to.quiet, part))

    companion object {
        fun of(colors: Colors, dark: Boolean): Over {
            fun toText(share: Float) = Colors.mix(colors.ground, colors.text, share)
            return Over(if (dark) toText(0.054f) else colors.ground, if (dark) toText(0.108f) else colors.ground, toText(if (dark) 0.25f else 0.12f), toText(if (dark) 0.117f else 0.041f))
        }
    }
}

/**
 * What the app draws itself with: one form of the web's palette, and whether it is the dark one. No color is written here.
 * [ground] is also the color behind the page: seen at a start before the page is drawn, and at an edge that is dragged or turned.
 */
data class Look(val colors: Colors, val dark: Boolean, val over: Over = Over.of(colors, dark)) : Tones by colors {
    val sheet get() = over.sheet
    val floating get() = over.floating
    val line get() = over.line
    val quiet get() = over.quiet
    /** Where a press shows on something that has the color [on]. */
    fun pressed(on: Int = text) = on and 0x00FFFFFF or 0x1F000000

    companion object {
        /**
         * The form that `theme.set` says, or with `system` the system's ([night]). The page sends both forms, so the app goes from
         * one to the other without asking it, and draws its next start in the right one.
         */
        fun of(palette: Palette, theme: Theme, night: Boolean) = theme.isDark(night).let { Look(palette.of(it), it) }
    }
}

/**
 * From the look that is drawn to another, as the page goes: a picture of the page in its old colors fades out over the new ones
 * (Core's `web/src/motion.css`, `::view-transition-old(root)`: `--transition-duration-base`, `ease-out`). Seen from the app that is
 * every color on a straight way to its next.
 */
class Fade(start: Look) {
    private var from = start
    /** Where it ends: what is opened meanwhile has this one. */
    var to = start
        private set
    private var began = 0L
    private var time = 0L

    /** [moves]: whether anything may move. Without it the new look is there at once, as the page's is with less motion. */
    fun go(to: Look, now: Long, moves: Boolean) {
        // Turned round halfway it goes on from where it is.
        from = at(now)
        this.to = to
        began = now
        time = if (moves && (from.colors != to.colors || from.over != to.over)) TIME else 0
    }

    /**
     * Every color is between the two, also what is made of them. Only light or dark is the new one's from the start: the system's
     * icons at the edges have two colors and nothing between.
     */
    fun at(now: Long): Look {
        val passed = now - began
        if (passed >= time) return to
        val part = CURVE.at(passed.toDouble() / time).toFloat()
        return Look(from.colors.toward(to.colors, part), to.dark, from.over.toward(to.over, part))
    }

    fun isOver(now: Long) = now - began >= time

    companion object {
        const val TIME = 200L
        /** What CSS calls `ease-out`. */
        val CURVE = Curve(0.0, 0.0, 0.58, 1.0)
    }
}
