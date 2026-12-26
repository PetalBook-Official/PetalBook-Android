package app.petalbook.android

/**
 * At the end of a sign-out the server's answers that the interface keeps are taken away before a page of it is opened. [sweep] tries it
 * once, within a time that somebody can wait, and says whether all is [gone]. The page opens in any case: `signout.js` has taken the
 * word of who was signed in by then, without which the interface shows none of them. What is left is swept at the next start.
 */
class Sweeping(private val sweep: (said: (isGone: Boolean) -> Unit) -> Unit, private val gone: () -> Unit) {
    private var turn = 0
    var isBusy = false
        private set

    fun begin(opens: () -> Unit) {
        drop()
        isBusy = true
        val mine = turn
        sweep { isGone ->
            if (mine != turn) return@sweep
            drop()
            if (isGone) gone()
            opens()
        }
    }

    /** The window is closed. What is still said is not heard. */
    fun drop() {
        turn++
        isBusy = false
    }
}
