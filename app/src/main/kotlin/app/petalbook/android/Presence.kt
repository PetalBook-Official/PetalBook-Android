package app.petalbook.android

/**
 * One thing over the page that comes and goes with motion. There is never a second: the next takes its place at once. Without
 * animations it is there at once and gone at once.
 */
class Presence<V : Any>(private val coming: Moving, private val going: Moving, private val animates: () -> Boolean, private val window: Window<V>) {
    interface Window<V> {
        fun comes(view: V, timing: Timing)
        /** It can no longer be pressed or found. [gone]: it has arrived. */
        fun goes(view: V, timing: Timing, gone: () -> Unit)
        /** Out of the window, with whatever still moves it. */
        fun remove(view: V)
    }

    var shown: V? = null
        private set
    private var leaving: V? = null

    /** Something of it is still to be seen. */
    val isThere get() = shown != null || leaving != null

    /** [view] is in the window already. [moves]: it is new to the person, and not one that is drawn anew. */
    fun show(view: V, moves: Boolean = true) {
        drop()
        shown = view
        if (moves) coming.takes(animates())?.let { window.comes(view, it) }
    }

    fun hide() {
        val view = shown ?: return
        shown = null
        val timing = going.takes(animates()) ?: return window.remove(view)
        leaving = view
        window.goes(view, timing) {
            if (leaving === view) {
                leaving = null
                window.remove(view)
            }
        }
    }

    /** At once, also what is on its way out. */
    fun drop() {
        val all = listOfNotNull(leaving, shown)
        leaving = null
        shown = null
        all.forEach(window::remove)
    }
}
