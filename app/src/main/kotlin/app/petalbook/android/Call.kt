package app.petalbook.android

/** What the web says of the bar at the bottom: `nav.bar`, Core's docs/design/apps.md §7.6. */
data class NavBar(
    val active: String = "home",
    val visible: Boolean = false,
    val unread: Int = 0,
    val canCreate: Boolean = false,
    /** Whether the page keeps the height of the bar free. Null: an interface that does not say it. */
    val room: Boolean? = null,
    /** A new version of the app is ready, and was not put off. An interface that does not say it has none. */
    val updateReady: Boolean = false,
)

/** A call that was refused or failed, with the contract's word for it. */
class Refusal(val code: String) : Exception(code) {
    companion object {
        fun unsupported() = Refusal("unsupported")
        fun denied() = Refusal("denied")
        fun failed() = Refusal("failed")
        /** Something is only on this device. */
        fun unsent() = Refusal("unsent")
        /** `copies.set`: the device has no room for the copy. */
        fun diskFull() = Refusal("disk_full")
        /** A newer version of the app made what is here, and only that one may touch it. */
        fun newer() = Refusal(Newer.WORD)
        /** The person chose nothing. */
        fun canceled() = Refusal("canceled")
    }
}

/** What the page asks for, checked: nothing of it is used as it came. Core's docs/design/apps.md §7.2. */
sealed interface Call {
    data object Info : Call
    data class OpenOutside(val url: String) : Call
    data class SetTheme(val theme: Theme) : Call
    /** `theme.colors`: both forms of the palette that is chosen in the web. */
    data class SetColors(val palette: Palette) : Call
    /** `language.set`: of the page's words. */
    data class SetLanguage(val tag: String) : Call
    data object Ready : Call
    /** The page has something to show. */
    data object Shown : Call
    data class Bar(val bar: NavBar) : Call
    data class Choose(val entry: String, val choices: List<MenuChoice>) : Call
    data class SetBack(val state: BackState) : Call
    data class Layers(val open: Boolean) : Call
    /** [slide]: null where the page is there at once. */
    data class Page(val page: PageEntry, val slide: Slide? = null) : Call
    /** [number]: of the back that it answers. Null: a web that knows of none. */
    data class BackDone(val number: Int?, val arrived: Boolean) : Call

    data object AskDownloads : Call
    data object ShowDownloads : Call
    /** `share.open`: [text] or [url] or both, or [files] alone, or [pdf] alone: the name of the file to make of the page shown. */
    data class ShareOpen(val title: String?, val text: String?, val url: String?, val files: List<SharedOut>, val pdf: String? = null) : Call
    /** `share.list` */
    data object ShareList : Call
    /** `share.done` */
    data class ShareDone(val id: String) : Call

    /** Of the app's own script: the person pressed a link that saves a file. [name]: the one that the link gives it. */
    data class Fetch(val url: String, val name: String?) : Call

    /** Of the app's own script: a file that the page made itself. It comes in parts. */
    data class FileBegins(val name: String, val type: String, val size: Long) : Call
    class FilePart(val file: Int, val bytes: ByteArray) : Call
    data class FileEnds(val file: Int, val isWhole: Boolean) : Call

    /** Of the app's own script, not of the contract: a new document is there. */
    data object Starts : Call

    /** Of the app's own script: the page got the event `nav.back` of this press, in time. */
    data class WentBack(val press: Int) : Call

    /** Of the app's own script: it came too late, and the page did not get it. */
    data class MissedBack(val press: Int) : Call

    /** Of the app's own script: after a choice in the menu the page has entered a field. */
    data object FieldEntered : Call

    /** Of the app's own script: a sign-out has taken away what the page had stored. */
    data object StorageCleared : Call

    /** Of the app's own script, after a sign-out without an answer: whether the server says that the session [isOver], and [why]. */
    data class SessionSaid(val isOver: Boolean, val why: Boolean) : Call

    /** [again]: the server no longer knows the sign-in that is open. */
    data class SignsIn(val again: Boolean) : Call
    data object Renew : Call
    /** `signin.external` and `account.reauthenticate`. */
    data class GoOutside(val way: AppSignIn.Way) : Call
    data object Finish : Call
    /** [keep]: whether what the page has stored stays. Null: a page that does not say it. [changes]: what of the kept spaces was not sent. */
    data class SignOut(val keep: Boolean?, val changes: Engine.Changes? = null) : Call
    data object ListCopies : Call
    data class SetCopy(val space: String, val keep: Boolean, val sure: Boolean) : Call
    /** `copies.export` */
    data class ExportCopy(val space: String) : Call
    data class Unsent(val count: Int) : Call

