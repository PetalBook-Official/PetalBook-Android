package app.petalbook.android

/**
 * How long the mark stands over the page at the start of the app: Core's docs/design/apps.md §7.10. It leaves once its motion
 * has ended and the page has something to show, and after [LONGEST] in any case. [moves]: false where the system's
 * animations are off. [sets]: the motion is to begin now.
 */
class Start(
    private val moves: Boolean,
    private val after: (Long, () -> Unit) -> () -> Unit,
    private val sets: () -> Unit,
    private val leaves: () -> Unit,
) {
    enum class Step {
        /** The system's own screen is still there. */
        WAITS,
        MOVES, RESTS, LEAVES, GONE,
    }

    var step = if (moves) Step.WAITS else Step.RESTS
        private set
    val isUp get() = step != Step.GONE
    private var hasPage = false
    private val forget = after(LONGEST, ::leave)
    /** Whatever else is waited for: a picture that never comes must not hold the motion, and with it the page. */
    private val forgetWait = if (moves) after(LONGEST_WAIT, ::begin) else ({})

    /**
     * The window's first picture is on its way to the screen. The system's own screen, if there is one, goes within [NO_SCREEN]
     * after it, or [isCovered] says that it is still being taken away.
     */
    fun pictureIsThere(isCovered: () -> Boolean) {
        if (step == Step.WAITS) after(NO_SCREEN) { if (!isCovered()) begin() }
    }

    private fun begin() {
        if (step != Step.WAITS) return
        forgetWait()
        step = Step.MOVES
        sets()
    }

    /** The system's own screen has only now gone, and nobody can have seen what moved under it: the motion begins, also once more. */
    fun isUncovered() {
        if (!moves || step >= Step.LEAVES) return
        forgetWait()
        step = Step.MOVES
        sets()
    }

    /** The motion has ended. */
    fun rests() {
        if (step != Step.MOVES) return
        step = Step.RESTS
        if (hasPage) leave()
    }

    /** A new document, also after the process of the one before has ended: what that one had to show is no more. The time goes on. */
    fun pageBegins() {
        hasPage = false
    }

    /** The page has something to show, or there will be none and the app says itself what is wrong. */
    fun pageIsThere() {
        hasPage = true
        if (step == Step.RESTS) leave()
    }

    fun gone() {
        forget()
        forgetWait()
        step = Step.GONE
    }

    private fun leave() {
        if (step >= Step.LEAVES) return
        forget()
        forgetWait()
        step = Step.LEAVES
        leaves()
    }

    companion object {
        const val LONGEST = 10_000L
        const val LONGEST_WAIT = 1_500L
        const val NO_SCREEN = 300L
    }
}
