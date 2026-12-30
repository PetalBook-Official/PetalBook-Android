package app.petalbook.android.update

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
        val updates = updates ?: return finish()
        updates.isReady { isReady -> if (!isDestroyed && !isFinishing && !isUnderWay && !hasFailed) if (isReady) goOn(updates) else finish() }
    }

    private fun goOn(updates: SystemUpdates) {
        when {
            !endsDownloads && Downloads.of(this).list.any { it.state == Download.State.RUNNING } -> show { notice(R.string.app_update_downloads_title, R.string.app_update_downloads_text, R.string.app_update_install) {
                endsDownloads = true
                goOn(updates)
            } }
            !updates.isAllowed -> show { notice(R.string.app_update_allow_title, R.string.app_update_allow_text, R.string.app_update_settings, ::openSettings) }
            else -> {
                isUnderWay = true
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
        try { startActivity(question) } catch (_: ActivityNotFoundException) { updates?.leave(this).also { failed(Updates.Problem.FAILED) } }
    }

    override fun failed(why: Updates.Problem?) {
        if (isDestroyed) return
        isUnderWay = false
        // The person has said no, and knows it. The version stays ready.
        if (why == null) return finish()
        hasFailed = true
        show { notice(R.string.app_update_not_installed, SystemUpdates.words(why), R.string.close, ::finish) }
    }

    override fun onDestroy() {
        updates?.leave(this)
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
