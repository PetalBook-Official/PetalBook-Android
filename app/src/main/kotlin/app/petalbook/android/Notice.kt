package app.petalbook.android

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView

/** A page of the app's own, in place of the interface: only for what the interface cannot say itself. */
@SuppressLint("ViewConstructor") // Made in code only, never from a layout.
class Notice(context: Context, look: Look, title: Int, text: Int, action: Int, act: () -> Unit) : ScrollView(context) {
    /** On its way out: what is under it takes the finger. */
    var isLeaving = false
    override fun dispatchTouchEvent(event: MotionEvent) = !isLeaving && super.dispatchTouchEvent(event)

    /** What the button asked for is under way: it takes no second press, and soon shows that. */
    fun busy() {
        button.isEnabled = false
        if (Motion.animates()) postDelayed(spin, Motion.PATIENCE) else spin.run()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(spin)
        super.onDetachedFromWindow()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()
    private fun line(words: Int, size: Float) = TextView(context).apply {
        text = context.words.getText(words)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        gravity = Gravity.CENTER
    }
    private val logo = ImageView(context).apply { contentDescription = context.words.getString(R.string.app_name) }
    private val head = line(title, 20f).apply { typeface = android.graphics.Typeface.DEFAULT_BOLD; isAccessibilityHeading = true }
    private val words = line(text, 16f).apply { maxWidth = dp(400); setLineSpacing(0f, 1.2f) }
    private val button = Button(context).apply {
        setText(context.words.getText(action))
        isAllCaps = false
        stateListAnimator = null
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        minHeight = dp(48)
        setPadding(dp(24), dp(8), dp(24), dp(8))
        setOnClickListener { act() }
    }
    private val mark = ProgressBar(context).apply {
        // Over the button, which has a shadow of its own.
        elevation = dp(2).toFloat()
        outlineProvider = null
        visibility = INVISIBLE
    }
    private val spin = Runnable {
        button.setTextColor(0)
        mark.visibility = VISIBLE
    }

    init {
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }
        fun add(view: android.view.View, above: Int) = column.addView(view, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(above) })
        add(logo, 0)
        add(head, 32)
        add(words, 8)
        // The mark stands where the words were, and the button keeps its size.
        add(FrameLayout(context).apply {
            addView(button)
            addView(mark, FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
        }, 24)
        isFillViewport = true
        addView(column)
        paint(look)
        // Turning the phone or a keyboard must not put it under the system's bars.
        setOnApplyWindowInsetsListener { _, insets ->
            val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout())
            setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
    }

    /** Also while it stands: the web's colors may change under it. */
    fun paint(look: Look) {
        logo.setImageResource(if (look.dark) R.drawable.logo_dark else R.drawable.logo_light)
        head.setTextColor(look.text)
        words.setTextColor(look.muted)
        // While the mark is in their place the words are not to be seen.
        button.setTextColor(if (mark.visibility == VISIBLE) 0 else look.onAccent)
        mark.indeterminateTintList = ColorStateList.valueOf(look.onAccent)
        val shape = GradientDrawable().apply { cornerRadius = dp(10).toFloat(); setColor(look.accent) }
        button.background = RippleDrawable(ColorStateList.valueOf(look.onAccent and 0x00FFFFFF or 0x33000000), shape, null)
        setBackgroundColor(look.ground)
    }
}
