package app.petalbook.android.update

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import app.petalbook.android.AppUpdates
import app.petalbook.android.Download
import app.petalbook.android.Downloads
import app.petalbook.android.KeptLook
import app.petalbook.android.Notice
import app.petalbook.android.Places
import app.petalbook.android.R
import app.petalbook.android.Shell
import app.petalbook.android.dp
import app.petalbook.android.words

/** Over the app's window from "Restart to update" until Android puts the new version in its place, or does not. Android may end the app as it is allowed to install: this window comes back then, and goes on. */
class UpdateActivity : Activity(), SystemUpdates.Installing {
    private lateinit var root: FrameLayout
    private val updates by lazy { AppUpdates.of(this) }
    /** Draws what is shown, in the colors of now. */
    private var shown: () -> Unit = {}
    private var isUnderWay = false
    private var hasFailed = false
    private var endsDownloads = false
    /** What Android wants to ask the person. */
    private val question = InFront<Intent> { try { startActivity(it) } catch (_: ActivityNotFoundException) { updates?.gone(this).also { failed(Updates.Problem.FAILED) } } }
    private var onBack: OnBackInvokedCallback? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        root = FrameLayout(this)
        setContentView(root)
        window.isNavigationBarContrastEnforced = false
        window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS }
        if (Build.VERSION.SDK_INT < 35) @Suppress("DEPRECATION") {
            window.setDecorFitsSystemWindows(false)
            window.statusBarColor = 0
            window.navigationBarColor = 0
        }
        show(::working)
    }

    override fun onResume() {
        super.onResume()
        question.resumed()
        val updates = updates ?: return finish()
        updates.isReady { isReady -> if (!isDestroyed && !isFinishing && !isUnderWay && !hasFailed) if (isReady) goOn(updates) else finish() }
    }

    override fun onPause() {
        super.onPause()
        question.paused()
    }

    private fun goOn(updates: SystemUpdates) {
        when {
            !endsDownloads && Downloads.of(this).list.any { it.state == Download.State.RUNNING } -> show { notice(R.string.app_update_downloads_title, R.string.app_update_downloads_text, R.string.app_update_install) {
                endsDownloads = true
                goOn(updates)
            } }
            !updates.isAllowed -> show { notice(R.string.app_update_allow_title, R.string.app_update_allow_text, R.string.app_update_settings, ::openSettings) }
            else -> {
                goes(true)
                show(::working)
                updates.install(this)
            }
        }
    }

    /** Android's page for this one app. What was chosen there is asked as this window is in front again. */
    private fun openSettings() {
        val page = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))
        try { startActivity(page) } catch (_: ActivityNotFoundException) { failed(Updates.Problem.FAILED) }
    }

    override fun asks(question: Intent) {
        this.question.takes(question)
    }

    /** Back is this window's own for as long as an installation is under way. */
    private fun goes(isUnderWay: Boolean) {
        this.isUnderWay = isUnderWay
        if (Build.VERSION.SDK_INT < 33) return
        onBack?.let(onBackInvokedDispatcher::unregisterOnBackInvokedCallback)
        onBack = if (isUnderWay) OnBackInvokedCallback(::back).also { onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, it) } else null
    }

    /** At once, and not as the window goes: until then the package could still be handed over. */
    private fun back() {
        if (updates?.leaves(this) != false) finish()
    }

    @SuppressLint("GestureBackNavigation") // Android 13 and later have the callback above.
    @Deprecated("Up to Android 12")
    override fun onBackPressed() = back()

    override fun failed(why: Updates.Problem?) {
        if (isDestroyed) return
        goes(false)
        // The person has said no, and knows it. The version stays ready.
        if (why == null) return finish()
        hasFailed = true
        show { notice(R.string.app_update_not_installed, SystemUpdates.words(why), R.string.close, ::finish) }
    }

    override fun onDestroy() {
        updates?.gone(this)
        super.onDestroy()
    }

    override fun onConfigurationChanged(configuration: Configuration) {
        super.onConfigurationChanged(configuration)
        shown()
    }

    // ---- What is seen

    private fun show(what: () -> Unit) {
        shown = {
            root.removeAllViews()
            Shell.paint(this, look, null)
            what()
            root.requestApplyInsets()
        }
        shown()
    }

    private val look get() = KeptLook(this, Places(this).last).look

    private fun notice(title: Int, text: Int, action: Int, act: () -> Unit) = root.addView(Notice(this, look, title, text, action, act))

    private fun working() = root.addView(LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        setPadding(dp(24), dp(24), dp(24), dp(24))
        addView(ProgressBar(context).apply { indeterminateTintList = ColorStateList.valueOf(look.accent) }, LinearLayout.LayoutParams(dp(32), dp(32)))
        addView(TextView(context).apply {
            text = context.words.getText(R.string.app_update_working)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTextColor(look.text)
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(16) })
    }, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
}
