package app.petalbook.android

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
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

    fun show(words: String, action: Int, ground: Ground, act: () -> Unit) {
        hide()
        // The other way round than the page, so that it stands out from it.
        val look = Look.of(!ground.dark)
        val new = LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(52)
            setPadding(dp(16), dp(2), dp(4), dp(2))
            elevation = dp(6).toFloat()
            background = GradientDrawable().apply { cornerRadius = dp(12).toFloat(); setColor(if (ground.dark) 0xFFF5F5F5.toInt() else 0xFF262626.toInt()) }
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            // What is under it must not be pressed through it.
            isClickable = true
            addView(TextView(activity).apply {
                text = words
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.MIDDLE
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setTextColor(look.text)
                setPadding(0, dp(8), 0, dp(8))
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(Button(activity).apply {
                setText(action)
                isAllCaps = false
                stateListAnimator = null
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setTextColor(look.brand)
                minWidth = dp(48); minimumWidth = dp(48); minHeight = dp(48); minimumHeight = dp(48)
                setPadding(dp(12), 0, dp(12), 0)
                background = RippleDrawable(ColorStateList.valueOf(look.text and 0x00FFFFFF or 0x33000000), null, ColorDrawable(-1))
                setOnClickListener { hide(); act() }
            })
        }
        view = new
        root.addView(new, place())
        val time = activity.getSystemService(AccessibilityManager::class.java).getRecommendedTimeoutMillis(STAYS, AccessibilityManager.FLAG_CONTENT_TEXT or AccessibilityManager.FLAG_CONTENT_CONTROLS)
        root.postDelayed(leave, time.toLong())
    }

    fun hide() {
        root.removeCallbacks(leave)
        view?.let(root::removeView)
        view = null
    }

    /** What lies at the window's edges: the system's bars, the app's own, the keyboard. */
    fun keepClear(sides: Sides) {
        if (clear == sides) return
        clear = sides
        view?.layoutParams = place()
    }

    private fun place() = FrameLayout.LayoutParams(minOf(root.width - clear.left - clear.right - dp(24), dp(480)), WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = clear.bottom + dp(12) }
    private fun dp(value: Int) = (value * activity.resources.displayMetrics.density + 0.5f).toInt()

    private companion object { const val STAYS = 6_000 }
}