    /** `update.store`: the app's own page in its store, or what updates it instead. It has nothing to say of where that is. */
    data object OpenStore : Call

    /** `update.state`, `update.check`, `update.download` and `update.restart`, where the app updates itself. None has anything to say. */
    data object UpdateState : Call
    data object UpdateCheck : Call
    data object UpdateDownload : Call
    data object UpdateRestart : Call

    data object ListPlaces : Call
    /** `places.open`. [path]: of the interface; null is where it was last. */
    data class OpenPlace(val place: Place, val path: String?) : Call

    /** `reminders.set`. [asks]: the person has just set a time, so the system's question may come. */
    data class SetReminders(val items: List<Reminder>, val asks: Boolean, val asOf: String? = null) : Call
    /** `push.state` */
    data object PushState : Call
    /** `push.enable`: the person has pressed a button that says so. */
    data object EnablePush : Call
    /** `notices.keep`. [unread]: the ids of all that is. */
    data class KeepNotices(val unread: Set<String>) : Call

    /** `reminders.settings`. [ofTimes]: Android's page for alarms at the minute, and not the one for notices. */
    data class ReminderSettings(val ofTimes: Boolean) : Call

    /** `engine.request`, which the app's own script hands over in pieces. [size]: of the whole body, in bytes. */
    data class Writes(val method: String, val path: String, val headers: Map<String, String>, val size: Int) : Call
    class WritePart(val bytes: ByteArray) : Call

    /** Of the app's own script: what a request of a sign-in carries, which a web view does not tell the app. */
    data class Body(val text: String) : Call

