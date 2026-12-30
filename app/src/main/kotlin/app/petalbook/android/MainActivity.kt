package app.petalbook.android

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.window.BackEvent
import android.window.OnBackAnimationCallback
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher

/** The app's one window: the interface, or a page that says what is missing for it. */
class MainActivity : Activity() {
    /** Of the place that is shown: another one has a root of its own. */
    private lateinit var root: FrameLayout
    private var shell: Shell? = null
    /** Over all that the window shows: the start of the app, or the place that is left. */
    private var start: Cover? = null
    private var asksForUpdate = false
    private var onBack: OnBackInvokedCallback? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        state?.let { Shell.keep(it, pages) }
        // Not again for a window that comes back, or from the list of recent apps.
        if (state == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) tapped = target(intent)
        // After an update of its own the app goes on where it was, unless Android has kept the page itself.
        val was = update?.cameFrom()
        if (state == null && tapped == null) tapped = was
        tapped?.let { Places(this).last = it.first }
        update?.window = updated
        Arrivals.of(this).window = arriving
        if (Receiving.isNew(intent.action, intent.flags, state != null)) take(intent)
        place = Places(this).last
        root = FrameLayout(this)
        setContentView(root)
        // The page reaches every edge of the window, and nothing of the system's lies between it and the bars' icons.
        window.isNavigationBarContrastEnforced = false
        window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS }
        if (Build.VERSION.SDK_INT < 35) @Suppress("DEPRECATION") {
            // From Android 15 on the system does these three by itself.
            window.setDecorFitsSystemWindows(false)
            window.statusBarColor = 0
            window.navigationBarColor = 0
        }
        // Over all that the window ever shows, and with its first picture. A window that takes the place of another has it only
        // if that was still in the middle of it, and then at rest.
        val before = lastNonConfigurationInstance as? Boolean
        if (before != true) start = StartScreen(this, before == null, ::startChanged) { if (!isDestroyed) start() }.also(::cover)
        else start()
    }

    // ---- Updates of the app's own

    private val update by lazy { AppUpdates.of(this) }
    private val main = Handler(Looper.getMainLooper())
    /** Goes on once the page has gone, which it does as soon as nothing of it is seen. */
    private var ending: (() -> Unit)? = null
    /** The page has gone for an update that was then not installed. */
    private var isAway = false

    private val updated = object : AppUpdate.Window {
        override fun changed() { shell?.updateChanged() }
        override fun says(words: Int, name: String, action: Int, act: (Activity) -> Unit) { shell?.sayUpdate(words, name, action) { act(this@MainActivity) } }
        override fun ends(then: () -> Unit) {
            ending = then
            // Android takes its time to say that the window is covered.
            if (isStarted) main.postDelayed(::endPage, COVERED) else endPage()
        }
    }

    /** The web view writes what a page has stored to the disk up to a minute later, and at once when the page goes. */
    private fun endPage() {
        val then = ending ?: return
        ending = null
        // The page has just heard that it is not seen, and puts away what is typed.
        main.postDelayed({
            shell?.takeIf { !isDestroyed }?.let {
                it.path?.let { path -> update?.goesFrom(place, path) }
                it.save(pages)
                it.close()
                shell = null
                isAway = true
                root.removeAllViews()
            }
            main.postDelayed(then, WRITTEN)
        }, HEARD)
    }

    private val arriving by lazy { Arriving(this) { shell?.look ?: KeptLook(this, place).look } }

    /** Another app shares something with this one. */
    private fun take(intent: Intent) {
        // The window takes any intent that names it, so this holds also where the sheets do not offer the app.
        if (BuildConfig.TAKES_SHARED) Arrivals.of(this).take(intent)
    }

    private fun cover(view: View) = addContentView(view, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

    @Deprecated("Its successor is in a library that the app does not need otherwise")
    override fun onRetainNonConfigurationInstance(): Any = start?.isUp != true

    private fun startChanged() {
        shell?.startChanged() ?: Shell.paint(this, KeptLook(this, place).look, start)
        backChanged()
    }

    /** What the system said before there was a shell. */
    private val early = mutableListOf<(Shell) -> Unit>()
    private var isStarted = false
    private var isInFront = false
    private var place = Place.ACCOUNT
    /** What the pages of the places were, as the system keeps it with the window: a place that is opened again is where it was. */
    private val pages = Bundle()

    private fun start() {
        if (!WebViewVersion.isEnough(WebViewVersion.installed?.versionName) || !Bridge.isSupported) return askForUpdate()
        root.removeAllViews()
        Dev.prepare(this) {
            if (isDestroyed) return@prepare
            // The page begins where the notice leads.
            val to = tapped?.takeIf { it.first == place }?.second?.also { tapped = null }
            show(to ?: Dev.path(intent).takeUnless { Receiving.isShare(intent.action) })
        }
    }

    /** Where a notice leads that was tapped, until the page goes there. */
    private var tapped: Pair<Place, String>? = null

    /** Of a reminder, or of a notice of the account. */
    private fun target(intent: Intent) = SystemNotices.target(this, intent) ?: SystemPush.target(intent)

    private fun follow() {
        val shell = shell?.takeIf { isStarted && !it.isGoing } ?: return
        val (to, path) = tapped ?: return
        tapped = null
        shell.follow(to, path)
    }

    private fun show(path: String?) {
        val shell = Shell(this, root, place, start, ::backChanged, ::leave, ::hide, ::goTo).also { shell = it }
        shell.open(pages, path)
        // In this order: whether the app is seen, what came back from the browser, and then that the app is in front, which without it
        // means that the person gave up.
        shell.seen(isStarted)
        early.forEach { it(shell) }
        early.clear()
        if (isInFront) shell.inFront(true)
        backChanged()
        follow()
    }

    /** The other place, with a page of its own: there is only one at a time. What was seen stays over it until it has something to show. */
    private fun goTo(to: Place, path: String?) {
        val from = root
        PlaceCover.photograph(this, from) { picture ->
            val old = shell?.takeIf { !isDestroyed } ?: return@photograph
            (start as? View)?.let { (it.parent as? ViewGroup)?.removeView(it) }
            start = PlaceCover(this, picture, KeptLook(this, place).look, ::startChanged).also(::cover)
            old.save(pages)
            old.close()
            shell = null
            place = to
            // Also where the app itself led away from pages that only its update opens: a window made anew must be where a sign-in was begun.
            Places(this).last = to
            root = FrameLayout(this)
            (from.parent as ViewGroup).run {
                addView(root, indexOfChild(from), FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
                removeView(from)
            }
            show(path)
            shell?.tellTheme()
        }
    }

    /** In place of the interface, which an older web view would show wrongly. */
    private fun askForUpdate() {
        asksForUpdate = true
        // In the colors that the page last said: an app that was updated may find its web view too old.
        val look = KeptLook(this, place).look
        Shell.paint(this, look, start)
        start?.pageIsThere()
        root.removeAllViews()
        root.addView(Notice(this, look, R.string.update_title, R.string.update_text, R.string.update_action) {
            val name = WebViewVersion.installed?.packageName ?: "com.google.android.webview"
            for (address in listOf("market://details?id=$name", "https://play.google.com/store/apps/details?id=$name")) {
                try {
                    return@Notice startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address)))
                } catch (_: ActivityNotFoundException) {
                    // No store on this device: its page in the browser.
                } catch (_: SecurityException) {
                    // One that does not let itself be opened from here.
                }
            }
        })
        root.requestApplyInsets()
    }

    override fun onStart() {
        super.onStart()
        isStarted = true
        if (isAway) {
            isAway = false
            show(null)
        } else shell?.seen(true)
        update?.seen(true)
        follow()
    }

    override fun onResume() {
        super.onResume()
        isInFront = true
        shell?.inFront(true)
        // Back from the store, with a web view that is new enough.
        if (asksForUpdate && WebViewVersion.isEnough(WebViewVersion.installed?.versionName) && Bridge.isSupported) recreate()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        shell?.focused()
    }

    override fun onConfigurationChanged(configuration: Configuration) {
        super.onConfigurationChanged(configuration)
        if (asksForUpdate) askForUpdate() else shell?.configured()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Each one that comes to a window that is there is new.
        if (Receiving.isShare(intent.action)) return take(intent)
        // Coming back from the home screen is no new start.
        Dev.path(intent)?.let { shell?.open(null, it) }
        tapped = target(intent) ?: return
        follow()
    }

    override fun onRequestPermissionsResult(request: Int, names: Array<out String>, results: IntArray) {
        if (request != SystemNotices.QUESTION) return super.onRequestPermissionsResult(request, names, results)
        SystemNotices(this).heard(this, results)
        shell?.questionGone()
    }

    @Deprecated("Its successor is in a library that the app does not need otherwise")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        if (shell == null) early += { it.answered(request, result, data) }
        else if (shell?.answered(request, result, data) != true) @Suppress("DEPRECATION") super.onActivityResult(request, result, data)
    }

    override fun onPause() {
        super.onPause()
        isInFront = false
        shell?.inFront(false)
    }

    override fun onStop() {
        super.onStop()
        isStarted = false
        shell?.seen(false)
        update?.seen(false)
        endPage()
    }

    override fun onSaveInstanceState(state: Bundle) {
        super.onSaveInstanceState(state)
        // Without a shell yet, what the window before had is still what counts.
        shell?.save(pages)
        Shell.keep(pages, state)
    }

    override fun onDestroy() {
        if (Arrivals.of(this).window === arriving) Arrivals.of(this).window = null
        arriving.drop()
        if (update?.window === updated) update?.window = null
        endPage()
        shell?.close()
        shell = null
        super.onDestroy()
    }

    /** Keeps a page that shows a secret out of the system's list of recent apps, and lets the person take a screenshot of it. */
    private fun hide(hides: Boolean) {
        // Before Android 13 only the whole window can be kept from being pictured, screenshots too. Doing that only as the app is
        // left comes too late: the system has its picture by then, more often than not.
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(!hides)
    }

    // ---- Back

    /** The callback is there only while back is ours: without it the system shows where back leads, and goes there. */
    private fun backChanged() {
        val shell = shell ?: return
        // Under the mark nobody sees what back would do in the page: it is the system's.
        val isOurs = shell.back.decide(shell.isTyping, shell.gesture.run { isRunning || isWaiting }) && start?.isUp != true
        if (Build.VERSION.SDK_INT < 33) return
        val registered = onBack
        if (isOurs && registered == null) {
            onBack = callback(shell.gesture).also { onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, it) }
        } else if (!isOurs && registered != null) {
            onBackInvokedDispatcher.unregisterOnBackInvokedCallback(registered)
            onBack = null
        }
    }

    /** From Android 14 on the system tells how far the finger is; before, only that back was made. */
    private fun callback(gesture: BackGesture): OnBackInvokedCallback {
        if (Build.VERSION.SDK_INT < 34) return OnBackInvokedCallback(gesture::invoked)
        return object : OnBackAnimationCallback {
            private var way: BackProgress? = null
            override fun onBackStarted(event: BackEvent) {
                val edge = if (event.swipeEdge == BackEvent.EDGE_RIGHT) BackGesture.Edge.RIGHT else BackGesture.Edge.LEFT
                way = BackProgress(event.touchX, root.width, edge)
                gesture.started(edge)
            }
            override fun onBackProgressed(event: BackEvent) = gesture.progressed(way?.at(event.touchX, event.progress) ?: event.progress)
            override fun onBackCancelled() {
                gesture.cancelled()
                backChanged()
            }
            override fun onBackInvoked() {
                gesture.invoked()
                backChanged()
            }
        }
    }

    @SuppressLint("GestureBackNavigation") // Android 13 and later have the callback above.
    @Deprecated("Up to Android 12")
    override fun onBackPressed() {
        val shell = shell ?: return leave()
        if (shell.back.isOurs && start?.isUp != true) shell.gesture.invoked() else leave()
    }

    private var isOnStart = false

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        // One that came down on the mark is not the page's, also once the mark has gone.
        if (event.actionMasked == MotionEvent.ACTION_DOWN) isOnStart = start?.isUp == true
        if (!isOnStart) shell?.touched(event)
        return super.dispatchTouchEvent(event)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        shell?.makeRoom()
    }

    /** As the system does it from Android 12 on: the app goes to the back, and is as it was when it comes to the front. */
    private fun leave() {
        moveTaskToBack(true)
    }

    private companion object {
        /** In milliseconds. */
        const val COVERED = 5_000L
        const val HEARD = 300L
        const val WRITTEN = 1_000L
    }
}
