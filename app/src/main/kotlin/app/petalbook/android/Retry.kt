package app.petalbook.android

/**
 * The page could not be loaded, and the person may try again. The notice that says so stays, busy, until the page has a
 * picture to show, or the next failure puts another notice in its place.
 */
class Retry<V : Any>(private val notices: Presence<V>, private val busy: (V) -> Unit) {
    private var isBusy = false

    fun failed(view: V) {
        isBusy = false
        notices.show(view)
    }

    /** The same failure in another [view], as for a window of another look. */
    fun redrawn(view: V) {
        notices.show(view, moves = false)
        if (isBusy) busy(view)
    }

    fun press(again: () -> Unit) {
        val view = notices.shown?.takeIf { !isBusy } ?: return
        isBusy = true
        busy(view)
        again()
    }

    fun pictured() {
        if (!isBusy) return
        isBusy = false
        notices.hide()
    }
}
