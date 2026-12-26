package app.petalbook.android

/**
 * At the end of a sign-out the server's answers that the interface keeps are taken away before a page of it is opened: whoever
 * comes next would be shown them without a network. [sweep] tries it, and says whether all is gone, or null where nothing could be
 * done at all. [opens] the page; [fails]: nothing is opened, and it is tried again when the person asks, or at the next start.
 */
class Sweeping(private val sweep: (said: (isGone: Boolean?) -> Unit) -> Unit, private val opens: () -> Unit, private val fails: () -> Unit) {
    private var turn = 0
    var isBusy = false
        private set

    /** [isSignedIn]: somebody has signed in since, and what is kept is theirs. */
    fun begin(isSignedIn: Boolean) {
        drop()
        if (isSignedIn) return opens()
        isBusy = true
        attempt(turn, isLast = false)
    }

    private fun attempt(mine: Int, isLast: Boolean) {
        var isSaid = false
        sweep { isGone ->
            if (isSaid || mine != turn) return@sweep
            isSaid = true
            if (isGone != true && !isLast) return@sweep attempt(mine, isLast = true)
            drop()
            // Where something is left, the interface has at least no word of who was signed in, and shows none of it.
            if (isGone == null) fails() else opens()
        }
    }

    /** The window is closed. What an attempt still says is not heard. */
    fun drop() {
        turn++
        isBusy = false
    }
}
