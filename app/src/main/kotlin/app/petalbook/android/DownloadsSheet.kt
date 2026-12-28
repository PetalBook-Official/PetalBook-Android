package app.petalbook.android

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.text.TextUtils
import android.text.format.Formatter
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** The list of downloads, at the lower edge of the window. */
class DownloadsSheet(private val activity: Activity, private val downloads: Downloads, private val look: Look, private val open: (Download) -> Unit, private val share: (Download) -> Unit, private val closed: () -> Unit) {
    private val dialog = Dialog(activity, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
    private val rows = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val clear = button(R.string.downloads_clear, null) { downloads.forgetEnded() }
    private var shown = emptyList<Row>()
    private val moving = mutableSetOf<Animator>()
    /** What the dialog's window holds. While rows move it keeps its height, so that the window is not laid out anew in every frame. */
    private val frame = FrameLayout(activity)

    /** The view of one line, which on its way out takes no finger. */
    private inner class Line : LinearLayout(activity) {
        var isLeaving = false
        override fun dispatchTouchEvent(event: MotionEvent) = !isLeaving && super.dispatchTouchEvent(event)
    }

    /** One line of the list. Its views stay while only numbers change, so that a press and a screen reader keep their place. */
    private inner class Row(val id: Int, val state: Download.State) {
        private val name = text(16f, look.text).apply { isSingleLine = true; ellipsize = TextUtils.TruncateAt.MIDDLE }
        private val says = text(14f, look.muted)
        private var one: Download? = null
        val view = Line().apply {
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
            /** Black under the system's buttons, this high. */
            var strip = 0
                set(value) { if (field != value) { field = value; invalidate() } }
            private val black = Paint().apply { color = 0xFF000000.toInt() }
            override fun dispatchDraw(canvas: Canvas) {
                super.dispatchDraw(canvas)
                if (strip > 0) canvas.drawRect(0f, (height - strip).toFloat(), width.toFloat(), height.toFloat(), black)
            }
            override fun onMeasure(width: Int, height: Int) = super.onMeasure(width, if (MeasureSpec.getMode(height) == MeasureSpec.UNSPECIFIED) height else MeasureSpec.makeMeasureSpec(maxOf(0, MeasureSpec.getSize(height) - under), MeasureSpec.AT_MOST))
        }.apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(look.sheet); val r = dp(14).toFloat(); cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f) }
            addView(text(18f, look.text).apply {
                text = activity.words.getText(R.string.downloads)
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
                // Android 11 draws its three buttons white over a window that dims, whatever the window asks for.
                val buttons = (activity.window.decorView.rootWindowInsets ?: insets).getInsets(android.view.WindowInsets.Type.tappableElement()).bottom
                strip = if (Build.VERSION.SDK_INT < 35 && !look.dark) buttons else 0
                insets
            }
        }
        frame.addView(column, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM))
        dialog.setContentView(frame)
        dialog.setCanceledOnTouchOutside(true)
        dialog.setOnDismissListener {
            moving.toList().forEach(Animator::cancel)
            closed()
        }
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(0))
            setGravity(Gravity.BOTTOM)
            // Its ground reaches the window's lower edge, under the system's bar.
            @Suppress("DEPRECATION") setDecorFitsSystemWindows(false)
            attributes = attributes.apply {
                fitInsetsTypes = 0
                // As a row comes or goes the window is of another height. The system would move all of it to its new place, away from the lower edge.
                if (Build.VERSION.SDK_INT >= 34) setCanPlayMoveAnimation(false)
            }
            // Without this the system lays black under its bar until the list stands.
            addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            isNavigationBarContrastEnforced = false
            if (Build.VERSION.SDK_INT < 35) @Suppress("DEPRECATION") { navigationBarColor = 0 }
            setLayout(minOf(activity.window.decorView.width, dp(560)), WRAP_CONTENT)
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(Card.DIM)
            setTitle(activity.words.getString(R.string.downloads))
            setWindowAnimations(if (Moving.SHEET_COMES.takes(Motion.animates()) != null) R.style.Sheet else R.style.Still)
        }
        fill()
        dialog.show()
        // The system's buttons stand on the sheet itself.
        val dark = WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        if (Build.VERSION.SDK_INT >= 35) dialog.window?.insetsController?.setSystemBarsAppearance(if (look.dark) 0 else dark, dark)
    }

    /** [atOnce]: nothing of it may be seen any more. */
    fun close(atOnce: Boolean = false) {
        if (atOnce) dialog.window?.setWindowAnimations(R.style.Still)
        dialog.dismiss()
    }

    /** The list is another one, or how far one is. */
    fun fill() {
        val list = downloads.list
        if (list.isEmpty()) return dialog.dismiss()
        if (shown.map { it.id to it.state } != list.map { it.id to it.state }) change(list)
        shown.zip(list).forEach { (row, one) -> row.fill(one) }
        clear.visibility = if (list.any { it.state != Download.State.RUNNING }) View.VISIBLE else View.GONE
    }

    /** Only the rows that are others come and go; with them their room. */
    private fun change(list: List<Download>) {
        val change = RowChange.of(shown, list, { it.id to it.state }, { it.id to it.state }) { Row(it.id, it.state) }
        shown = change.rows
        val timing = Moving.ROW.takes(Motion.animates()).takeIf { dialog.isShowing && rows.isLaidOut }
        for ((old, new) in change.replaced) {
            val at = rows.indexOfChild(old.view)
            rows.removeViewAt(at)
            rows.addView(new.view, at)
        }
        for (row in change.gone) if (timing == null) rows.removeView(row.view) else leave(row.view, timing)
        val children = object : AbstractList<View>() {
            override val size get() = rows.childCount
            override fun get(index: Int): View = rows.getChildAt(index)
        }
        RowChange.arrange(children, change.rows.map { it.view }, { (it as Line).isLeaving }, rows::removeView, rows::addView)
        // New rows are filled before their height is asked for.
        shown.zip(list).forEach { (row, one) -> row.fill(one) }
        if (timing != null) change.come.forEach { come(it.view, timing) }
    }

    private fun leave(view: Line, timing: Timing) {
        view.isLeaving = true
        view.isFoundNoLonger()
        keepHeight(0)
        resize(view, view.height, 0, timing) { rows.removeView(view) }
    }

    private fun come(view: Line, timing: Timing) {
        view.measure(View.MeasureSpec.makeMeasureSpec(rows.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED)
        val height = view.measuredHeight
        keepHeight(height)
        resize(view, 0, height, timing) { view.layoutParams = view.layoutParams.apply { this.height = WRAP_CONTENT } }
    }

    /** The window is as high as before, and [more] for what comes, until nothing moves any more. */
    private fun keepHeight(more: Int) {
        frame.minimumHeight = maxOf(frame.height, frame.minimumHeight) + more
    }

    /** From one height to another, and from or to nothing to be seen. */
    private fun resize(view: View, from: Int, to: Int, timing: Timing, end: () -> Unit) {
        fun at(part: Float) {
            view.alpha = if (to == 0) 1 - part else part
            view.layoutParams = view.layoutParams.apply { height = (from + (to - from) * part).toInt() }
        }
        at(0f)
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = timing.time
            interpolator = timing.interpolator()
            addUpdateListener { at(it.animatedValue as Float) }
            addListener(object : AnimatorListenerAdapter() {
                private var isOff = false
                override fun onAnimationCancel(animation: Animator) { isOff = true }
                override fun onAnimationEnd(animation: Animator) {
                    moving.remove(animation)
                    if (isOff) return
                    end()
                    if (moving.isEmpty()) frame.minimumHeight = 0
                }
            })
            moving.add(this)
            start()
        }
    }

    private fun words(one: Download): String {
        fun size(bytes: Long) = Formatter.formatShortFileSize(activity.words, bytes)
        return when (one.state) {
            Download.State.RUNNING -> if (one.size > 0) activity.words.getString(R.string.download_of, size(one.got), size(one.size)) else size(one.got)
            Download.State.DONE -> size(one.size)
            Download.State.FAILED -> activity.words.getString(words(one.why))
        }
    }

    private fun dp(value: Int) = activity.dp(value)
    private val ripple get() = look.pressed()
    private fun text(size: Float, color: Int) = TextView(activity).apply { setTextSize(TypedValue.COMPLEX_UNIT_SP, size); setTextColor(color) }

    private fun button(words: Int, of: String?, act: () -> Unit) = quietButton(activity, look, words, of, act)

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
