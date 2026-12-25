package app.petalbook.android

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.webkit.WebView
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.ScriptHandler
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

/** An answer that is not there yet: it is given to [start]'s argument, once. */
class Later(val start: ((Any?) -> Unit) -> Unit)

/** Carries calls and events between the page and the app. What a call means is the [answer]'s part. */
@SuppressLint("RequiresFeature") // MainActivity asks isSupported before there is a bridge.
class Bridge(private val context: Context, private val origin: Origin, private val entries: List<NavEntry>, private val answer: (Call) -> Any?) {
    /** The document that is there now; what is sent goes to it alone, never to one that came after or before. */
    private var page: JavaScriptReplyProxy? = null
    private var insets: Insets? = null

    private var signOut: ScriptHandler? = null

    /** [clears]: the next document first takes away what the page has stored. */
    fun attach(view: WebView, clears: Boolean) {
        page = null
        insets = null
        val origins = setOf(origin.text)
        WebViewCompat.addWebMessageListener(view, "petalbookNative", origins) { _, message, from, isMainFrame, reply -> heard(message, from, isMainFrame, reply) }
        // Before the other, and so before anything of the page.
        signOut = if (clears) WebViewCompat.addDocumentStartJavaScript(view, script("signout.js"), origins) else null
        val calls = if (entries.isEmpty()) Call.names - "nav.bar" - "menu.choose" else Call.names
        val script = script("bridge.js").replace("__CALLS__", quoted(calls)).replace("__EVENTS__", quoted(Call.events))
        WebViewCompat.addDocumentStartJavaScript(view, script, origins)
    }

    /** The next document leaves what is stored as it is. */
    fun isCleared() {
        signOut?.remove()
        signOut = null
    }

    fun script(name: String) = context.assets.open(name).bufferedReader().use { it.readText() }

    private fun quoted(names: List<String>) = names.joinToString(",", "[", "]") { "'$it'" }

    private fun heard(message: WebMessageCompat, from: Uri, isMainFrame: Boolean, reply: JavaScriptReplyProxy) {
        // The web view asks this too, by the origins given above: a frame of the page has the object, but no word here.
        if (!isMainFrame || from.toString() != origin.text) return
        if (message.type != WebMessageCompat.TYPE_STRING) return
        val said = message.data?.takeIf { it.length <= MOST }?.let(Json::map) ?: return
        val id = said["id"] as? Int ?: return
        val outcome = try {
            @Suppress("UNCHECKED_CAST")
            val call = Call.read(said["name"] as? String ?: throw Refusal.denied(), said["payload"] as? Map<String, Any?> ?: throw Refusal.denied(), ids)
            if (call == Call.Starts) page = reply
            val result = answer(call)
            if (result is Later) return result.start { reply.postMessage(Json.text(mapOf("id" to id, "result" to it))) }
            mapOf("result" to if (result is Insets) told(result) else result)
        } catch (e: Refusal) {
            mapOf("code" to e.code)
        }
        reply.postMessage(Json.text(mapOf("id" to id) + outcome))
    }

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
        private const val MOST = 64 * 1024

        val isSupported get() = WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) &&
            WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
    }
}
