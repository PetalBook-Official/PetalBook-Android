package app.petalbook.android

/**
 * Closes the page before the app is ended by its own update, once nothing of it is seen: the web view then writes what the page has stored. The person may turn back at
 * any moment, and then none of what was still to come happens. [later]: does something after so many milliseconds, on the same thread.
 */
class PageEnd(private val later: (Long, () -> Unit) -> Unit, /** Whether another window lies over the page. */ private val isCovered: () -> Boolean, private val close: () -> Unit) {
    private var turn = 0
    private var then: (() -> Unit)? = null

    fun asks(isStarted: Boolean, then: () -> Unit) {
        this.then = then
        val mine = ++turn
        // Android takes its time to say that the window is covered.
        if (isStarted) later(COVERED) { if (turn == mine) covered() } else covered()
    }

    fun covered() {
        val then = then ?: return
        this.then = null
        val mine = ++turn
        // The page has just heard that it is not seen, and puts away what is typed.
        later(HEARD) {
            if (turn != mine || !isCovered()) return@later
            close()
            later(WRITTEN) { if (turn == mine) then() }
        }
    }

    /** The person is back at the page. */
    fun cancel() {
        turn++
        then = null
    }

    companion object {
        /** In milliseconds. */
        const val COVERED = 5_000L
        const val HEARD = 300L
        const val WRITTEN = 1_000L
    }
}
