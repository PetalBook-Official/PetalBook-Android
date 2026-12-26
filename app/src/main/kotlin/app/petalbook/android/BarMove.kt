package app.petalbook.android

/** How the bar at the bottom comes or goes. */
enum class BarMove {
    AT_ONCE,

    /** In or out over the window's lower edge. */
    SLIDES,

    /** With the page it belongs to, which another one slides over or uncovers ([BarSlide]). */
    WITH_PAGE,

    /** It stands still. The keyboard moves over it or off it, and the bar goes only once it is covered. */
    UNDER_KEYBOARD;

    companion object {
        /** Of [SLIDES]. Null: it is there, or gone, at once. */
        fun timing(shows: Boolean, animates: Boolean) = (if (shows) Moving.BAR_COMES else Moving.BAR_GOES).takes(animates)

        /** For new insets of the window. [moves]: the system moves the keyboard now, and does not just say where it is. */
        fun of(wasTyping: Boolean, isTyping: Boolean, moves: Boolean) = when {
            wasTyping == isTyping -> SLIDES
            moves -> UNDER_KEYBOARD
            isTyping -> AT_ONCE
            else -> SLIDES
        }

        /**
         * For what the page asks. On some pages it takes the bar away while one types, and wants it back as the keyboard goes; in the
         * search it leaves it where it is, under the keyboard.
         */
        fun asked(visible: Boolean, moves: Boolean, isTyping: Boolean, withPage: Boolean) = when {
            visible && moves -> UNDER_KEYBOARD
            withPage -> WITH_PAGE
            isTyping -> if (moves) UNDER_KEYBOARD else AT_ONCE
            else -> SLIDES
        }
    }
}
