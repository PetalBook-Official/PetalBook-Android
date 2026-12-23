package app.petalbook.android

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.os.Message
import android.os.SystemClock
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import kotlin.math.roundToInt

/** The window's one page: the web view, where it may go, and what happens when its process ends. */
class WebPage(
    private val activity: Activity,
    private val origin: Origin,
    private val bridge: Bridge,
    private val outside: (String) -> Unit,
    /** There is a new web view, to be shown in place of the one before. */
    private val replaced: (WebView) -> Unit,
    /** The page cannot be kept open. */
    private val failed: () -> Unit,
) {
    private val carrier = Carrier(origin, activity.assets)
    private var address = origin.text + "/"
    private var ended: Long? = null
    private var waits = false
    private var asked: WebView? = null

    /** A page whose process ended while nobody saw it is opened when the app comes to the front, not before. */
    var isSeen = true
        set(value) {
            field = value
            if (value && waits) make().loadUrl(address)
        }
    var view: WebView? = null
        private set

    /** Opens the page the activity had before the system ended it, or [path]. */
    fun open(state: Bundle?, path: String?) {
        (path?.let { origin.text + it } ?: state?.getString(ADDRESS))?.let { address = it }
        val view = make()
        if (state == null || path != null || view.restoreState(state) == null) view.loadUrl(address)
    }

    fun openAgain() {
        ended = null
        make().loadUrl(address)
    }

    fun save(state: Bundle) {
        state.putString(ADDRESS, address)
        val view = view ?: return
        // Android ends an app whose state is too large.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.SAVE_STATE)) WebViewCompat.saveState(view, state, 200_000, false) else view.saveState(state)
    }

    fun close() {
        view?.destroy()
        view = null
        asked?.destroy()
        asked = null
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun make(): WebView {
        val new = WebView(activity)
        new.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            setGeolocationEnabled(false)
            setSupportMultipleWindows(true)
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(new, false)
        new.webViewClient = Client()
        new.webChromeClient = Chrome()
        bridge.attach(new)
        val old = view
        view = new
        waits = false
        sizeText()
        replaced(new)
        old?.destroy()
        return new
    }

    /** The system's text size, which a web view takes over only when it is made. */
    fun sizeText() {
        view?.settings?.textZoom = (activity.resources.configuration.fontScale * 100).roundToInt()
    }

    /** Where an address leads that the page wants to go to. True: it does not go there. */
    private fun leads(url: String, mainFrame: Boolean): Boolean = when (origin.place(url)) {
        Origin.Place.INSIDE -> Route.of(android.net.Uri.parse(url).path ?: "/") == Route.Server
        Origin.Place.OUTSIDE -> {
            if (mainFrame) outside(url)
            true
        }
        Origin.Place.NOWHERE -> true
    }

    /** Once. A page that is lost again within ten seconds would be so forever. */
    private fun reopen(open: () -> Unit) {
        val now = SystemClock.elapsedRealtime()
        val again = ended.let { it != null && now - it < 10_000 }
        ended = now
        if (again) {
            close()
            failed()
        } else open()
    }

    private inner class Client : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? = carrier.answer(request)

        // Not asked for a form that is posted, nor for what the page's script does with its history: the carrier is.
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = leads(request.url.toString(), request.isForMainFrame)

        override fun doUpdateVisitedHistory(view: WebView, url: String, reload: Boolean) {
            if (origin.place(url) == Origin.Place.INSIDE && Route.of(android.net.Uri.parse(url).path ?: "/") != Route.Server) address = url
        }

        // Every page of the app is in the package. What fails in the page's place was refused, a posted form for one.
        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) = lost(view, request)

        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) = lost(view, request)

        private fun lost(view: WebView, request: WebResourceRequest) {
            if (request.isForMainFrame) view.post { if (view === this@WebPage.view) reopen { view.loadUrl(address) } }
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            if (view !== this@WebPage.view) return true
            if (isSeen) reopen { make().loadUrl(address) }
            else {
                // The system took the memory. It is not asked for again before the page is needed.
                waits = true
                (view.parent as? ViewGroup)?.removeView(view)
                close()
            }
            return true
        }
    }

    private inner class Chrome : WebChromeClient() {
        /** A link to a new window. There is only one: ours opens in it, another site in the browser. */
        override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, result: Message): Boolean {
            // The address is learned by a web view that is never shown and loads nothing.
            asked?.destroy()
            val asked = WebView(activity)
            this@WebPage.asked = asked
            asked.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val url = request.url.toString()
                    if (!leads(url, true)) this@WebPage.view?.loadUrl(url)
                    // Not at once: the web view is in the middle of asking. And not by the view itself, which is in no window.
                    activity.mainExecutor.execute {
                        if (this@WebPage.asked === view) {
                            view.destroy()
                            this@WebPage.asked = null
                        }
                    }
                    return true
                }

                // Android ends the app where nobody answers for this.
                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail) = true

                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest) =
                    WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", emptyMap(), "".byteInputStream())
            }
            (result.obj as WebView.WebViewTransport).webView = asked
            result.sendToTarget()
            return true
        }
    }

    private companion object {
        const val ADDRESS = "address"
    }
}
