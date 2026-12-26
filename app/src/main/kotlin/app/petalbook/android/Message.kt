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
    private var view: View? = null
    private var clear = Sides.NONE
    private val leave = Runnable(::hide)
    /** It says the name of something of a person. */
    private var isNamed = false

    fun show(words: Int, name: String, action: Int, ground: Ground, act: () -> Unit) {
        hide()
        val look = Look.of(ground.dark)
        // With large text the words have a row, and the button the next.
        val stands = activity.resources.configuration.fontScale > 1.3f
        val place = place()
        val button = Button(activity).apply {
            setText(action)
            isAllCaps = false
            stateListAnimator = null
            typeface = Typeface.create(Typeface.DEFAULT, 600, false)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(look.brand)
            minWidth = dp(48); minimumWidth = dp(48); minHeight = dp(48); minimumHeight = dp(48)
            setPadding(dp(12), 0, dp(12), 0)
            background = RippleDrawable(ColorStateList.valueOf(look.text and 0x00FFFFFF or 0x1F000000), null, GradientDrawable().apply { cornerRadius = dp(16).toFloat(); setColor(-1) })
            setOnClickListener { hide(); act() }
        }
        button.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val new = LinearLayout(activity).apply {
            orientation = if (stands) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = if (stands) Gravity.END else Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(2), dp(4), dp(2))
            elevation = dp(6).toFloat()
            // As Core's notices: the ground and the corner of what floats, with a hair line.
            background = GradientDrawable().apply { cornerRadius = dp(20).toFloat(); setColor(ground.floating); setStroke(maxOf(1, dp(1) / 2), ground.line) }
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            // What is under it must not be pressed through it.
            isClickable = true
            addView(TextView(activity).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setTextColor(look.text)
                setPadding(0, dp(8), if (stands) dp(12) else 0, if (stands) 0 else dp(8))
                text = fitted(words, name, paint, place.width - dp(if (stands) 32 else 20) - if (stands) 0 else button.measuredWidth, if (stands) 4 else 2)
            }, if (stands) LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT) else LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(button, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        }
        view = new
        isNamed = name.isNotEmpty()
        root.addView(new, place)
        val time = activity.getSystemService(AccessibilityManager::class.java).getRecommendedTimeoutMillis(STAYS, AccessibilityManager.FLAG_CONTENT_TEXT or AccessibilityManager.FLAG_CONTENT_CONTROLS)
        root.postDelayed(leave, time.toLong())
    }

    fun hide() {
        root.removeCallbacks(leave)
        view?.let(root::removeView)
        view = null
    }

    /** The person is gone. What names nothing of theirs stays: that a sign-in came back too late is said on the sign-in page. */
    fun forget() { if (isNamed) hide() }

    /** What lies at the window's edges: the system's bars, the app's own, the keyboard. */
    fun keepClear(sides: Sides) {
        if (clear == sides) return
        clear = sides
        view?.layoutParams = place()
    }

    private fun place() = FrameLayout.LayoutParams(minOf(root.width - clear.left - clear.right - dp(32), dp(480)), WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = clear.bottom + dp(12) }

    /** The sentence on so many lines at most. What is too long is the name, which is cut in its middle: how it ends tells what it is. */
    private fun fitted(words: Int, name: String, paint: TextPaint, width: Int, lines: Int): String {
        fun fits(text: String) = StaticLayout.Builder.obtain(text, 0, text.length, paint, maxOf(1, width)).build().lineCount <= lines
        var room = lines * width
        var text = activity.getString(words, name)
        while (!fits(text) && room > 0) {
            text = activity.getString(words, TextUtils.ellipsize(name, paint, room.toFloat(), TextUtils.TruncateAt.MIDDLE))
            room -= dp(8)
        }
        return text
    }

    private fun dp(value: Int) = activity.dp(value)

    private companion object { const val STAYS = 6_000 }
}