    companion object {
        /** What the page is told it may call. */
        val names = listOf("account.signIn", "account.renew", "account.reauthenticate", "account.signOut", "account.signOut.keep", "signin.external", "signin.finish", "unsent.changed",
            "shell.info", "link.openExternal", "theme.set", "theme.colors", "language.set", "app.ready", "app.shown", "nav.bar", "nav.layers", "nav.back.state", "nav.page", "nav.back.done",
            "downloads.state", "downloads.show", "share.open", "share.list", "share.done", "menu.choose", "update.store")
        /** Only where there is an engine. */
        val ofEngine = listOf("copies.list", "copies.set", "copies.export", "engine.request", "account.signOut.export", "account.signOut.everything", "account.signOut.leave")
        /** Not called: listed where `share.open` takes `pdf`. */
        const val PDF = "share.open.pdf"
        val eventsOfEngine = listOf("copies.changed")
        val events = listOf("nav.select", "insets", "nav.back", "nav.backing", "nav.back.gone", "keyboard", "keyboard.hardware", "downloads.changed", "account.changed", "app.state", "share.waiting")

        /** Only where there is more than one place, and then in each. */
        val ofPlaces = listOf("places.list", "places.open", "reminders.set", "reminders.settings")
        val eventsOfPlaces = listOf("nav.open")
        /** Of an account alone, whether or not the phone can: `push.state` says that. */
        val ofPush = listOf("push.state", "push.enable", "notices.keep")
        val eventsOfPush = listOf("notices.changed", "nav.open")
        /** Only where the app updates itself. There `update.store` leads to that, and to no store. */
        val ofUpdate = listOf("update.state", "update.check", "update.download", "update.restart")
        val eventsOfUpdate = listOf("update.changed")
        /** Nobody is signed in to the pages of this device, and none of them is a copy. */
        private fun isOfAccount(name: String) = listOf("account.", "signin.", "copies.", "unsent.", "push.", "notices.").any(name::startsWith)

        /** What the page of [place] is told it may call. */
        fun listed(place: Place, hasBar: Boolean, hasEngine: Boolean, hasPlaces: Boolean, hasPdf: Boolean = false, hasStore: Boolean = true, hasUpdate: Boolean = false) =
            ((if (hasBar) names else names - "nav.bar" - "menu.choose") - (if (hasStore || hasUpdate) emptySet() else setOf("update.store")) + (if (hasUpdate) ofUpdate else emptyList()) + (if (hasEngine) ofEngine else emptyList()) + (if (hasPlaces) ofPlaces else emptyList()) + (if (hasPdf) listOf(PDF) else emptyList()) + ofPush).filterNot { place == Place.LOCAL && isOfAccount(it) }
        fun listedEvents(place: Place, hasEngine: Boolean, hasPlaces: Boolean, hasUpdate: Boolean = false) = (events + (if (hasUpdate) eventsOfUpdate else emptyList()) + (if (hasEngine) eventsOfEngine else emptyList()) + (if (hasPlaces) eventsOfPlaces else emptyList()) + (if (place == Place.ACCOUNT) eventsOfPush else emptyList())).distinct().filterNot { place == Place.LOCAL && isOfAccount(it) }
        /** Whether it is of the contract with the page, and not of the app's own script. */
        fun isOfContract(name: String) = name in names || name in ofEngine || name in ofPlaces || name in ofPush || name in ofUpdate

        /** [entries]: the ids of the bar's entries. */
        fun read(name: String, payload: Map<String, Any?>, entries: Set<String>): Call = when (name) {
            "shell.info" -> Info
            "update.store" -> OpenStore
            "update.state" -> UpdateState
            "update.check" -> UpdateCheck
            "update.download" -> UpdateDownload
            "update.restart" -> UpdateRestart
            "app.ready" -> Ready
            "app.shown" -> Shown
            "document.starts" -> Starts
            "link.openExternal" -> OpenOutside(payload["url"] as? String ?: throw Refusal.denied())
            "theme.set" -> SetTheme(Theme.of(payload["mode"]) ?: throw Refusal.denied())
            "theme.colors" -> SetColors(Palette.read(payload))
            "language.set" -> SetLanguage((payload["tag"] as? String)?.takeIf(Words::isTag) ?: throw Refusal.denied())
            "nav.layers" -> Layers(payload["open"] as? Boolean ?: throw Refusal.denied())
            "nav.back.state" -> SetBack(BackState(does(payload["does"]), payload["asks"] as? Boolean ?: throw Refusal.denied()))
            "nav.page" -> Page(page(payload), slide(payload))
            "nav.back.done" -> BackDone(
                number = payload["n"]?.let { (it as? Int)?.takeIf { n -> n > 0 } ?: throw Refusal.denied() },
                // Whether it stayed or asks first, the page is to be seen again.
                arrived = (payload["result"] as? String)?.takeIf { it in listOf("arrived", "stayed", "asking") }?.equals("arrived") ?: throw Refusal.denied(),
            )
            "nav.bar" -> Bar(bar(payload, entries))
            "menu.choose" -> Choose((payload["entry"] as? String)?.takeIf { it in entries } ?: throw Refusal.denied(), MenuChoice.read(payload["choices"]))
            "downloads.state" -> AskDownloads
            "downloads.show" -> if (listOf("x", "y", "width", "height").all { (payload[it] as? Number)?.toDouble()?.isFinite() == true }) ShowDownloads else throw Refusal.denied()
            "share.open" -> share(payload)
            "share.list" -> ShareList
            "share.done" -> ShareDone((payload["id"] as? String)?.takeIf(SharedBox::isId) ?: throw Refusal.denied())
            "file.fetch" -> Fetch(payload["url"] as? String ?: throw Refusal.denied(), payload["name"] as? String)
            "file.begin" -> FileBegins(
                name = payload["name"] as? String ?: throw Refusal.denied(),
                type = payload["type"] as? String ?: throw Refusal.denied(),
                size = (payload["size"] as? Number)?.toLong()?.takeIf { it >= 0 } ?: throw Refusal.denied(),
            )
            "file.part" -> FilePart(payload["file"] as? Int ?: throw Refusal.denied(), bytes(payload["data"]))
            "file.end" -> FileEnds(payload["file"] as? Int ?: throw Refusal.denied(), payload["whole"] as? Boolean ?: throw Refusal.denied())
            "account.signIn" -> SignsIn(flag(payload, "again") == true)
            "account.renew" -> Renew
            "account.reauthenticate" -> GoOutside(AppSignIn.Way(word(payload, "provider") ?: throw Refusal.denied(), tenant = word(payload, "tenant"), isAgain = true))
            "account.signOut" -> SignOut(flag(payload, "keep"), changes(payload["changes"], flag(payload, "everything") == true))
            "copies.list" -> ListCopies
            "copies.set" -> SetCopy(
                space = space(payload),
                keep = payload["keep"] as? Boolean ?: throw Refusal.denied(),
                sure = flag(payload, "sure") == true,
            )
            "copies.export" -> ExportCopy(space(payload))
            "engine.request" -> writes(payload)
            "engine.part" -> WritePart(bytes(payload["data"]))
            "signin.external" -> GoOutside(AppSignIn.Way(word(payload, "provider") ?: throw Refusal.denied(), word(payload, "address"), word(payload, "invite"), word(payload, "link")))
            "signin.finish" -> Finish
            "unsent.changed" -> Unsent((payload["count"] as? Int)?.takeIf { it >= 0 } ?: throw Refusal.denied())
            "places.list" -> ListPlaces
            "places.open" -> OpenPlace(Place.of(payload["id"]) ?: throw Refusal.denied(), payload["path"]?.let { (it as? String)?.takeIf(::isAddress) ?: throw Refusal.denied() })
            "reminders.set" -> SetReminders(Reminder.read(payload["items"]), flag(payload, "ask") == true, Reminder.asOf(payload["asOf"]))
            "push.state" -> PushState
            "push.enable" -> EnablePush
            "notices.keep" -> KeepNotices((payload["unread"] as? List<*>)?.takeIf { it.size <= MOST_UNREAD }?.map { id -> (id as? String)?.takeIf { it.length <= MOST } ?: throw Refusal.denied() }?.toSet() ?: throw Refusal.denied())
            "reminders.settings" -> ReminderSettings(ofTimes = when (payload["of"]) {
                "notices" -> false
                "exact" -> true
                else -> throw Refusal.denied()
            })
            "request.body" -> Body(payload["text"] as? String ?: throw Refusal.denied())
            "back.went" -> WentBack(payload["press"] as? Int ?: throw Refusal.denied())
            "back.missed" -> MissedBack(payload["press"] as? Int ?: throw Refusal.denied())
            "field.entered" -> FieldEntered
            "storage.cleared" -> StorageCleared
            "session.said" -> SessionSaid(payload["over"] as? Boolean ?: throw Refusal.denied(), payload["why"] as? Boolean ?: throw Refusal.denied())
            else -> throw Refusal.unsupported()
        }

        private fun space(payload: Map<String, Any?>) = (payload["space"] as? String)?.takeIf { it.length in 1..MOST } ?: throw Refusal.denied()

        /** One that the interface draws a page for, and that leads nowhere else. */
        fun isAddress(path: String) = path.startsWith("/") && !path.startsWith("//") && path.length <= Origin.MOST / 2 && path.none { it <= ' ' || it == '\\' || it == '\u007f' } &&
            Route.isInterface(path.substringBefore('#').substringBefore('?'))

        private fun writes(payload: Map<String, Any?>) = Writes(
            // Reads go with `fetch`.
            method = (payload["method"] as? String)?.takeIf { it in listOf("POST", "PUT", "PATCH", "DELETE") } ?: throw Refusal.denied(),
            path = (payload["path"] as? String)?.takeIf { (it.startsWith("${Route.OF_ENGINE}/") || Route.isHandover(payload["method"] as String, it)) && it.length <= MOST_PATH } ?: throw Refusal.denied(),
            headers = (payload["headers"] as? Map<*, *> ?: emptyMap<Any, Any>()).entries.associate { (name, value) -> (name as? String ?: throw Refusal.denied()) to (value as? String ?: throw Refusal.denied()) },
            size = (payload["size"] as? Int)?.takeIf { it in 0..MOST_WRITTEN } ?: throw Refusal.denied(),
        )

        private fun flag(payload: Map<String, Any?>, of: String) = payload[of]?.let { it as? Boolean ?: throw Refusal.denied() }
        private fun word(payload: Map<String, Any?>, of: String) = payload[of]?.let { (it as? String)?.takeIf { word -> word.length in 1..2048 } ?: throw Refusal.denied() }

        /** [all]: `everything`, which is beside `discard` alone. */
        private fun changes(word: Any?, all: Boolean) = when (word) {
            null -> null
            "send" -> Engine.Changes.SEND
            "export" -> Engine.Changes.EXPORT
            "leave" -> Engine.Changes.LEAVE
            "discard" -> if (all) Engine.Changes.EVERYTHING else Engine.Changes.DISCARD
            else -> throw Refusal.denied()
        }.also { if (all && it != Engine.Changes.EVERYTHING) throw Refusal.denied() }

        private fun slide(payload: Map<String, Any?>): Slide? {
            val opens = when (payload["how"]) {
                null, "none" -> return null
                "open" -> true
                "back" -> false
                else -> throw Refusal.denied()
            }
            return Slide(opens, (payload["began"] as? Long)?.takeIf { it > 0 } ?: throw Refusal.denied(), Pace.of(payload["ms"], payload["curve"]))
        }

        private fun does(does: Any?) = when (does) {
            "none" -> BackState.Does.NONE
            "web" -> BackState.Does.WEB
            "shell" -> BackState.Does.SHELL
            else -> throw Refusal.denied()
        }

        private fun page(payload: Map<String, Any?>): PageEntry {
            fun name(of: String) = (payload[of] as? String)?.takeIf { it.length in 1..MOST } ?: throw Refusal.denied()
            return PageEntry(
                key = name("key"),
                scroll = (payload["scroll"] as? Int)?.takeIf { it >= 0 } ?: throw Refusal.denied(),
                scope = name("scope"),
                isPrivate = flag(payload, "private") == true,
                index = (payload["index"] as? Int)?.takeIf { it >= 0 },
                isRoot = flag(payload, "first") == true,
            )
        }

        private const val MOST = 200
        private const val MOST_UNREAD = 1000
        private const val MOST_PATH = 8 * 1024

        /** The engine takes half of it, and says so itself of what is a little longer. */
        const val MOST_WRITTEN = 16 * 1024 * 1024

        private fun share(payload: Map<String, Any?>): ShareOpen {
            fun words(of: String, most: Int) = payload[of]?.let { (it as? String)?.takeIf { text -> text.length <= most } ?: throw Refusal.denied() }?.takeIf { it.isNotBlank() }
            // What was pressed: the system's sheet of a phone stands at its own place.
            val at = payload["at"] as? Map<*, *> ?: throw Refusal.denied()
            if (listOf("x", "y", "width", "height").any { (at[it] as? Number)?.toDouble()?.isFinite() != true }) throw Refusal.denied()
            val url = words("url", Origin.MOST)
            if (url != null && !Regex("https?://[^\\s]+", RegexOption.IGNORE_CASE).matches(url)) throw Refusal.denied()
            val files = payload["files"]?.let { it as? List<*> ?: throw Refusal.denied() }?.also { if (it.size !in 1..Sending.FILES) throw Refusal.denied() }.orEmpty().map {
                val one = it as? Map<*, *> ?: throw Refusal.denied()
                SharedOut((one["path"] as? String)?.takeIf(Sending::isFile) ?: throw Refusal.denied(), one["name"] as? String ?: throw Refusal.denied())
            }
            val text = words("text", MOST_TEXT)
            val pdf = payload["pdf"]?.let { ((it as? Map<*, *>)?.get("name") as? String)?.takeIf(::isPdfName) ?: throw Refusal.denied() }
            // One of the three.
            if (listOf(files.isNotEmpty(), text != null || url != null, pdf != null).count { it } != 1) throw Refusal.denied()
            return ShareOpen(words("title", MOST_TITLE), text, url, files, pdf)
        }

        private fun isPdfName(name: String) = name.length > 4 && name.endsWith(".pdf") && name.encodeToByteArray().size <= 200 &&
            name.none { it == '/' || it == '\\' || it.isISOControl() }

        private const val MOST_TEXT = 50_000
        private const val MOST_TITLE = 300

        private fun bytes(data: Any?) = try { java.util.Base64.getDecoder().decode(data as? String ?: throw Refusal.denied()) } catch (_: IllegalArgumentException) { throw Refusal.denied() }

        private fun bar(payload: Map<String, Any?>, entries: Set<String>): NavBar {
            val room = payload["room"]
            if (room != null && room !is Boolean) throw Refusal.denied()
            val updateReady = payload["updateReady"]
            if (updateReady != null && updateReady !is Boolean) throw Refusal.denied()
            return NavBar(
                active = (payload["active"] as? String)?.takeIf { it in entries } ?: throw Refusal.denied(),
                visible = payload["visible"] as? Boolean ?: throw Refusal.denied(),
                unread = (payload["unread"] as? Int)?.takeIf { it >= 0 } ?: throw Refusal.denied(),
                canCreate = payload["canCreate"] as? Boolean ?: throw Refusal.denied(),
                room = room as Boolean?,
                updateReady = updateReady == true,
            )
        }
    }
}
