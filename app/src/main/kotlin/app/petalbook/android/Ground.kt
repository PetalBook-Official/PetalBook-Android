package app.petalbook.android

import kotlin.math.roundToInt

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

/** The color behind the page: seen at a start before the page is drawn, and at an edge that is dragged or turned. */
data class Ground(val color: Int, val dark: Boolean) {
    /** What lies over the page, by Core's measures: on a dark page it is lighter, as a shadow lifts nothing there. A sheet (`--popover`), */
    val sheet get() = if (dark) toText(0.054f) else color
    /** what floats (`--bar-ground`), */
    val floating get() = if (dark) toText(0.108f) else color
    /** its hair line, a full color, as Android draws no shadow under what is seen through, */
    val line get() = toText(if (dark) 0.25f else 0.12f)
    /** and a button on a sheet (`--secondary`). */
    val quiet get() = toText(if (dark) 0.117f else 0.041f)

    private fun toText(share: Float): Int {
        val text = Look.of(dark).text
        fun part(shift: Int): Int { val from = color shr shift and 255; return (from + ((text shr shift and 255) - from) * share).roundToInt() shl shift }
        return 0xFF shl 24 or part(16) or part(8) or part(0)
    }

    companion object {
        /** Core's `--background` without a palette. */
        fun plain(dark: Boolean) = Ground(if (dark) 0xFF0A0A0A.toInt() else 0xFFFFFFFF.toInt(), dark)

        /**
         * The one to show before the page has said its own. The one [kept] may be of a palette, but it is of a light or of a
         * dark page: it is of no use once the page will be the other one, as when the system's theme changed meanwhile.
         */
        fun before(kept: Ground?, theme: Theme, night: Boolean): Ground {
            val dark = theme.isDark(night)
            return kept?.takeIf { it.dark == dark } ?: plain(dark)
        }
    }
}
