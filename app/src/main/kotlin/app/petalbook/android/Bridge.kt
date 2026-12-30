package app.petalbook.android

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.webkit.WebView
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.ScriptHandler
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

/** Carries calls and events between the page and the app. What a call means is the [answer]'s part. */
@SuppressLint("RequiresFeature") // MainActivity asks isSupported before there is a bridge.
class Bridge(private val context: Context, private val origin: Origin, private val entries: List<NavEntry>, private val place: Place, private val hasEngine: Boolean, private val hasPlaces: Boolean, private val carries: () -> Boolean, private val written: (Written) -> Later, private val answer: (Call) -> Any?) {
    /** The document that is there now; what is sent goes to it alone, never to one that came after or before. */
    private var page: JavaScriptReplyProxy? = null
    private val hasUpdate = AppUpdates.of(context) != null
    private val calls = Call.listed(place, entries.isNotEmpty(), hasEngine, hasPlaces, Pdf.isHere, AppUpdates.HAS_STORE, hasUpdate)
    /** Another one for each document. */
    val document: Any? get() = page
    private var insets: Insets? = null

    private var signOut: ScriptHandler? = null

    /** [clears]: the next document first takes away what the page has stored, but for the word that [stays] is signed in. */
    fun attach(view: WebView, clears: Boolean, takes: SigningOut.Takes, stays: String?) {
        page = null
        insets = null
        bodies.clear()
        writing = null
        val origins = setOf(origin.text)
        WebViewCompat.addWebMessageListener(view, "petalbookNative", origins) { _, message, from, isMainFrame, reply -> heard(message, from, isMainFrame, reply) }
        // Before the other, and so before anything of the page.
        signOut = if (clears) WebViewCompat.addDocumentStartJavaScript(view, signOutScript(takes.name, stays), origins) else null
        val signIns = if (place == Place.LOCAL) emptyList() else Route.signIns.flatMap { (method, paths) -> paths.map { "$method $it" } }
        val script = script("bridge.js").replace("__PLACE__", place.id).replace("__VERSION__", BuildConfig.VERSION_NAME).replace("__CALLS__", quoted(calls)).replace("__EVENTS__", quoted(Call.listedEvents(place, hasEngine, hasPlaces, hasUpdate))).replace("__SIGN_INS__", quoted(signIns))
        WebViewCompat.addDocumentStartJavaScript(view, script, origins)
    }

    /** The next document leaves what is stored as it is. */
    fun isCleared() {
        signOut?.remove()
        signOut = null
    }

    /** [there]: the server's id of whoever is signed in now. */
    fun signOutScript(takes: String, there: String?) = script("signout.js").replace("__TAKES__", takes).replace("'__THERE__'", Json.text(listOf(there)).removeSurrounding("[", "]"))

    fun script(name: String) = context.assets.open(name).bufferedReader().use { it.readText() }

    private fun quoted(names: List<String>) = names.joinToString(",", "[", "]") { "'$it'" }

    private fun heard(message: WebMessageCompat, from: Uri, isMainFrame: Boolean, reply: JavaScriptReplyProxy) {
        // The web view asks this too, by the origins given above: a frame of the page has the object, but no word here.
        if (!isMainFrame || from.toString() != origin.text) return
        if (message.type != WebMessageCompat.TYPE_STRING) return
        val said = message.data?.takeIf { it.length <= MOST }?.let(Json::map) ?: return
        val id = said["id"] as? Int ?: return
        val outcome = try {
            val name = said["name"] as? String ?: throw Refusal.denied()
            if (Call.isOfContract(name) && name !in calls) throw Refusal.unsupported()
            @Suppress("UNCHECKED_CAST")
            val call = Call.read(name, said["payload"] as? Map<String, Any?> ?: throw Refusal.denied(), ids)
            if (call == Call.Starts) {
                page = reply
                bodies.clear()
                writing = null
            }
            if (call is Call.Body) mapOf("result" to keep(call.text)) else {
                val result = when (call) {
                    // The script asks for the answer with the last piece, and an empty body has none.
                    is Call.Writes -> Written(call).let { if (it.isWhole) written(it) else { writing = it; null } }
                    is Call.WritePart -> (writing ?: throw Refusal.denied()).let {
                        if (!it.takes(call.bytes)) {
                            writing = null
                            throw Refusal.denied()
                        }
                        if (it.isWhole) {
                            writing = null
                            written(it)
                        } else null
                    }
                    else -> answer(call)
                }
                if (result is Later) return result.then { outcome ->
                    // What is long goes ahead in pieces.
                    result.pieces.forEach { reply.postMessage(it(id)) }
                    reply.postMessage(Json.text(mapOf("id" to id) + outcome))
                }
                mapOf("result" to if (result is Insets) mapOf("insets" to told(result), "carries" to carries()) else result)
            }
        } catch (e: Refusal) {
            mapOf("code" to e.code)
        }
        reply.postMessage(Json.text(mapOf("id" to id) + outcome))
    }

