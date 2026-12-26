package app.petalbook.android

import kotlin.math.roundToInt

data class Sides(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    companion object { val NONE = Sides(0, 0, 0, 0) }
}

/** `insets`, the event: what covers the page at its edges, in CSS pixels. */
data class Insets(val top: Int, val right: Int, val bottom: Int, val left: Int)

/** The window as the system describes it, in its pixels. */
data class Window(
    val width: Int,
    val density: Float,
    /** The system's bars, the camera's cutout and, in a window of its own, the title bar. */
    val bars: Sides,
    /** How far the keyboard reaches up from the window's lower edge. */
    val keyboard: Int,
    /** The web view tells the page of the bars (`env(safe-area-inset-*)`), so the page has the whole window. */
    val pageClears: Boolean,
)

/** Who keeps clear of what: worked out in one place, for the page, the bar and what the page is told. */
data class Edges(
    /** What the app keeps free around the page. */
    val padding: Sides,
    val showsBar: Boolean,
    /** The bar is where it always is, and all of it is under the keyboard. */
    val isBarCovered: Boolean,
    /** What is under the entries of the bar, inside it. */
    val underBar: Int,
    val insets: Insets,
    /** How much of the page the keyboard covers from its lower edge, in the system's pixels. */
    val keyboard: Int,
) {
    companion object {
        /** From this width the page has its own sidebar, and there is no bar. The same limit as the web's. */
        const val WIDE = 768

        /** The strip that a keyboard on the desk leaves on the screen is less than this, in dp. The same limit as the web's. */
        const val KEYBOARD = 120

        /**
         * [barHeight]: of the bar's entries, without what is under them. [barWasShown]: for an interface that does not say
         * whether its page leaves room for the bar.
         */
        fun of(window: Window, bar: NavBar, barHeight: Int, barWasShown: Boolean): Edges {
            val bars = window.bars
            // The same with the keyboard as without, so that the page keeps its size while that moves.
            val padding = if (window.pageClears) Sides.NONE else bars
            val narrow = window.width - padding.left - padding.right < WIDE * window.density
            val typing = window.keyboard > KEYBOARD * window.density
            val under = if (typing) bars.bottom else maxOf(bars.bottom, window.keyboard)
            val covered = when {
                typing -> 0
                narrow && (bar.room ?: barWasShown) -> under + barHeight
                else -> bars.bottom
            }
            // It is not pushed up by the keyboard, and goes before one that would leave a part of it in view.
            val isCovered = typing && window.keyboard >= under + barHeight
            val showsBar = bar.visible && narrow && (!typing || isCovered) && bar.room != false
            fun css(pixels: Int) = (pixels / window.density).roundToInt().coerceAtLeast(0)
            return Edges(
                padding,
                showsBar = showsBar,
                isBarCovered = showsBar && isCovered,
                underBar = under,
                insets = Insets(css(bars.top - padding.top), css(bars.right - padding.right), css(covered - padding.bottom), css(bars.left - padding.left)),
                keyboard = maxOf(0, window.keyboard - padding.bottom),
            )
        }
    }
}
