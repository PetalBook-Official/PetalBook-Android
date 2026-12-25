package app.petalbook.android

/**
 * How long the mark stands over the page at the start of the app: Core's docs/design/apps.md §7.10. It leaves once its motion
 * has ended and the page has something to show, and after [LONGEST] in any case. [moves]: false where the system's
 * animations are off.
 */
class Start(private val moves: Boolean, after: (Long, () -> Unit) -> () -> Unit, private val leaves: () -> Unit) {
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

    /** True: the motion is to begin now. */
    fun begins(): Boolean {
        if (step != Step.WAITS) return false
        step = Step.MOVES
        return true
    }

    /** The system's own screen has only now gone, and nobody can have seen what moved under it. True: the motion is to begin now, also once more. */
    fun isUncovered(): Boolean {
        if (!moves || step >= Step.LEAVES) return false
        step = Step.MOVES
        return true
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
        step = Step.GONE
    }

    private fun leave() {
        if (step >= Step.LEAVES) return
        forget()
        step = Step.LEAVES
        leaves()
    }

    companion object {
        const val LONGEST = 10_000L
    }
}
