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

    /** What goes of what the page has stored: `account.signOut`, Core's docs/design/apps.md §7.2. */
    enum class Takes {
        /** `keep: true`: texts stay for the next sign-in here, and so all of its localStorage does. The server's answers go all the same ([Sweeping]). */
        NOTHING,
        /** `keep: false`: no text is there that no server has, or the person gave it up. */
        ALL,
        /** The page does not say: what it holds back of its texts stays. */
        ALL_BUT_TEXTS,
    }

    enum class Todo { NOTHING, CLEAR, ASK_SERVER }

    /**
     * [of]: which session, without being one. [deletes]: by deleting the account. [count]: of the sign-outs so far, to know
     * what was saved before one. [wanted]: one that was asked for and not begun, and what it takes. [discards]: the person has given up
     * what of the spaces on this device is on no server.
     */
    data class State(
        val step: Step = Step.NONE, val of: String? = null, val deletes: Boolean = false, val count: Int = 0, val takes: Takes = Takes.ALL_BUT_TEXTS,
        val wanted: Takes? = null, val discards: Boolean = false,
    )

    /** What is set is on the disk when the setter returns. */
    interface Kept { var state: State }

    private var asksAt: Long? = null
    private var hasAsked = false

    val step get() = kept.state.step
    val count get() = kept.state.count

    /** The page sends the request now. [session]: what the web view holds of the sign-in. Called on a thread of the web view. */
    @Synchronized fun asked(session: String?, now: Long, deletes: Boolean = false) {
        if (step == Step.CLEARING) return
        kept.state = kept.state.copy(step = Step.ASKED, of = markOf(session), deletes = deletes, takes = Takes.ALL_BUT_TEXTS)
        asksAt = now + if (deletes) LONGEST_DELETION else LONGEST
        hasAsked = false
    }

    /** The app itself is to sign out, once the spaces on this device are gone. That may take seconds, and may be [isRefused]. */
    @Synchronized fun wants(takes: Takes, discards: Boolean) { kept.state = kept.state.copy(wanted = takes, discards = discards) }

    /** All is as it was. */
    @Synchronized fun isRefused() { kept.state = kept.state.copy(wanted = null, discards = false) }

    /** The app was ended before it knew. What is on no server was given up, so nothing holds the person any more. */
    @Synchronized fun goesOn(session: String?) {
        if (!discards) return
        kept.state = kept.state.run { State(Step.CLEARING, markOf(session), count = count + 1, takes = wanted ?: return, discards = discards) }
    }

    /** The app was ended before it knew, and nothing was given up: it has to be asked for once more, and may be refused. What it takes. */
    val unanswered get() = kept.state.run { wanted.takeIf { !discards } }

    val discards get() = kept.state.discards

    /** The app itself signs out, now. [session]: what the web view holds. */
    @Synchronized fun begins(session: String?, takes: Takes) {
        kept.state = State(Step.CLEARING, markOf(session), count = count + 1, takes = takes)
    }

    /** It could not. */
    @Synchronized fun givesUp() { kept.state = State(count = count) }

    /** The app itself has put [new] in the place of [old], for the same person. */
    @Synchronized fun renewed(old: String?, new: String) {
        if (step == Step.ASKED && markOf(old) == kept.state.of) kept.state = kept.state.copy(of = markOf(new))
    }

    /** Somebody has signed in since: what they type is not among what was given up. */
    @Synchronized fun isFollowed() {
        if (step == Step.WRITING && takes == Takes.ALL) kept.state = kept.state.copy(takes = Takes.ALL_BUT_TEXTS)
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
        if (step == Step.CLEARING) kept.state = kept.state.copy(step = Step.WRITING, of = null, discards = false)
    }

    /** That is on the disk by now. */
    @Synchronized fun written() {
        if (step == Step.WRITING) kept.state = kept.state.copy(step = Step.NONE)
    }

    /** Whether a new document has to clear the page's store before anything else. */
    val clearsPage get() = takes != Takes.NOTHING && (step == Step.CLEARING || step == Step.WRITING)
    val takes get() = kept.state.takes

    companion object {
        /** The web gives up after 15 s. Before that the server may not have heard of it yet. */
        const val LONGEST = 20_000L
        /** It gives up on a deletion after 60 s. */
        const val LONGEST_DELETION = 65_000L
        const val SOON = 2_000L
        const val AGAIN = 5_000L

        fun markOf(session: String?) = session?.let { text ->
            MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
        }
    }
}
