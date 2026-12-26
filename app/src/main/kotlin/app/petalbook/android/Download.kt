package app.petalbook.android

/** One file that is being saved to the phone's Downloads, or was. */
data class Download(
    val id: Int,
    val name: String,
    /** Where it comes from. Null: the page made it, and it cannot be fetched again. */
    val url: String? = null,
    /** The system's address of the saved file. */
    val file: String? = null,
    val type: String = "application/octet-stream",
    /** -1: not known. */
    val size: Long = -1,
    val got: Long = 0,
    val state: State = State.RUNNING,
    val why: Why? = null,
    val isSeen: Boolean = false,
    /** Who saved it: [Who.key], and [Who.user] once that is known. Null: from before the app noted it, or it could not say. */
    val of: String? = null,
    val user: String? = null,
) {
    enum class State { RUNNING, DONE, FAILED }
    enum class Why { NETWORK, SPACE, SIGNED_OUT, GONE, REFUSED, STOPPED }

    fun toMap() = mapOf("id" to id, "name" to name, "url" to url, "file" to file, "type" to type, "size" to size, "state" to state.name, "why" to why?.name, "seen" to isSeen, "of" to of, "user" to user)

    companion object {
        fun of(map: Map<String, Any?>): Download? {
            return Download(
                id = map["id"] as? Int ?: return null,
                name = map["name"] as? String ?: return null,
                url = map["url"] as? String,
                file = map["file"] as? String,
                type = map["type"] as? String ?: return null,
                size = (map["size"] as? Number)?.toLong() ?: -1,
                state = State.entries.firstOrNull { it.name == map["state"] } ?: return null,
                why = Why.entries.firstOrNull { it.name == map["why"] },
                isSeen = map["seen"] == true,
                of = map["of"] as? String,
                user = map["user"] as? String,
            )
        }
    }
}

/** What the page's icon shows of the list: Core's docs/design/apps.md §7.7. Never a name, a number or a path. */
data class DownloadsState(val state: String, val progress: Double?) {
    fun toMap() = mapOf("state" to state, "progress" to progress)

    companion object {
        fun of(list: List<Download>): DownloadsState {
            val running = list.filter { it.state == Download.State.RUNNING }
            val news = list.filter { !it.isSeen }
            return when {
                running.isNotEmpty() -> DownloadsState("active", progress(running))
                news.any { it.state == Download.State.FAILED } -> DownloadsState("attention", null)
                news.isNotEmpty() -> DownloadsState("done", 1.0)
                list.isNotEmpty() -> DownloadsState("idle", null)
                else -> DownloadsState("none", null)
            }
        }

        /** In whole hundredths, so that not every piece that comes is a change. */
        private fun progress(running: List<Download>): Double? {
            val all = running.sumOf { it.size }
            if (running.any { it.size < 0 } || all == 0L) return null
            return (running.sumOf { it.got } * 100 / all).coerceIn(0, 100) / 100.0
        }
    }
}

/** What an answer of the server means for a file that was asked for. */
object Answer {
    /** Null: it is the file. A redirect is not followed: the session would go along. */
    fun why(status: Int, type: String?, disposition: String?): Download.Why? = when {
        status == 401 -> Download.Why.SIGNED_OUT
        status == 404 || status == 410 -> Download.Why.GONE
        status != 200 -> Download.Why.REFUSED
        // The server sends a file as one. A page or data in its place is something else.
        disposition == null && type?.substringBefore(';')?.trim()?.lowercase() in setOf("text/html", "application/json") -> Download.Why.REFUSED
        else -> null
    }

    /** The type to save [name] as. The system adds an ending of its own to a name whose ending does not fit the type. */
    fun type(name: String, said: String?, ofEnding: (String) -> String?): String {
        val ending = name.substringAfterLast('.', "").lowercase()
        val plain = said?.substringBefore(';')?.trim()?.lowercase()?.takeIf { Regex("[a-z0-9.+-]+/[a-z0-9.+-]+").matches(it) }
        return if (ending.isNotEmpty()) ofEnding(ending) ?: UNKNOWN else plain ?: UNKNOWN
    }

    const val UNKNOWN = "application/octet-stream"
}
