package app.petalbook.android

/**
 * How far a sign-out has come. It is kept on the disk, so that one is brought to its end that the app was ended in the middle of.
 * Only the person's own sign-out counts: a sign-in that ended on the server leaves everything on the device where it is.
 */
class SigningOut(private val kept: Kept) {
    enum class Step {
        NONE,
        /** The page has asked the server to end the session: all its own questions are answered by then. */
        ASKED,
        /** The server has done it, and what the device has of the person is being cleared away. */
        CLEARING,
        /** It is cleared away, but the web view writes that to the disk only seconds later: an app started anew clears once more. */
        WRITING,
    }

    /** What is written is on the disk when the setter returns. */
    interface Kept { var step: Step }

    private var since: Long? = null
    private var session: String? = null

    val step get() = kept.step

    /** The page sends the request now. [session]: what the web view holds of the sign-in. Called on a thread of the web view. */
    @Synchronized fun asked(session: String?, now: Long) {
        if (kept.step == Step.CLEARING) return
        this.session = session
        since = now
        kept.step = Step.ASKED
    }

    /** What the web view holds [now]. True: the server has ended the session, so clear. */
    @Synchronized fun sees(session: String?, now: Long): Boolean {
        if (kept.step != Step.ASKED) return false
        val since = since
        if (session == null || since != null && session != this.session) {
            kept.step = Step.CLEARING
            return true
        }
        // The web gives up after 15 s, and says so. The person is still signed in.
        if (since != null && now - since > LONGEST) kept.step = Step.NONE
        return false
    }

    /** Asked by an app that was ended since. Whether the server did it only the server knows. */
    @get:Synchronized val isInDoubt get() = kept.step == Step.ASKED && since == null

    /** The server's word on that. [out]: signed out by the person. True: clear. */
    @Synchronized fun heard(out: Boolean): Boolean {
        if (!isInDoubt) return false
        kept.step = if (out) Step.CLEARING else Step.NONE
        return out
    }

    /** The page has cleared its store. */
    @Synchronized fun cleared() {
        if (kept.step == Step.CLEARING) kept.step = Step.WRITING
    }

    /** That is on the disk by now. */
    @Synchronized fun written() {
        if (kept.step == Step.WRITING) kept.step = Step.NONE
    }

    /** What `signout.js` has to do in a new document. */
    val script: String? get() = when {
        step == Step.CLEARING || step == Step.WRITING -> "clear"
        isInDoubt -> "ask"
        else -> null
    }

    companion object {
        const val LONGEST = 20_000L
    }
}
