package app.petalbook.android

import android.content.res.AssetManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import androidx.webkit.WebViewAssetLoader
import java.io.IOException
import java.io.InputStream

/** Answers for the server's address with the interface in the package. Called on threads of the web view. */
class Carrier(private val origin: Origin, private val assets: AssetManager) {
    private val loader = WebViewAssetLoader.Builder().setDomain(origin.host).addPathHandler("/", ::file).build()

    /** Null: the web view asks the network itself. */
    fun answer(request: WebResourceRequest): WebResourceResponse? {
        val url = request.url
        if (origin.place(url.toString()) != Origin.Place.INSIDE) {
            // Pictures of other sites are the page's business (its policy says what it may load), another page or frame is not.
            return if (Route.isShown(request.isForMainFrame, request.requestHeaders)) refusal(403, "Forbidden") else null
        }
        if (Route.of(url.path ?: "/") == Route.Server) {
            // What the server answers is data, never a page or a frame, however it was asked for.
            return if (Route.isShown(request.isForMainFrame, request.requestHeaders)) refusal(403, "Forbidden") else null
        }
        if (request.method != "GET" && request.method != "HEAD") return refusal(405, "Method Not Allowed")
        return loader.shouldInterceptRequest(url) ?: refusal(404, "Not Found")
    }

    private fun file(path: String): WebResourceResponse {
        val name = (Route.of(path) as? Route.File)?.name ?: return refusal(404, "Not Found")
        return try {
            answer(200, "OK", Route.type(name), assets.open("$FOLDER/$name"))
        } catch (_: IOException) {
            refusal(404, "Not Found")
        }
    }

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

        // The policy Core's server gives its page (client/webui/webui.go). The app cannot stop a redirect of what the page
        // fetches: `connect-src 'self'` does.
        private const val POLICY = "default-src 'self'; img-src 'self' data: blob: https: http:; style-src 'self' 'unsafe-inline'; " +
            "font-src 'self' data:; connect-src 'self'; frame-ancestors 'none'; base-uri 'self'; form-action 'self'"
    }
}
