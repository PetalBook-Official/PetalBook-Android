package app.petalbook.android

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/** A short word of the app's own over the page, with something to press, for a few seconds. The next takes the place of the one before. */
class Message(private val activity: Activity, private val root: FrameLayout) {
    /** The notice itself, which on its way out takes no finger. */
    private inner class Words : LinearLayout(activity) {
        var isLeaving = false
        override fun dispatchTouchEvent(event: MotionEvent) = !isLeaving && super.dispatchTouchEvent(event)
    }

    private val notices = Presence(Moving.NOTICE_COMES, Moving.NOTICE_GOES, Motion::animates, object : Presence.Window<Words> {
        override fun comes(view: Words, timing: Timing) {
            view.alpha = 0f
            view.translationY = dp(Motion.SHIFT).toFloat()
            view.animate().alpha(1f).translationY(0f).setDuration(timing.time).setInterpolator(timing.interpolator())
        }
        override fun goes(view: Words, timing: Timing, gone: () -> Unit) {
            view.isLeaving = true
            view.isFoundNoLonger()
            view.animate().alpha(0f).translationY(dp(Motion.SHIFT).toFloat()).setDuration(timing.time).setInterpolator(timing.interpolator()).withEndAction(gone)
        }
        override fun remove(view: Words) {
            view.animate().cancel()
            root.removeView(view)
            painted = {}
        }
    })
    private var clear = Sides.NONE
    private val leave = Runnable(::hide)
    /** Gives the one that is shown its colors. */
    private var painted: (Look) -> Unit = {}
    /** It says the name of something of a person. */
    private var isNamed = false

    fun show(words: Int, name: String, action: Int, look: Look, act: () -> Unit) {
        drop()
        // With large text the words have a row, and the button the next.
        val stands = activity.resources.configuration.fontScale > 1.3f
        val place = place()
        val button = Button(activity).apply {
            text = activity.words.getText(action)
            isAllCaps = false
            stateListAnimator = null
            typeface = Typeface.create(Typeface.DEFAULT, 600, false)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            minWidth = dp(48); minimumWidth = dp(48); minHeight = dp(48); minimumHeight = dp(48)
            setPadding(dp(12), 0, dp(12), 0)
            setOnClickListener { hide(); act() }
        }
        val said = TextView(activity)
        button.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val new = Words().apply {
            orientation = if (stands) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = if (stands) Gravity.END else Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(2), dp(4), dp(2))
            elevation = dp(6).toFloat()
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            // What is under it must not be pressed through it.
            isClickable = true
            addView(said.apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setPadding(0, dp(8), if (stands) dp(12) else 0, if (stands) 0 else dp(8))
                text = fitted(words, name, paint, place.width - dp(if (stands) 32 else 20) - if (stands) 0 else button.measuredWidth, if (stands) 4 else 2)
            }, if (stands) LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT) else LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(button, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        }
        painted = {
            button.setTextColor(it.accent)
            button.background = RippleDrawable(ColorStateList.valueOf(it.pressed()), null, GradientDrawable().apply { cornerRadius = dp(16).toFloat(); setColor(-1) })
            said.setTextColor(it.text)
            // As Core's notices: the ground and the corner of what floats, with a hair line.
            new.background = GradientDrawable().apply { cornerRadius = dp(20).toFloat(); setColor(it.floating); setStroke(maxOf(1, dp(1) / 2), it.line) }
        }
        painted(look)
        isNamed = name.isNotEmpty()
        root.addView(new, place)
        notices.show(new)
        val time = activity.getSystemService(AccessibilityManager::class.java).getRecommendedTimeoutMillis(STAYS, AccessibilityManager.FLAG_CONTENT_TEXT or AccessibilityManager.FLAG_CONTENT_CONTROLS)
        root.postDelayed(leave, time.toLong())
    }

    fun hide() {
        root.removeCallbacks(leave)
        notices.hide()
    }

    /** At once: nothing of it may be seen any more. */
    fun drop() {
        root.removeCallbacks(leave)
        notices.drop()
    }

    /** The one that is shown goes with the web's colors as they change. */
    fun paint(look: Look) = painted(look)

    /** The person is gone. What names nothing of theirs stays: that a sign-in came back too late is said on the sign-in page. */
    fun forget() { if (isNamed) drop() }

    /** What lies at the window's edges: the system's bars, the app's own, the keyboard. */
    fun keepClear(sides: Sides) {
        if (clear == sides) return
        clear = sides
        notices.shown?.layoutParams = place()
    }

    private fun place() = FrameLayout.LayoutParams(minOf(root.width - clear.left - clear.right - dp(32), dp(480)), WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = clear.bottom + dp(12) }

    /** The sentence on so many lines at most. What is too long is the name, which is cut in its middle: how it ends tells what it is. */
    private fun fitted(words: Int, name: String, paint: TextPaint, width: Int, lines: Int): String {
        fun fits(text: String) = StaticLayout.Builder.obtain(text, 0, text.length, paint, maxOf(1, width)).build().lineCount <= lines
        var room = lines * width
        val own = activity.words
        var text = own.getString(words, name)
        while (!fits(text) && room > 0) {
            text = own.getString(words, TextUtils.ellipsize(name, paint, room.toFloat(), TextUtils.TruncateAt.MIDDLE))
            room -= dp(8)
        }
        return text
    }

    private fun dp(value: Int) = activity.dp(value)

    private companion object { const val STAYS = 6_000 }
}
