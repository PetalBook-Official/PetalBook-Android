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

/** The color behind the page: seen at a start before the page is drawn, and at an edge that is dragged or turned. */
data class Ground(val color: Int, val dark: Boolean) {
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
