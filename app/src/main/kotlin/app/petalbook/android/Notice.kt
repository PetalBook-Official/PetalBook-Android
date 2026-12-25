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
class Notice(context: Context, ground: Ground, title: Int, text: Int, action: Int, act: () -> Unit) : ScrollView(context) {
    /** On its way out: what is under it takes the finger. */
    var isLeaving = false
    override fun dispatchTouchEvent(event: MotionEvent) = !isLeaving && super.dispatchTouchEvent(event)

    private lateinit var button: Button
    private lateinit var mark: ProgressBar
    private var words = 0
    private val spin = Runnable {
        button.setTextColor(0)
        mark.visibility = VISIBLE
    }

    /** What the button asked for is under way: it takes no second press, and soon shows that. */
    fun busy() {
        button.isEnabled = false
        if (Motion.animates()) postDelayed(spin, Motion.PATIENCE) else spin.run()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(spin)
        super.onDetachedFromWindow()
    }

    init {
        val look = Look.of(ground.dark)
        fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()
        fun line(words: Int, size: Float, color: Int) = TextView(context).apply {
            setText(words)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
            setTextColor(color)
            gravity = Gravity.CENTER
        }
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }
        fun add(view: android.view.View, above: Int) = column.addView(view, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(above) })
        add(ImageView(context).apply {
            setImageResource(if (ground.dark) R.drawable.logo_dark else R.drawable.logo_light)
            contentDescription = context.getString(R.string.app_name)
        }, 0)
        add(line(title, 20f, look.text).apply { typeface = android.graphics.Typeface.DEFAULT_BOLD; isAccessibilityHeading = true }, 32)
        add(line(text, 16f, look.muted).apply { maxWidth = dp(400); setLineSpacing(0f, 1.2f) }, 8)
        button = Button(context).apply {
            setText(action)
            isAllCaps = false
            stateListAnimator = null
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTextColor(look.onBrand)
            minHeight = dp(48)
            setPadding(dp(24), dp(8), dp(24), dp(8))
            val shape = GradientDrawable().apply { cornerRadius = dp(10).toFloat(); setColor(look.brand) }
            background = RippleDrawable(ColorStateList.valueOf(look.onBrand and 0x00FFFFFF or 0x33000000), shape, null)
            setOnClickListener { act() }
        }
        mark = ProgressBar(context).apply {
            indeterminateTintList = ColorStateList.valueOf(look.onBrand)
            // Over the button, which has a shadow of its own.
            elevation = dp(2).toFloat()
            outlineProvider = null
            visibility = INVISIBLE
        }
        // The mark stands where the words were, and the button keeps its size.
        add(FrameLayout(context).apply {
            addView(button)
            addView(mark, FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
        }, 24)
        isFillViewport = true
        setBackgroundColor(ground.color)
        addView(column)
        // Turning the phone or a keyboard must not put it under the system's bars.
        setOnApplyWindowInsetsListener { _, insets ->
            val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout())
            setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
    }
}
