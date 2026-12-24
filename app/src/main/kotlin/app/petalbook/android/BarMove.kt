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
        /** For new insets of the window. [moves]: the system moves the keyboard now, and does not just say where it is. */
        fun of(wasTyping: Boolean, isTyping: Boolean, moves: Boolean) = when {
            wasTyping == isTyping -> SLIDES
            moves -> UNDER_KEYBOARD
            isTyping -> AT_ONCE
            else -> SLIDES
        }

        /** For what the page asks. It takes the bar away while one types, and wants it back as the keyboard goes. */
        fun asked(visible: Boolean, moves: Boolean, withPage: Boolean) = when {
            visible && moves -> UNDER_KEYBOARD
            withPage -> WITH_PAGE
            else -> SLIDES
        }
    }
}
