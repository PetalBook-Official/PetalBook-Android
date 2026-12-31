package app.petalbook.android

/** An entry of the bar, from Core's `web/src/lib/navEntries.json`: the web and the apps have one list. */
data class NavEntry(val id: String, val icon: String, private val label: Map<String, String>) {
    /** [language]: `words_language`. An interface from before Traditional Chinese has the Simplified name for it. */
    fun title(language: String) = label[language] ?: (if (language == "zh-TW") label["zh-CN"] else null) ?: label["en-US"] ?: id

    companion object {
        /** Those that cannot be read are left out; with none there is no bar here, and the web draws its own. */
        fun read(list: List<Any?>): List<NavEntry> = list.filterIsInstance<Map<*, *>>().mapNotNull { entry ->
            val id = entry["id"] as? String ?: return@mapNotNull null
            val icon = (entry["icon"] as? Map<*, *>)?.get("android") as? String ?: return@mapNotNull null
            val order = entry["order"] as? Int ?: return@mapNotNull null
            val label = (entry["label"] as? Map<*, *>).orEmpty().entries.mapNotNull { (k, v) -> if (k is String && v is String) k to v else null }.toMap()
            order to NavEntry(id, icon, label)
        }.sortedBy { it.first }.map { it.second }
    }
}
