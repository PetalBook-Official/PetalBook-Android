package app.petalbook.android

import android.app.Activity
import android.app.UiModeManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.webkit.WebView
import android.widget.FrameLayout
import java.io.IOException

/** The page over the whole window, the bar over the page, and what the two tell each other. */
class Shell(private val activity: Activity, private val root: FrameLayout, private val backChanged: () -> Unit) {
    private val origin = Origin(BuildConfig.ORIGIN)
    private val entries = try {
        NavEntry.read(activity.assets.open("${Carrier.FOLDER}/navEntries.json").bufferedReader().use { Json.list(it.readText()) }.orEmpty())
    } catch (_: IOException) {
        emptyList()
    }
    private val bridge = Bridge(activity, origin, entries, ::answer)
    private val page = WebPage(activity, origin, bridge, ::openOutside, ::show, ::pageFailed)
    private val pageClears = WebViewVersion.tellsBars(WebViewVersion.installed?.versionName)

    /** Keeps free around the web view what that cannot keep free itself. */
    private val holder = FrameLayout(activity)
    private var bottomBar = makeBar()
    private var scale = scaleNow()
    private var notice: Notice? = null

    private var bar = NavBar()
    private var barWasShown = false
    private var system = Sides.NONE
    private var keyboard = 0
    val back = Back()

    private val kept = activity.getSharedPreferences("look", Context.MODE_PRIVATE)
    private var theme = Theme.of(kept.getString("theme", null)) ?: Theme.SYSTEM
    var ground = Ground.before(keptGround(), theme, night())
        private set

