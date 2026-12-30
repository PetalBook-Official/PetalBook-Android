package app.petalbook.android

/** A group of the account's notices, with a channel and a sentence of its own: Core's docs/api.md, "What is pushed". */
enum class PushGroup {
    SHARES, REMINDERS, ACCOUNT, ANNOUNCEMENTS, RESULTS;

    val id get() = name.lowercase()

    companion object {
        /** One that this version does not know says no more than that there is something. */
        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: RESULTS
    }
}

/** What the server had Google bring: Core's docs/api.md, "The messages". */
sealed interface Pushed {
    /** [id]: null for one that stands for several, and for a test. [sentence]: null where the message has none. [replaces], [belongs]: the same value, the same notice, and the same stack. */
    class Notice(val id: String?, val group: PushGroup, val sentence: String?, private val sealed: String?, val replaces: String, val belongs: String) : Pushed {
        /** Who and what. Null: only the sentence is for showing, whatever the reason is. */
        fun details(keys: PushKeys?): Details? {
            val plain = keys?.open(PushKeys.bytes(sealed ?: return null) ?: return null) ?: return null
            val all = Json.map(plain.decodeToString()) ?: return null
            // Else the details of one notice could be put on another.
            if (id == null || all["n"] != id) return null
            fun words(name: String) = (all[name] as? String).orEmpty().let { it.takeIf { it.codePointCount(0, it.length) <= MOST }.orEmpty() }
            return Details(words("title").ifEmpty { return null }, words("body"))
        }
    }

    data class Details(val title: String, val body: String)

    /** Read on another device. */
    class Read(val ids: Set<String>) : Pushed

    companion object {
        private const val MOST = 200

        /** What an address of the interface may have in it, in one piece. */
        private val ID = Regex("[A-Za-z0-9_:-]{1,200}")
        private val MARK = Regex("[0-9a-f]{16}")

        fun of(data: Map<String, String>): Pushed {
            data["read"]?.let { return Read(it.split(',').filter(ID::matches).toSet()) }
            val group = PushGroup.of(data["g"])
            val id = data["n"]?.takeIf(ID::matches)
            return Notice(
                id, group, data["s"]?.takeIf { it.isNotBlank() && it.codePointCount(0, it.length) <= MOST }, data["e"],
                // One without a mark is a notice of its own, and in the stack of its group.
                replaces = data["c"]?.takeIf(MARK::matches) ?: "n.${id.orEmpty()}", belongs = data["t"]?.takeIf(MARK::matches) ?: group.id,
            )
        }

        /** Where a tap leads. */
        fun path(id: String?) = if (id == null || !ID.matches(id)) "/notifications" else "/notifications/$id"
    }
}
