package app.petalbook.android

/** What a file input of the page asks for, and what may be given to it. */
object Picking {
    /**
     * The types to offer for the input's `accept`. An ending among them offers everything: other apps name the type of a
     * file as they like, and one that is greyed out cannot be chosen. The page checks what it is given.
     */
    fun types(accept: List<String>): List<String> {
        val wanted = accept.flatMap { it.split(',') }.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        val types = wanted.filter { Regex("""[a-z]+/([a-z0-9.+-]+|\*)""").matches(it) }
        return if (types.isEmpty() || types.size < wanted.size) listOf("*/*") else types.distinct()
    }

    /** Whether a new photo is an answer to it. */
    fun takesPhoto(types: List<String>) = "image/*" in types || "image/jpeg" in types

    /**
     * Whether an address that another app gave back may be read for the page. The app reads it with its own rights: an address
     * of its own store would hand the page, and so the server, what is in there. [authority] as it stands, with a user before "@".
     */
    fun isAllowed(scheme: String?, authority: String?, own: String): Boolean {
        val host = authority?.substringAfterLast('@')?.lowercase() ?: return false
        return scheme == "content" && host.isNotEmpty() && host != own.lowercase() && !host.startsWith("${own.lowercase()}.")
    }

    /**
     * Whether the web view can read it as it is. It takes the size that is named beforehand, and reads in parts: a stream
     * without a size, or with a wrong one, would arrive cut off or not at all. [named]: null where the app names none.
     */
    fun isWhole(named: Long?, real: Long) = named != null && named > 0 && named == real
}
