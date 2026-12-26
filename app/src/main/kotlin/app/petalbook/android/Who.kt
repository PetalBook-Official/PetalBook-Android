package app.petalbook.android

/**
 * Who is in the window, as far as the app can say. [key]: the device that the server knows the sign-in by, which it gives to one
 * person only; it is there with the sign-in itself, without asking anybody. Or [OWN], or [NOBODY]. [user]: who that is, once the
 * server has said it. [isAlone]: and nobody else can have left anything here. [turn]: another one with each sign-in and sign-out.
 */
data class Who(val key: String, val user: String? = null, val isAlone: Boolean = false, val turn: Int = 0) {
    companion object {
        /** Whoever has the page's own session. */
        const val OWN = "?own"
        /** Nobody is signed in: a page that is open to all. */
        const val NOBODY = "?nobody"
    }
}

/** The downloads, and whose each is. Only those are shown that are surely of the person who is there; the others wait until that is known. */
class OwnedDownloads(all: List<Download> = emptyList()) {
    /** Of whomever. */
    var all = all
        set(value) {
            field = value
            shown = value.filter(::isShown)
        }
    /** Null: it cannot be said, or the sign-in is up. */
    var who: Who? = null
        private set
    var shown = emptyList<Download>()
        private set

    private fun isShown(one: Download): Boolean {
        val who = who ?: return false
        return when {
            one.user != null && one.user == who.user -> true
            who.key == Who.OWN -> !hasDevice(one)
            else -> one.of == who.key
        }
    }
    private fun hasDevice(one: Download) = one.of != null && one.of != Who.OWN && one.of != Who.NOBODY

    fun isThere(new: Who?) {
        who = new
        all = if (new?.user == null) all else all.map {
            if (it.user == null && (it.of == new.key || new.isAlone && !hasDevice(it))) it.copy(of = new.key, user = new.user) else it
        }
    }

    /** Somebody else is there for sure: takes away what is not theirs, and says what that was. */
    fun dropOthers() = all.filterNot(::isShown).also { gone -> all = all - gone.toSet() }
}
