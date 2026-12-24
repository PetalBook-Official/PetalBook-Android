package app.petalbook.android

import java.security.MessageDigest

/**
 * How far a sign-out has come. It is kept on the disk, so that one is brought to its end that the app was ended in the middle of.
 * Only the person's own sign-out counts: a sign-in that ended on the server leaves everything on the device where it is.
 * Whether it was done says the session that the web view holds, or else the server; never the time that has passed.
 */
class SigningOut(private val kept: Kept) {
    enum class Step {
        NONE,
        /** The page has asked the server to end the session: all its own questions are answered by then. */
        ASKED,
        /** The session has ended, and what the device has of the person is being cleared away. */
        CLEARING,
        /** It is cleared away, but the web view writes that to the disk only seconds later: an app started anew clears once more. */
        WRITING,
    }

    enum class Todo { NOTHING, CLEAR, ASK_SERVER }

    /**
     * [of]: which session, without being one. [deletes]: by deleting the account. [count]: of the sign-outs so far, to know
     * what was saved before one.
     */
    data class State(val step: Step = Step.NONE, val of: String? = null, val deletes: Boolean = false, val count: Int = 0)

    /** What is set is on the disk when the setter returns. */
    interface Kept { var state: State }

    private var asksAt: Long? = null
    private var hasAsked = false

    val step get() = kept.state.step
    val count get() = kept.state.count

    /** The page sends the request now. [session]: what the web view holds of the sign-in. Called on a thread of the web view. */
    @Synchronized fun asked(session: String?, now: Long, deletes: Boolean = false) {
        if (step == Step.CLEARING) return
        kept.state = kept.state.copy(step = Step.ASKED, of = markOf(session), deletes = deletes)
        asksAt = now + if (deletes) LONGEST_DELETION else LONGEST
        hasAsked = false
    }

    /** What the web view holds [now], and what follows from it. */
    @Synchronized fun sees(session: String?, now: Long): Todo {
        if (step != Step.ASKED) return Todo.NOTHING
        // Gone, or somebody has signed in since.
        if (session == null || isAnother(session)) return clear()
        // The answer was lost, or the app was ended before it came.
        if (now < (asksAt ?: (now + SOON).also { asksAt = it })) return Todo.NOTHING
        asksAt = now + AGAIN
        hasAsked = true
        return Todo.ASK_SERVER
    }

    /**
     * The server's word on the session that the web view still has. [isOver], and if so whether it says [why]: it does not for
     * one that the person signed out of. Deleting the account ends its sessions as if from another device. True: clear.
     */
    @Synchronized fun heard(isOver: Boolean, why: Boolean): Boolean {
        if (step != Step.ASKED || !hasAsked) return false
        val out = isOver && (!why || kept.state.deletes)
        if (out) clear() else kept.state = kept.state.copy(step = Step.NONE, of = null)
        return out
    }

    private fun clear(): Todo {
        kept.state = kept.state.run { copy(step = Step.CLEARING, count = count + 1) }
        return Todo.CLEAR
    }

    /** Whether [session] is not the one that was signed out of. */
    fun isAnother(session: String) = markOf(session) != kept.state.of

    /** The page has cleared its store. */
    @Synchronized fun cleared() {
        if (step == Step.CLEARING) kept.state = kept.state.copy(step = Step.WRITING, of = null)
    }

    /** That is on the disk by now. */
    @Synchronized fun written() {
        if (step == Step.WRITING) kept.state = kept.state.copy(step = Step.NONE)
    }

    /** Whether a new document has to clear the page's store before anything else. */
    val clearsPage get() = step == Step.CLEARING || step == Step.WRITING

    companion object {
        /** The web gives up after 15 s. Before that the server may not have heard of it yet. */
        const val LONGEST = 20_000L
        /** It gives up on a deletion after 60 s. */
        const val LONGEST_DELETION = 65_000L
        const val SOON = 2_000L
        const val AGAIN = 5_000L

        private fun markOf(session: String?) = session?.let { text ->
            MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
        }
    }
}
