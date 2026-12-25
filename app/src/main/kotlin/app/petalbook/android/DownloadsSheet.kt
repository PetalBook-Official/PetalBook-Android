package app.petalbook.android

import android.app.Activity
import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.text.TextUtils
import android.text.format.Formatter
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** The list of downloads, at the lower edge of the window. */
class DownloadsSheet(private val activity: Activity, private val downloads: Downloads, private val ground: Ground, private val open: (Download) -> Unit, private val share: (Download) -> Unit, private val closed: () -> Unit) {
    private val look = Look.of(ground.dark)
    private val dialog = Dialog(activity, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
    private val rows = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val clear = button(R.string.downloads_clear, null) { downloads.forgetEnded() }
    private var shown = emptyList<Row>()

    /** One line of the list. Its views stay while only numbers change, so that a press and a screen reader keep their place. */
    private inner class Row(val id: Int, val state: Download.State) {
        private val name = text(16f, look.text).apply { isSingleLine = true; ellipsize = TextUtils.TruncateAt.MIDDLE }
        private val says = text(14f, look.muted)
        private var one: Download? = null
        val view = LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(64)
            setPadding(dp(16), dp(4), dp(16), dp(4))
            val texts = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; addView(name); addView(says) }
            addView(texts, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = dp(12) })
        }

        fun fill(new: Download) {
            if (one == null) {
                when (state) {
                    Download.State.RUNNING -> view.addView(button(android.R.string.cancel, new.name) { downloads.cancel(id) })
                    Download.State.DONE -> {
                        view.setOnClickListener { one?.let(open) }
                        view.background = RippleDrawable(ColorStateList.valueOf(ripple), null, ColorDrawable(-1))
                        view.addView(button(R.string.share, new.name) { one?.let(share) })
                    }
                    Download.State.FAILED -> if (new.url != null) view.addView(button(R.string.try_again, new.name) { downloads.again(id) })
                }
            }
            one = new
            name.text = new.name
            says.text = words(new)
        }
    }

    init {
        val column = object : LinearLayout(activity) {
            /** With many downloads or large text it ends under the system's bar at the top, and the list scrolls. */
            var under = 0
                set(value) { if (field != value) { field = value; requestLayout() } }
            override fun onMeasure(width: Int, height: Int) = super.onMeasure(width, if (MeasureSpec.getMode(height) == MeasureSpec.UNSPECIFIED) height else MeasureSpec.makeMeasureSpec(maxOf(0, MeasureSpec.getSize(height) - under), MeasureSpec.AT_MOST))
        }.apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(ground.sheet); val r = dp(14).toFloat(); cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f) }
            addView(text(18f, look.text).apply {
                setText(R.string.downloads)
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                isAccessibilityHeading = true
                setPadding(dp(16), 0, dp(16), dp(8))
            })
            addView(ScrollView(activity).apply { addView(rows) }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f).apply { height = WRAP_CONTENT })
            addView(LinearLayout(activity).apply {
                gravity = Gravity.END
                setPadding(dp(16), dp(8), dp(16), 0)
                addView(clear)
                addView(button(R.string.close, null) { dialog.dismiss() }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = dp(12) })
            })
            setOnApplyWindowInsetsListener { view, insets ->
                val types = android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout()
                val own = insets.getInsets(types)
                // A window of this size is not told of the system's bar that it lies on.
                val all = activity.window.decorView.rootWindowInsets?.getInsets(types) ?: own
                view.setPadding(own.left, dp(20), own.right, dp(12) + all.bottom)
                under = all.top
                insets
            }
        }
        dialog.setContentView(column)
        dialog.setCanceledOnTouchOutside(true)
        dialog.setOnDismissListener { closed() }
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(0))
            setGravity(Gravity.BOTTOM)
            // Its ground reaches the window's lower edge, under the system's bar.
            @Suppress("DEPRECATION") setDecorFitsSystemWindows(false)
            attributes = attributes.apply { fitInsetsTypes = 0 }
            isNavigationBarContrastEnforced = false
            if (Build.VERSION.SDK_INT < 35) @Suppress("DEPRECATION") { navigationBarColor = 0 }
            setLayout(minOf(activity.window.decorView.width, dp(560)), WRAP_CONTENT)
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(Card.DIM)
            setTitle(activity.getString(R.string.downloads))
        }
        fill()
        dialog.show()
    }

    fun close() = dialog.dismiss()

    /** The list is another one, or how far one is. */
    fun fill() {
        val list = downloads.list
        if (list.isEmpty()) return dialog.dismiss()
        if (shown.map { it.id to it.state } != list.map { it.id to it.state }) {
            val before = shown.associateBy { it.id to it.state }
            shown = list.map { before[it.id to it.state] ?: Row(it.id, it.state) }
            rows.removeAllViews()
            shown.forEach { rows.addView(it.view) }
        }
        shown.zip(list).forEach { (row, one) -> row.fill(one) }
        clear.visibility = if (list.any { it.state != Download.State.RUNNING }) View.VISIBLE else View.GONE
    }

    private fun words(one: Download): String {
        fun size(bytes: Long) = Formatter.formatShortFileSize(activity, bytes)
        return when (one.state) {
            Download.State.RUNNING -> if (one.size > 0) activity.getString(R.string.download_of, size(one.got), size(one.size)) else size(one.got)
            Download.State.DONE -> size(one.size)
            Download.State.FAILED -> activity.getString(words(one.why))
        }
    }

    private fun dp(value: Int) = activity.dp(value)
    private val ripple get() = look.text and 0x00FFFFFF or 0x1F000000
    private fun text(size: Float, color: Int) = TextView(activity).apply { setTextSize(TypedValue.COMPLEX_UNIT_SP, size); setTextColor(color) }

    private fun button(words: Int, of: String?, act: () -> Unit) = quietButton(activity, ground, words, of, act)

    companion object {
        fun words(why: Download.Why?) = when (why) {
            Download.Why.NETWORK -> R.string.download_network
            Download.Why.SPACE -> R.string.no_space
            Download.Why.SIGNED_OUT -> R.string.download_signed_out
            Download.Why.GONE -> R.string.download_gone
            Download.Why.STOPPED -> R.string.download_stopped
            Download.Why.REFUSED, null -> R.string.download_refused
        }
    }
}
