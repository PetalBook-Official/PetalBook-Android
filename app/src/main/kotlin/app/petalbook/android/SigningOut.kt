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
        /** `keep: true`: texts stay for the next sign-in here, and so all of its localStorage does, but for the word of who is signed in. The server's answers go all the same ([Sweeping]). */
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
     * what of the spaces on this device is on no server, as they were shown it. [sweeps]: the server's answers that the page keeps are not known to be gone.
     * [forgets]: whose shared content goes with it; only where nothing is kept or the account was deleted. [since]: when they asked for it, by the clock on the
     * wall: what is shared later was not given up. Null: all of it goes, as with an account.
     */
    data class State(
        val step: Step = Step.NONE, val of: String? = null, val deletes: Boolean = false, val count: Int = 0, val takes: Takes = Takes.ALL_BUT_TEXTS,
        val wanted: Takes? = null, val discards: Boolean = false, val sweeps: Boolean = false, val forgets: Who? = null, val since: Long? = null,
    )

    /** What is set is on the disk when the setter returns. */
    interface Kept { var state: State }

    private var asksAt: Long? = null
    private var hasAsked = false

    val step get() = kept.state.step
    val count get() = kept.state.count

    /** The page sends the request now. [session]: what the web view holds of the sign-in. [who]: whose it is. Called on a thread of the web view. */
    @Synchronized fun asked(session: String?, now: Long, deletes: Boolean = false, who: Who? = null) {
        if (step == Step.CLEARING) return
        kept.state = kept.state.copy(step = Step.ASKED, of = markOf(session), deletes = deletes, takes = Takes.ALL_BUT_TEXTS, forgets = who.takeIf { deletes }, since = null)
        asksAt = now + if (deletes) LONGEST_DELETION else LONGEST
        hasAsked = false
    }

    /** The app itself is to sign out, once the spaces on this device are gone. That may take seconds, and may be [isRefused]. [at]: now, or as it was asked for first. */
    @Synchronized fun wants(takes: Takes, discards: Boolean, who: Who? = null, at: Long? = null) {
        kept.state = kept.state.run { copy(wanted = takes, discards = discards, forgets = who.takeIf { takes == Takes.ALL }, since = asked(at)) }
    }
    private fun asked(at: Long?) = kept.state.run { if (wanted != null) since else at }

    /** All is as it was. */
    @Synchronized fun isRefused() { kept.state = kept.state.copy(wanted = null, discards = false, forgets = null, since = null) }

    /** The app was ended before it knew: it has to be asked for once more, and may be refused, also where something was given up. What it takes. */
    val unanswered get() = kept.state.wanted

    /** Whose shared content is still to be deleted for a sign-out that has begun: also for one that the app was ended in. */
    val forgets get() = kept.state.run { forgets.takeIf { step != Step.ASKED && wanted == null } }
    /** Of theirs only what was there by then. Null: all. */
    val forgetsUntil get() = kept.state.since
    @Synchronized fun forgotten() { if (forgets != null) kept.state = kept.state.copy(forgets = null, since = null) }

    val discards get() = kept.state.discards

    /** The app itself signs out, now. [session]: what the web view holds. */
    @Synchronized fun begins(session: String?, takes: Takes, who: Who? = null, at: Long? = null) {
        kept.state = State(Step.CLEARING, markOf(session), count = count + 1, takes = takes, sweeps = true, forgets = who.takeIf { takes == Takes.ALL }, since = asked(at))
    }

    /** It could not. */
    @Synchronized fun givesUp() { kept.state = State(count = count) }

    /** The app itself has put [new] in the place of [old], for the same person. */
    @Synchronized fun renewed(old: String?, new: String) {
        if (step == Step.ASKED && markOf(old) == kept.state.of) kept.state = kept.state.copy(of = markOf(new))
    }

    /** Somebody has signed in since: what they type is not among what was given up. */
    @Synchronized fun isFollowed() {
        // Until it is cleared there may still be the session of the one who has signed out: [isAnothers] is for that.
        if (step != Step.CLEARING && isOpen) isAnothers()
    }

    /** What the page keeps of the server's answers, and its word of who is signed in, are somebody else's by now: they stay. */
    @Synchronized fun isAnothers() {
        kept.state = kept.state.run {
            if (takes == Takes.NOTHING) copy(step = Step.NONE, of = null, discards = false, sweeps = false)
            else copy(takes = if (step == Step.WRITING) Takes.ALL_BUT_TEXTS else takes, sweeps = false)
        }
    }

    /** The server's answers are gone. */
    @Synchronized fun swept() { if (sweeps) kept.state = kept.state.copy(sweeps = false) }
    val sweeps get() = kept.state.sweeps

    /** Nobody is signed out of any more, but a start of the app has something left to do for it, unless somebody has signed in since. */
    val isOpen get() = step == Step.WRITING || sweeps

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
        if (out) clear() else kept.state = kept.state.copy(step = Step.NONE, of = null, forgets = null)
        return out
    }

    private fun clear(): Todo {
        // One that was only asked for ends with it: it is not for whoever signs in next. What it was to forget stays, but for a deleted account's.
        kept.state = kept.state.run { copy(step = Step.CLEARING, count = count + 1, sweeps = true, wanted = null, discards = false, forgets = forgets.takeIf { deletes }, since = null) }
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
    val clearsPage get() = step == Step.CLEARING || step == Step.WRITING
    val takes get() = kept.state.takes

    /** Whose word of who is signed in stays all the same: [there], who is there by what the app knows. Before it is cleared that may still be the one who has signed out. */
    fun stays(there: String?) = there.takeIf { step == Step.WRITING }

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