    /** An answer that takes its time. Given once, on the main thread. */
    class Later {
        /** Messages before the last one, ready to go but for the number of the call. */
        var pieces = emptyList<(id: Int) -> String>()
        private var outcome: Map<String, Any?>? = null
        private var then: ((Map<String, Any?>) -> Unit)? = null
        fun answer(result: Any?) = give(mapOf("result" to result))
        fun refuse(why: Refusal) = give(mapOf("code" to why.code))
        private fun give(new: Map<String, Any?>) {
            if (outcome != null) return
            outcome = new
            then?.invoke(new)
        }
        fun then(work: (Map<String, Any?>) -> Unit) {
            then = work
            outcome?.let(work)
        }
    }

    // ---- What the page writes

    /** A request to the engine on its way. The script sends one after the other, so there is one at most, and a new document drops it. */
    private var writing: Written? = null

    class Written(val head: Call.Writes) {
        val body = ByteArray(head.size)
        private var at = 0
        val isWhole get() = at == body.size
        /** False: it is more than was said. */
        fun takes(piece: ByteArray): Boolean {
            if (piece.isEmpty() || piece.size > body.size - at) return false
            piece.copyInto(body, at)
            at += piece.size
            return true
        }
    }

    // ---- What requests of a sign-in carry

    private val bodies = ConcurrentHashMap<String, String>()
    private var last = 0

    /** Only while a sign-in is open, and for one request each. */
    private fun keep(text: String): String {
        if (!carries() || text.length > MOST_BODY) throw Refusal.denied()
        // Of requests that were given up before they were sent.
        if (bodies.size >= 8) bodies.keys.minByOrNull { it.toInt() }?.let(bodies::remove)
        return (++last).toString().also { bodies[it] = text }
    }

    fun body(id: String): String? = bodies.remove(id)

    private val ids = entries.map { it.id }.toSet()

    /** The whole set in one event, and only when something changed. */
    fun tell(insets: Insets) {
        if (page == null || insets == this.insets) return
        send("insets", told(insets))
    }

    private fun told(insets: Insets): Map<String, Any?> {
        this.insets = insets
        return mapOf("top" to insets.top, "right" to insets.right, "bottom" to insets.bottom, "left" to insets.left)
    }

    fun send(event: String, payload: Map<String, Any?>) {
        page?.postMessage(Json.text(mapOf("event" to event, "payload" to payload)))
    }

    /** The event `nav.back`. The app's script keeps it from the page from [until] on, and says whether the page got it. */
    fun goBack(number: Int, until: Long, began: Long?) {
        val payload = listOfNotNull("n" to number, began?.let { "began" to it }).toMap()
        page?.postMessage(Json.text(mapOf("event" to "nav.back", "payload" to payload, "until" to until)))
    }

    companion object {
        /** The answer to `engine.request`. [ask] gives it on any thread, and [main] does its work on the main one while the window is there. */
        fun answered(main: (() -> Unit) -> Unit, ask: ((Result<Engine.Answer>) -> Unit) -> Unit): Later {
            val later = Later()
            ask { result ->
                // Here, and not on the main thread: it may be a whole page.
                val told = result.mapCatching(::told)
                main {
                    told.fold({ (head, pieces) ->
                        later.pieces = pieces
                        later.answer(head)
                    }, { later.refuse(it as? Refusal ?: Refusal.failed()) })
                }
            }
            return later
        }

        /** Of one message: a hundred reminders with all that they may have. */
        const val MOST = 1024 * 1024
        private const val MOST_BODY = 30_000

        /** An answer of the engine for the page: `{status, headers}` for [Later.answer], and the messages with its body. Not on the main thread, which has only to send them. */
        fun told(answer: Engine.Answer): Pair<Map<String, Any?>, List<(id: Int) -> String>> {
            val text = answer.body.use { body ->
                val all = java.io.ByteArrayOutputStream()
                val piece = ByteArray(64 * 1024)
                while (true) {
                    val count = body.read(piece)
                    if (count < 0) break
                    if (all.size() + count > Call.MOST_WRITTEN) throw IOException("too long")
                    all.write(piece, 0, count)
                }
                all.toString("UTF-8")
            }
            return mapOf("status" to answer.status, "headers" to answer.headers) to split(text, PIECE).map { part ->
                val said = Json.text(listOf(part)).removeSurrounding("[", "]")
                ({ id: Int -> """{"id":$id,"part":$said}""" })
            }
        }

        /** Never between the two halves of a sign. */
        fun split(text: String, most: Int): List<String> = buildList {
            var at = 0
            while (at < text.length) {
                var end = minOf(at + most, text.length)
                if (end < text.length && text[end - 1].isHighSurrogate()) end--
                add(text.substring(at, end))
                at = end
            }
        }

        private const val PIECE = 256 * 1024

        val isSupported get() = WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) &&
            WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
    }
}
