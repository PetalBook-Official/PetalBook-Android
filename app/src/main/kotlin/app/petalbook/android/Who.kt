package app.petalbook.android

/**
 * Who is in the window, as far as the app can say. [key]: the device that the server knows the sign-in by, which it gives to one
 * person only; it is there with the sign-in itself, without asking anybody. Or [OWN], or [NOBODY]. [user]: who that is, once the
 * server has said it. [isAlone]: and nobody else can have left anything here. [turn]: another one with each sign-in and sign-out. [isRefused]: the
 * server did not take their credential when it was asked last; it is kept, and may be good again. [session]: the mark of the page's
 * session, only where it is asked for what was shared ([AppSignIn.person]).
 */
data class Who(val key: String, val user: String? = null, val isAlone: Boolean = false, val turn: Int = 0, val isRefused: Boolean = false, val session: String? = null) {
    /** Somebody is signed in, and the server takes them. */
    val isPerson get() = key != NOBODY && key != LOCAL && key != UNKNOWN && !isRefused
    /** Somebody is, whether or not the server takes them, and whether or not it can be said who. */
    val isSomebody get() = key != NOBODY && key != LOCAL

    fun has(one: Download) = one.of == key || one.user != null && one.user == user || key == OWN && one.of == null

    companion object {
        /** Whoever has the page's own session. */
        const val OWN = "?own"
        /** Nobody is signed in: a page that is open to all. */
        const val NOBODY = "?nobody"
        /** The pages of this device, which are of no account: what was saved there is not of whoever signs in, and stays when they sign out. */
        const val LOCAL = "?local"
        /** Somebody, and there is nothing to know them by. */
        const val UNKNOWN = "?unknown"
        /** Whoever has this session of the page's own: the next one may be another person's. */
        fun ownOf(mark: String?) = "$OWN:$mark"
        /** Whoever has this session, which the app made for them, while their credential cannot be read. */
        fun ofSession(mark: String?) = "?session:$mark"
    }
}

/** The downloads, and whose each is. Only those are shown that are surely of the person who is there; the others wait until that is known. */
class OwnedDownloads(all: List<Download> = emptyList()) {
    /** Of whomever. */
    var all = all
        set(value) {
            field = value
            tell()
        }
    /** Null: it cannot be said. */
    var who: Who? = null
        private set
    private var isHidden = false
    var shown = emptyList<Download>()
        private set

    private fun tell() { shown = if (isHidden) emptyList() else all.filter { who?.has(it) == true } }

    /** [isHidden]: the sign-in is up, whoever the app still takes to be there. */
    fun isThere(new: Who?, isHidden: Boolean = false) {
        who = new
        this.isHidden = isHidden
        // What a guest saved is nobody's, and is not given to whoever signs in next.
        all = if (new?.user == null) all else all.map {
            if (it.user == null && (it.of == new.key || new.isAlone && (it.of == null || it.of == Who.OWN))) it.copy(of = new.key, user = new.user) else it
        }
    }

    /** The new download of whoever is there, before the others. */
    fun add(one: Download): Download {
        val new = one.copy(of = who?.key, user = who?.user)
        val (mine, hidden) = all.partition { who?.has(it) == true }
        fun few(list: List<Download>, most: Int): List<Download> {
            val ended = list.filter { it.state != Download.State.RUNNING }.take(most)
            return list.filter { it.state == Download.State.RUNNING || it in ended }
        }
        all = listOf(new) + few(mine, MOST - 1) + few(hidden, MOST)
        return new
    }

    /** Whether the one with this [id] may still be fetched: with the session of somebody else it would be asked for in their name. */
    fun mayStart(id: Int) = all.any { it.id == id && it.of == who?.key }

    /** [now] is somebody else than before, for sure: takes away what is not theirs, whatever is shown just now, and says what that was. */
    fun dropOthers(now: Who) = all.filterNot { now.has(it) || it.of == Who.LOCAL }.also { gone -> all = all - gone.toSet() }

    /** Somebody has signed out: takes away all but what is of the pages of this device, and says what that was. */
    fun clear() = all.filter { it.of != Who.LOCAL }.also { gone -> all = all - gone.toSet() }

    companion object {
        /** So many that have ended, of the person who is there; and as many of all others. */
        const val MOST = 50
    }
}
