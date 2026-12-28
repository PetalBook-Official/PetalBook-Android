package app.petalbook.android

import android.content.res.AssetManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import java.io.File
import java.io.IOException
import java.io.InputStream

/** Answers for the server's address with the interface in the package. Called on threads of the web view. */
class Carrier(private val origin: Origin, private val assets: AssetManager, private val place: Place, private val signs: (method: String, path: String, query: String?, headers: Map<String, String>) -> AppServer.Answer?, private val sends: (method: String, path: String) -> Unit,
    /** The engine of the page's place. Null: none is there for it. */
    private val engine: (method: String, path: String, headers: Map<String, String>) -> Engine.Answer?,
    /** For an account's page, that of the pages of this device. */
    private val local: (method: String, path: String, headers: Map<String, String>) -> Engine.Answer?,
    /** A file of what was shared with the app, if the page is given it. */
    private val shared: (id: String, n: Int) -> File?) {
    /** Null: the web view asks the network itself. */
    fun answer(request: WebResourceRequest): WebResourceResponse? {
        val url = request.url
        if (origin.place(url.toString()) != Origin.Place.INSIDE) {
            // Pictures of other sites are the page's business (its policy says what it may load), another page or frame is not.
            return if (origin.isBeside(url.toString()) || Route.isShown(request.isForMainFrame, request.requestHeaders)) refusal(403, "Forbidden") else null
        }
        val path = url.path ?: "/"
        if (Route.of(path) == Route.Server) {
            // What the server answers is data, never a page or a frame, however it was asked for.
            if (Route.isShown(request.isForMainFrame, request.requestHeaders)) return refusal(403, "Forbidden")
            // The pages of this device have no server: what was asked for by mistake does not reach one.
            if (place == Place.LOCAL) return said(404, "not_found", "No such endpoint.")
            sends(request.method, path)
            return try {
                signs(request.method, path, url.encodedQuery, request.requestHeaders)?.let(::given)
            } catch (_: IOException) {
                // For the app's script, which makes of it what a page gets without a connection.
                WebResourceResponse("text/plain", "utf-8", 502, "Bad Gateway", mapOf(FAILED to "1", "Cache-Control" to "no-store"), "".byteInputStream())
            }
        }
        if (Route.of(path) == Route.Device) return device(request, engine) ?: if (place == Place.LOCAL) said(503, "unavailable", "The pages on this device cannot be read.") else refusal(404, "Not Found")
        if (Route.of(path) == Route.DeviceLocal) return (if (place == Place.LOCAL) null else device(request) { method, asked, headers -> Route.ofLocal(asked)?.let { local(method, it, headers) } }) ?: said(404, "not_found", "No such endpoint.")
        val asked = Route.of(path)
        if (asked is Route.Shared) return sharedFile(request, asked)
        if (request.method != "GET" && request.method != "HEAD") return refusal(405, "Method Not Allowed")
        return file(path)
    }

    /** Another app's bytes: data for this page alone, never a page or a frame. */
    private fun sharedFile(request: WebResourceRequest, asked: Route.Shared): WebResourceResponse {
        if (Route.isShown(request.isForMainFrame, request.requestHeaders) || !origin.isOwn(request.requestHeaders)) return refusal(403, "Forbidden")
        if (request.method != "GET") return refusal(405, "Method Not Allowed")
        val file = shared(asked.id, asked.n) ?: return refusal(404, "Not Found")
        val body = try { file.inputStream() } catch (_: IOException) { return refusal(404, "Not Found") }
        return WebResourceResponse("application/octet-stream", null, 200, "OK",
            mapOf("X-Content-Type-Options" to "nosniff", "Cache-Control" to "no-store", "Content-Length" to file.length().toString()), body)
    }

    /** From the spaces on this device. What writes goes over the bridge: a web view does not say what such a request carries, and the engine would take it for nothing. */
    private fun device(request: WebResourceRequest, engine: (method: String, path: String, headers: Map<String, String>) -> Engine.Answer?): WebResourceResponse? {
        // Data, never a page or a frame, and for this page alone.
        if (Route.isShown(request.isForMainFrame, request.requestHeaders) || !origin.isOwn(request.requestHeaders)) return refusal(403, "Forbidden")
        if (request.method != "GET" && request.method != "HEAD") return refusal(405, "Method Not Allowed")
        val url = request.url
        val answer = engine(request.method, url.encodedPath.orEmpty() + url.encodedQuery?.let { "?$it" }.orEmpty(), request.requestHeaders) ?: return null
        // Android ends the app over an answer that leads elsewhere. The engine gives none for an address as the interface writes it.
        if (answer.status !in 200..299 && answer.status !in 400..599) {
            answer.body.close()
            return refusal(502, "Bad Gateway")
        }
        val type = answer.headers.entries.firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }?.value.orEmpty()
        return WebResourceResponse(type.substringBefore(';').trim().ifEmpty { "application/octet-stream" }, "utf-8", answer.status, "Answer", answer.headers, Engine.Part.of(answer.body, request.requestHeaders))
    }

    /** An answer that the app itself has fetched. Its cookies are not in it. */
    private fun given(answer: AppServer.Answer): WebResourceResponse {
        val type = answer.headers.entries.firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }?.value.orEmpty()
        return WebResourceResponse(type.substringBefore(';').trim().ifEmpty { "application/octet-stream" }, "utf-8", answer.status, "Answer", answer.headers, answer.body.inputStream())
    }

    private fun file(path: String): WebResourceResponse {
        val name = (Route.of(path) as? Route.File)?.name ?: return refusal(404, "Not Found")
        return try {
            answer(200, "OK", Route.type(name), assets.open("$FOLDER/$name"))
        } catch (_: IOException) {
            refusal(404, "Not Found")
        }
    }

    /** In the engine's words, and with its mark, so that the page takes it for an answer. */
    private fun said(status: Int, code: String, message: String) = WebResourceResponse("application/json", "utf-8", status, "Answer", mapOf("PetalBook-API" to "1", "Cache-Control" to "no-store"),
        Json.text(mapOf("error" to code, "message" to message)).byteInputStream())

    private fun refusal(status: Int, why: String) = answer(status, why, "text/plain", "".byteInputStream())

    private fun answer(status: Int, why: String, type: String, body: InputStream) = WebResourceResponse(
        type, if (type.startsWith("text/") || type.endsWith("json")) "utf-8" else null, status, why,
        mapOf(
            "Content-Security-Policy" to POLICY,
            "X-Content-Type-Options" to "nosniff",
            "Referrer-Policy" to "same-origin",
            "Cache-Control" to if (status == 200) "no-cache" else "no-store",
        ),
        body,
    )

    companion object {
        /** In the package's assets, where scripts/web.sh puts it. */
        const val FOLDER = "web"

        private const val FAILED = "PetalBook-Failed"

        // The policy Core's server gives its page (client/webui/webui.go). The app cannot stop a redirect of what the page
        // fetches: `connect-src 'self'` does.
        private const val POLICY = "default-src 'self'; img-src 'self' data: blob: https: http:; style-src 'self' 'unsafe-inline'; " +
            "font-src 'self' data:; connect-src 'self'; frame-ancestors 'none'; base-uri 'self'; form-action 'self'"
    }
}