    init {
        root.addView(holder, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        addBar()
        paint(ground)
        // The window's insets pass on to the web view as they came, the keyboard's too: it tells the page of them. Only what
        // the app keeps free itself is taken out.
        holder.setOnApplyWindowInsetsListener { _, insets ->
            if (pageClears) insets
            else WindowInsets.Builder(insets).setInsets(BARS, android.graphics.Insets.NONE).setDisplayCutout(null).build()
        }
        root.setOnApplyWindowInsetsListener { _, insets ->
            val bars = insets.getInsets(BARS)
            system = Sides(bars.left, bars.top, bars.right, bars.bottom)
            keyboard = insets.getInsets(WindowInsets.Type.ime()).bottom
            lay(animated = true)
            insets
        }
        root.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft) root.post { lay(animated = false) }
        }
    }

    fun open(state: Bundle?, path: String?) = page.open(state?.getBundle(STATE), path)
    fun save(state: Bundle) = state.putBundle(STATE, Bundle().also(page::save))
    fun close() = page.close()

    /** The app is in front, or no longer. */
    fun seen(seen: Boolean) {
        page.isSeen = seen
    }

    /** The window was turned, split or folded, or the system's look, language or text size changed. The page stays. */
    fun configured() {
        if (scale != scaleNow()) {
            scale = scaleNow()
            root.removeView(bottomBar)
            bottomBar = makeBar()
            addBar()
            bottomBar.set(bar)
        } else bottomBar.name()
        page.sizeText()
        paint(Ground.before(ground, theme, night()))
        if (notice != null) sayFailed()
        lay(animated = false)
    }

    // ---- The page

    private fun show(view: WebView) {
        holder.removeAllViews()
        view.setBackgroundColor(ground.color)
        holder.addView(view, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        root.requestApplyInsets()
        documentStarts()
        lay(animated = false)
    }

    /** What the document before asked for no longer holds; the new one says anew what the bar shows. */
    private fun documentStarts() {
        bar = NavBar()
        barWasShown = false
        bottomBar.set(bar)
        back.documentStarts()
        backChanged()
    }

    private fun pageFailed() {
        holder.removeAllViews()
        documentStarts()
        lay(animated = false)
        sayFailed()
    }

    private fun sayFailed() {
        notice?.let(root::removeView)
        notice = Notice(activity, ground, R.string.failed_title, R.string.failed_text, R.string.try_again) {
            notice?.let(root::removeView)
            notice = null
            page.openAgain()
        }.also(root::addView)
        root.requestApplyInsets()
    }

    private fun openOutside(url: String) {
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: ActivityNotFoundException) {
            // No browser, or no mail app.
        }
    }

    // ---- What the page asks for

    private fun answer(call: Call): Any? {
        when (call) {
            Call.Info -> return mapOf("app" to BuildConfig.VERSION_NAME, "bridge" to 1, "os" to "android", "channel" to if (BuildConfig.DEBUG) "development" else "release")
            Call.Starts -> {
                documentStarts()
                return lay(animated = false, tell = false)
            }
            // For updates of the interface, which there are none of yet.
            Call.Ready -> {}
            is Call.OpenOutside -> if (origin.place(call.url) == Origin.Place.OUTSIDE) openOutside(call.url) else throw Refusal.denied()
            is Call.SetTheme -> choose(call.theme)
            is Call.Painted -> {
                keep(call.ground)
                paint(call.ground)
            }
            is Call.BackState -> {
                back.said(call.canGoBack)
                backChanged()
            }
            is Call.Bar -> {
                val first = !barWasShown
                bar = call.bar
                if (bar.visible) barWasShown = true
                bottomBar.set(bar)
                lay(animated = !first)
            }
        }
        return null
    }

    // ---- The edges and the bar

    private fun makeBar() = BottomBar(activity, entries) { bridge.send("nav.select", mapOf("id" to it.id)) }
    private fun scaleNow() = activity.resources.configuration.run { densityDpi to fontScale }

    private fun addBar() {
        root.addView(bottomBar, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, bottomBar.entriesHeight, android.view.Gravity.BOTTOM))
        bottomBar.paint(ground)
    }

    private fun lay(animated: Boolean, tell: Boolean = true): Insets {
        val window = Window(root.width, activity.resources.displayMetrics.density, system, keyboard, pageClears)
        val edges = Edges.of(window, bar, bottomBar.entriesHeight, barWasShown)
        edges.padding.run { holder.setPadding(left, top, right, bottom) }
        bottomBar.keepClear(system, edges.underBar)
        bottomBar.show(edges.showsBar && entries.isNotEmpty() && root.width > 0, animated)
        if (tell && root.width > 0) bridge.tell(edges.insets)
        return edges.insets
    }

    // ---- Light and dark

    private fun night() = activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    private fun choose(theme: Theme) {
        this.theme = theme
        kept.edit().putString("theme", theme.name.lowercase()).apply()
        // The system keeps it, so that the start screen has it as well.
        if (Build.VERSION.SDK_INT >= 31) activity.getSystemService(UiModeManager::class.java).setApplicationNightMode(
            when (theme) {
                Theme.LIGHT -> UiModeManager.MODE_NIGHT_NO
                Theme.DARK -> UiModeManager.MODE_NIGHT_YES
                Theme.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
            },
        )
        paint(Ground.before(ground, theme, night()))
    }

    private fun keptGround() = if (kept.contains("color")) Ground(kept.getInt("color", 0), kept.getBoolean("dark", false)) else null
    private fun keep(ground: Ground) = kept.edit().putInt("color", ground.color).putBoolean("dark", ground.dark).apply()

    private fun paint(ground: Ground) {
        this.ground = ground
        paint(activity, ground)
        root.setBackgroundColor(ground.color)
        page.view?.setBackgroundColor(ground.color)
        bottomBar.paint(ground)
    }

    // ---- Back

    /** [leave]: there is nothing to go back to, and back is the system's. */
    fun goBack(leave: () -> Unit) {
        when (back.answer) {
            Back.Answer.SYSTEM -> leave()
            Back.Answer.TELL -> bridge.send("nav.back", emptyMap())
            Back.Answer.ASK -> {
                val view = page.view ?: return leave()
                var open = true
                fun answered(went: Boolean) {
                    if (!open) return
                    open = false
                    if (!went) leave()
                }
                // A page that hangs must not hold the person.
                root.postDelayed({ answered(false) }, ANSWERS)
                view.evaluateJavascript(Back.script(System.currentTimeMillis() + ANSWERS)) { answered(it == "true") }
            }
        }
    }

    companion object {
        private const val STATE = "page"

        /** How long the page has to say whether it went back, in milliseconds. */
        private const val ANSWERS = 1000L
        private val BARS = WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()

        fun paint(activity: Activity, ground: Ground) {
            activity.window.setBackgroundDrawable(ColorDrawable(ground.color))
            val dark = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            activity.window.insetsController?.setSystemBarsAppearance(if (ground.dark) 0 else dark, dark)
        }
    }
}
