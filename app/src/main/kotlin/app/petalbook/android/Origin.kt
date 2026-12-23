package app.petalbook.android

/** The one address whose pages the web view shows: the server's, under which the interface in the package is opened. */
class Origin(val text: String) {
    enum class Place { INSIDE, OUTSIDE, NOWHERE }

    private val own = requireNotNull(parts(text)) { "not an origin" }
    val host: String get() = own.host

    init {
        require(own.scheme == "https" && own.port == 443 && text == "https://${own.host}") { "not a plain https origin" }
    }

    /** Ours stays in the app; http, https and mailto go to the system; anything else goes nowhere. */
    fun place(url: String): Place {
        if (url.length > MOST || url.any { it <= ' ' || it == '\u007f' }) return Place.NOWHERE
        if (url.startsWith("mailto:", ignoreCase = true)) return Place.OUTSIDE
        val other = parts(url) ?: return Place.NOWHERE
        return if (other == own) Place.INSIDE else Place.OUTSIDE
    }

    private data class Parts(val scheme: String, val host: String, val port: Int)

    companion object {
        const val MOST = 4096

        // A name or password in an address makes it look like another site's, and a browser reads "\" as "/".
        private val form = Regex("""^(https?)://([^/\\?#@:\[\]]+|\[[0-9a-fA-F:.]+])(?::(\d{1,5}))?(?:[/\\?#].*)?$""", RegexOption.IGNORE_CASE)

        private fun parts(url: String): Parts? {
            val (scheme, host, port) = form.matchEntire(url)?.destructured ?: return null
            val s = scheme.lowercase()
            return Parts(s, host.lowercase(), if (port.isEmpty()) (if (s == "https") 443 else 80) else port.toInt())
        }
    }
}
