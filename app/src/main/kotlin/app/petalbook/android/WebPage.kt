package app.petalbook.android

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Message
import android.os.SystemClock
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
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
    private val place: Place,
    /** Null: the page is of this device, where nobody signs in or out. */
    private val signIn: SignIn?,
    /** The engine of the pages of this device. */
    private val local: LocalKeeper?,
    private val outside: (String) -> Unit,
    /** There is a new web view, to be shown in place of the one before. */
    private val replaced: (WebView) -> Unit,
    /** The page cannot be kept open. */
    private val failed: () -> Unit,
    /** There is no page yet, as something has to be done before. */
    private val waiting: (Boolean) -> Unit,
    /** The page wanted to sign in over another site. */
    private val unsupported: () -> Unit,
    private val choosing: Choosing,
    /** The page wanted to go to a file of the server's. */
    private val saves: (String) -> Unit,
    /** The path that the page is at now. */
    private val isAt: (String) -> Unit,
    /** The person has signed out: what the app itself has of them goes. */
    private val signedOut: () -> Unit,
    private val later: (Long, () -> Unit) -> (() -> Unit),
    /** A page has its first picture. */
    private val pictured: () -> Unit,
) {
    private val elsewhere = Elsewhere()
    private val carrier = Carrier(origin, activity.assets, place, { method, path, query, headers -> signIn?.answer(method, path, query, headers) }, { method, path ->
        elsewhere.sends(method, path, SystemClock.elapsedRealtime())
        signIn?.sends(method, path)
    }, { method, path, headers -> if (place == Place.LOCAL) local?.answer(method, path, headers, ofAccount = false) else signIn?.keeper?.answer(method, path, headers) },
        { method, path, headers -> local?.answer(method, path, headers, ofAccount = true) },
        { id, n -> Arrivals.of(activity).file(id, n) })
    private val reopening = Reopening(origin.text)
    private var waits = false
    private var asked: WebView? = null
    private var sweeper: WebView? = null
    private val sweeping = Sweeping(::sweep) { signIn?.signingOut?.swept() }

    /** A page whose process ended while nobody saw it is opened when the app comes to the front, not before. */
    var isSeen = true
        set(value) {
            field = value
            if (value && waits) make().loadUrl(reopening.address)
        }
    var view: WebView? = null
        private set

    /** Opens the page the activity had before the system ended it, or [path]. */
    fun open(state: Bundle?, path: String?) {
        // A sign-out the app was ended in the middle of: nothing of before is opened again.
        val isLeaving = signIn?.isLeaving() == true
        // Saved by somebody who has signed out since.
        val state = state?.takeIf { signIn == null || it.getInt(COUNT, -1) == signIn.signingOut.count }
        (path?.let { origin.text + it } ?: state?.getString(ADDRESS))?.let(::visited)
        if (isLeaving) return clear()
        val opens = {
            val view = make()
            if (state == null || path != null || view.restoreState(state) == null) view.loadUrl(reopening.address)
        }
        if (signIn?.goesOnLeaving(GoingOn.Page(
                clears = { if (!isClosed) { waiting(false); clear() } },
                opens = { if (!isClosed) { waiting(false); if (view == null) opens() } },
            )) == true) return waiting(true)
        // One that has cleared all, but perhaps not for good. Under a page that is there already somebody may be signing in.
        if (signIn?.signingOut?.isOpen != true || view != null) return opens()
        signIn.goesOnSweeping { isNobody -> if (isNobody && signIn.signingOut.sweeps) sweepFirst(opens) else opens() }
    }

    /** The person tries again: the start page, as it may be the page before that cannot be kept open. */
    fun openAgain() = make().loadUrl(reopening.retry())

    /** Somebody has signed out, and the page is still theirs. */
    val isClearing get() = signIn?.signingOut?.step == SigningOut.Step.CLEARING

    /** With what is asked and the part, of the page that is there now. */
    val path get() = view?.url?.takeIf { origin.place(it) == Origin.Place.INSIDE }?.let(Uri::parse)?.run { encodedPath + encodedQuery?.let { "?$it" }.orEmpty() + encodedFragment?.let { "#$it" }.orEmpty() }

    private fun pathOf(url: String) = Uri.parse(url).path ?: "/"

    /** The person has signed out: what the web view has of them goes, and with a new one the history of the page too. */
    fun clear() {
        if (signIn == null || isClosed) return
        signedOut()
        signIn.end { isSignedIn ->
            if (isClosed || activity.isDestroyed) return@end
            if (!isSignedIn && pathOf(reopening.address) != LOGIN) visited(origin.text + LOGIN)
            if (isSignedIn) signIn.signingOut.isAnothers()
            val opens = { (view ?: make()).loadUrl(reopening.address) }
            make().clearCache(true)
            if (isSignedIn) opens() else sweepFirst(opens)
        }
    }

    private fun sweepFirst(opens: () -> Unit) {
        waiting(true)
        sweeping.begin {
            waiting(false)
            opens()
        }
    }

    /**
     * What the page has in databases and caches. Android clears these only together with the page's localStorage, where the texts are that no
     * server has: so a page of our address does it, which is never shown and has nothing but `answers.js`.
     */
    @SuppressLint("SetJavaScriptEnabled", "RequiresFeature") // As for the page, and the bridge.
    private fun sweep(said: (Boolean) -> Unit) {
        dropSweeper()
        // Neither the interface nor the server has one there.
        val address = "${origin.text}/device/answers"
        val page = "<!doctype html><script>${bridge.script("answers.js")}</script>"
        val new = WebView(activity)
        sweeper = new
        var stop = {}
        val done = { isGone: Boolean ->
            stop()
            // Not at once: the web view is in the middle of saying it.
            activity.mainExecutor.execute {
                if (sweeper === new) {
                    dropSweeper()
                    said(isGone)
                }
            }
        }
        stop = later(SWEPT) { done(false) }
        new.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
        }
        new.webViewClient = object : WebViewClient() {
            // Loaded from its address, and answered here: a page given as a text may not ask for its service workers. The network is asked for nothing.
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
                val isPage = request.isForMainFrame && request.url.toString() == address
                return if (isPage) WebResourceResponse("text/html", "utf-8", 200, "OK", mapOf("Cache-Control" to "no-store"), page.byteInputStream())
                else WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", emptyMap(), "".byteInputStream())
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                done(false)
                return true
            }
        }
        WebViewCompat.addWebMessageListener(new, "petalbookAnswers", setOf(origin.text)) { _, message, _, _, _ -> done(message.data == "gone") }
        new.loadUrl(address)
    }

    private fun dropSweeper() {
        sweeper?.destroy()
        sweeper = null
    }

    private var leaves: (() -> Unit)? = null

    /** The person has signed out by the app. The page is not taken away before it has done its part: it goes to the sign-in by itself. */
    fun clearSoon() {
        leaves?.invoke()
        leaves = later(PATIENCE) {
            leaves = null
            clear()
        }
        if (pathOf(view?.url.orEmpty()) == LOGIN) isAtSignIn()
    }

    private fun isAtSignIn() {
        leaves?.invoke() ?: return
        leaves = later(0) {
            leaves = null
            clear()
        }
    }

    /** Somebody else is signed in now, [by]: what the one before has stored goes, and the page stays. */
    fun clearOther(by: Who, then: () -> Unit) {
        val view = view ?: return
        view.evaluateJavascript(bridge.signOutScript("IN_PLACE", by.user)) { if (it == "true") then() }
    }

    /** Somebody was signed in while another document was there, or none. */
    fun looksAgain() { view?.loadUrl(reopening.address) }

    /** The page has cleared its own store. */
    fun isCleared() = bridge.isCleared()

    /** The answer comes as [Call.SessionSaid], or not at all. */
    fun askServer() {
        view?.evaluateJavascript(bridge.script("session.js"), null)
    }

    /** The page did not leave after all: as if the person had come back to it, which it knows how to show. */
    fun stayed() {
        view?.evaluateJavascript("dispatchEvent(new PageTransitionEvent('pageshow', { persisted: true }))", null)
    }

    private fun visited(url: String) {
        elsewhere.visited()
        if (origin.place(url) == Origin.Place.INSIDE) reopening.visited(url, pathOf(url))
    }

    fun save(state: Bundle) {
        // Until it is cleared, the page is still the one of the person who has signed out.
        if (isClearing) return
        signIn?.let { state.putInt(COUNT, it.signingOut.count) }
        state.putString(ADDRESS, reopening.address)
        val view = view ?: return
        // Android ends an app whose state is too large.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.SAVE_STATE)) WebViewCompat.saveState(view, state, 200_000, false) else view.saveState(state)
    }

    /** The window goes, or goes on with the other place. */
    fun closeForGood() {
        isClosed = true
        close()
    }
    private var isClosed = false

    fun close() {
        sweeping.drop()
        dropSweeper()
        view?.destroy()
        view = null
        asked?.destroy()
        asked = null
    }

    /** Of the place's own storage, which has to be said before anything else is done with it. */
    @SuppressLint("RequiresFeature") // There is no other place without it: Places.areThere.
    private fun viewOfPlace() = WebView(activity).also { if (place == Place.LOCAL) WebViewCompat.setProfile(it, Places.PROFILE) }

    @SuppressLint("RequiresFeature") // As above.
    private fun cookies(of: WebView) = if (place == Place.LOCAL) WebViewCompat.getProfile(of).cookieManager else CookieManager.getInstance()

    @SuppressLint("SetJavaScriptEnabled") // The interface is a program, and nothing but it is shown here.
    private fun make(): WebView {
        val new = viewOfPlace()
        new.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            setGeolocationEnabled(false)
            setSupportMultipleWindows(true)
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }
        cookies(new).setAcceptThirdPartyCookies(new, false)
        new.webViewClient = Client()
        new.webChromeClient = Chrome()
        // For a link that is in no document: the press on any other is taken by the app's script, which knows the name.
        new.setDownloadListener { url, _, _, _, _ ->
            if (view === new) if (origin.place(url) == Origin.Place.INSIDE) saves(url) else if (url.startsWith("blob:") || url.startsWith("data:")) bridge.send("file.wanted", mapOf("url" to url))
        }
        signIn?.run { bridge.attach(new, signingOut.clearsPage, signingOut.takes, stays) } ?: bridge.attach(new, false, SigningOut.Takes.NOTHING, null)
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

    /** Where an address leads that the page wants to go to. True: it does not go there. Another app opens only for a [press]. */
    private fun leads(url: String, mainFrame: Boolean, press: Boolean, isNewWindow: Boolean = false): Boolean = when (origin.place(url)) {
        Origin.Place.INSIDE -> {
            if (mainFrame && elsewhere.isNext(pathOf(url), SystemClock.elapsedRealtime())) unsupported()
            if (mainFrame && press && Route.isFile(pathOf(url))) saves(url)
            !Route.isInterface(pathOf(url))
        }
        Origin.Place.OUTSIDE -> {
            if (mainFrame && !isNewWindow && elsewhere.isNext(null, SystemClock.elapsedRealtime())) unsupported() else if (mainFrame && press) outside(url)
            true
        }
        Origin.Place.NOWHERE -> true
    }

    private fun reopen(open: () -> Unit) = open(reopening.lost(SystemClock.elapsedRealtime()), open)
    private fun open(isWorthIt: Boolean, open: () -> Unit) {
        if (isWorthIt) return open()
        close()
        failed()
    }

    private inner class Client : WebViewClient() {
        /** What is loading now was refused or failed: a picture of it is none of the page. */
        private var isLost = false

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            isLost = false
        }

        override fun onPageCommitVisible(view: WebView, url: String) {
            if (view === this@WebPage.view && !isLost) pictured()
        }

        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? = carrier.answer(request)

        // Not asked for a form that is posted, nor for what the page's script does with its history: the carrier is.
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = leads(request.url.toString(), request.isForMainFrame, request.hasGesture())

        override fun doUpdateVisitedHistory(view: WebView, url: String, reload: Boolean) {
            if (view !== this@WebPage.view) return
            visited(url)
            signIn?.looked()
            // After it: whoever has signed in by the page is noticed there.
            isAt(pathOf(url))
            if (pathOf(url) == LOGIN) isAtSignIn()
        }

        // Every page of the app is in the package. What fails in the page's place was refused, a posted form for one.
        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) = lost(view, request)

        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) = lost(view, request)

        private fun lost(view: WebView, request: WebResourceRequest) {
            if (!request.isForMainFrame) return
            isLost = true
            view.post {
                if (view !== this@WebPage.view) return@post
                // What was refused is not the page itself, and says nothing about whether that can be kept open.
                val refused = origin.place(request.url.toString()) != Origin.Place.INSIDE || !Route.isInterface(request.url.path ?: "/") || request.method != "GET"
                if (refused) open(reopening.refused(SystemClock.elapsedRealtime())) { view.loadUrl(reopening.address) }
                else reopen { view.loadUrl(reopening.address) }
            }
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            if (view !== this@WebPage.view) return true
            // Nothing is opened yet: there is a new one when it is.
            if (sweeping.isBusy) {
                (view.parent as? ViewGroup)?.removeView(view)
                view.destroy()
                this@WebPage.view = null
            } else if (isSeen) reopen { make().loadUrl(reopening.address) }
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
        private fun done(view: WebView) {
            if (asked !== view) return
            asked = null
            view.destroy()
        }

        override fun onShowFileChooser(view: WebView, answer: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
            if (view !== this@WebPage.view) return false
            return choosing.choose(answer, params)
        }

        /** A link to a new window. There is only one: ours opens in it, another site in the browser. */
        override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, result: Message): Boolean {
            // The address is learned by a web view that is never shown and loads nothing.
            asked?.destroy()
            val asked = viewOfPlace()
            this@WebPage.asked = asked
            asked.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val url = request.url.toString()
                    if (!leads(url, true, isUserGesture, isNewWindow = true)) this@WebPage.view?.loadUrl(url)
                    // Not at once: the web view is in the middle of asking. And not by the view itself, which is in no window.
                    activity.mainExecutor.execute { done(view) }
                    return true
                }

                // Android ends the app where nobody answers for this.
                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                    done(view)
                    return true
                }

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
        const val COUNT = "sign-outs"
        const val LOGIN = "/login"

        /** For the page to go to its sign-in after a sign-out. */
        const val PATIENCE = 3_000L

        /** `answers.js` gives up after 2 s itself. */
        const val SWEPT = 3_000L
    }
}
