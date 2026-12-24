package app.petalbook.android

/**
 * Ways to sign in that lead over another site: a provider, an organization's single sign-on, linking an account, a ticket for an
 * organization's own host. The app has no way back from there yet, so the page is not let go, and the person is told.
 */
class Elsewhere {
    @Volatile private var asked: Long? = null

    /** The page sends this to the server. Some ways are asked for so, and the answer says where to go. */
    fun sends(method: String, path: String, now: Long) {
        if (method == "POST" && isWay(path)) asked = now
    }

    /** The page is somewhere else by now: what it goes to next is something else. */
    fun visited() { asked = null }

    /** The page wants to go to [path] of the server's, or, null, to another site. True: that is such a way. */
    fun isNext(path: String?, now: Long): Boolean {
        if (path != null) return isWay(path)
        val since = asked ?: return false
        asked = null
        return now - since in 0..LONGEST
    }

    companion object {
        /** As long as the web waits for the answer. */
        const val LONGEST = 65_000L

        /** [path] is decoded. */
        fun isWay(path: String): Boolean {
            val parts = path.split('/').filter { it.isNotEmpty() }
            return when {
                parts.size < 3 || parts[0] != "api" -> false
                parts.last() == "start" -> parts[1] == "auth" || parts[1] == "account" && parts[2] == "links"
                else -> parts == listOf("api", "session", "handoff")
            }
        }
    }
}
