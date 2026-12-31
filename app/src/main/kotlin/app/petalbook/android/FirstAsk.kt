package app.petalbook.android

/**
 * The one question about notices that the app puts by itself: after the first sign-in on this device, over the page of somebody signed
 * in and over nothing else (Core's docs/design/apps.md §7.2, "Push"). [isDue]: the system's question was never put or answered, and
 * notices could come. [isClear]: nothing lies over the page. [after]: says how to call it off.
 */
class FirstAsk(private val isDue: () -> Boolean, private val isClear: () -> Boolean, private val after: (Long, () -> Unit) -> () -> Unit, private val ask: () -> Unit) {
    private var isSignedIn = false
    private var forget: (() -> Unit)? = null

    /** The page says what only that of somebody signed in says. */
    fun signedIn() {
        isSignedIn = true
        changed()
    }

    /** Another document, or nobody is signed in any more. */
    fun left() {
        isSignedIn = false
        changed()
    }

    /** Something has come over the page, or gone. */
    fun changed() {
        forget?.invoke()
        forget = null
        if (!mayAsk()) return
        // A dialog of the page's own may be about to open.
        forget = after(SETTLES) {
            forget = null
            if (mayAsk()) ask()
        }
    }

    private fun mayAsk() = isSignedIn && isDue() && isClear()

    companion object {
        const val SETTLES = 1_000L
    }
}
