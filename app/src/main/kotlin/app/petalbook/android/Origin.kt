package app.petalbook.android

/** The one address whose pages the web view shows: the server's, under which the interface in the package is opened. */
class Origin(val text: String) {
    enum class Place { INSIDE, OUTSIDE, NOWHERE }

    private val own = requireNotNull(parts(text)) { "not an origin" }

    init {
        val port = if (own.port == 443) "" else ":${own.port}"
        require(own.scheme == "https" && own.port in 1..65535 && text == "https://${own.host}$port") { "not a plain https origin" }
    }

    /** Ours stays in the app; http, https and mailto go to the system; anything else goes nowhere. */
    fun place(url: String): Place {
        if (url.length > MOST || url.any { it <= ' ' || it == '\u007f' }) return Place.NOWHERE
        if (url.startsWith("mailto:", ignoreCase = true)) return Place.OUTSIDE
        val other = parts(url) ?: return Place.NOWHERE
        return if (other == own) Place.INSIDE else Place.OUTSIDE
    }

    /** Another port of our host, or it without encryption. A cookie knows no port: ours would be sent there. */
    fun isBeside(url: String): Boolean = parts(url).let { it != null && it.host == own.host && it != own }

    /** Whether a request that says these comes from a page of ours, as far as it says where it is from. */
    fun isOwn(headers: Map<String, String>) = headers.none { (name, value) ->
        name.equals("Origin", ignoreCase = true) && value != text || name.equals("Referer", ignoreCase = true) && place(value) != Place.INSIDE
    }

    /** [url] of ours, written anew under our address so that it cannot lead elsewhere, and without its fragment. Null: it is not ours. */
    fun own(url: String): String? {
        if (place(url) != Place.INSIDE) return null
        val rest = url.substringAfter("//").substringBefore('#').let { it.drop(it.indexOfFirst { c -> c in "/?" }.takeIf { at -> at >= 0 } ?: it.length) }
        return text + if (rest.startsWith("/")) rest else "/$rest"
    }

    private data class Parts(val scheme: String, val host: String, val port: Int)

    companion object {
        const val MOST = 4096

        /** What `shell.info` calls the build. One with an address given to it is never the released one. */
        fun channel(isDebug: Boolean, isOfficial: Boolean) = if (isDebug) "development" else if (isOfficial) "release" else "test"

        // A name or password in an address makes it look like another site's, and a browser reads "\" as "/".
        private val form = Regex("""^(https?)://([^/\\?#@:\[\]]+|\[[0-9a-fA-F:.]+])(?::(\d{1,5}))?(?:[/\\?#].*)?$""", RegexOption.IGNORE_CASE)

        private fun parts(url: String): Parts? {
            val (scheme, host, port) = form.matchEntire(url)?.destructured ?: return null
            val s = scheme.lowercase()
            return Parts(s, host.lowercase(), if (port.isEmpty()) (if (s == "https") 443 else 80) else port.toInt())
        }
    }
}
