package app.petalbook.android

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The bar at the bottom of a narrow window. The web says what it shows (`nav.bar`) and what a press does; the app draws it
 * and reports every press (`nav.select`). It never selects an entry by itself.
 */
@SuppressLint("ViewConstructor") // Made in code only, never from a layout.
class BottomBar(context: Context, private val entries: List<NavEntry>, private val pressed: (NavEntry) -> Unit) : LinearLayout(context) {
    private val density = resources.displayMetrics.density
    private fun dp(value: Number) = (value.toFloat() * density + 0.5f).toInt()

    private val items = entries.map(::Item)
    private val line = Paint()
    private var bar = NavBar()
    private var look = Look.of(false)
    private var shown = false
    val isUp get() = shown

    /** Of the entries, without what is under them. */
    val entriesHeight = dp(HEIGHT)

    init {
        orientation = HORIZONTAL
        // A press between two entries is not the page's.
        isClickable = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setWillNotDraw(false)
        visibility = INVISIBLE
        items.forEach { addView(it, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)) }
        name()
    }

    /** The names are in the language of the system; the page's is the account's. */
    fun name() {
        val language = resources.configuration.locales[0].language
        items.forEach { it.label.text = it.entry.title(language) }
        draw()
    }

    fun set(bar: NavBar) {
        this.bar = bar
        draw()
    }

    fun paint(ground: Ground) {
        look = Look.of(ground.dark)
        setBackgroundColor(ground.color)
        line.color = look.line
        draw()
    }

    /** What is beside and under the entries belongs to the bar as well: its ground reaches the window's edges. */
    fun keepClear(sides: Sides, under: Int) {
        setPadding(sides.left, 0, sides.right, under)
        val height = entriesHeight + under
        if (layoutParams.height != height) layoutParams = layoutParams.apply { this.height = height }
    }

    fun show(show: Boolean, animated: Boolean) {
        if (show == shown) return
        shown = show
        animate().cancel()
        val away = (entriesHeight + paddingBottom).toFloat()
        if (!animated) {
            translationY = if (show) 0f else away
            visibility = if (show) VISIBLE else INVISIBLE
            return
        }
        if (show && visibility != VISIBLE) translationY = away
        visibility = VISIBLE
        animate().translationY(if (show) 0f else away).setDuration(MOVE).withEndAction { if (!shown) visibility = INVISIBLE }
    }

    private fun draw() {
        items.forEach { it.draw() }
        invalidate()
    }

    /** Not to be seen is not to be pressed: a page without the bar lies there. */
    override fun dispatchTouchEvent(event: MotionEvent) = alpha > 0 && super.dispatchTouchEvent(event)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawRect(0f, 0f, width.toFloat(), maxOf(1f, density / 2), line)
    }

    private inner class Item(val entry: NavEntry) : FrameLayout(context) {
        private val icon = ImageView(context)
        val label = TextView(context)
        private val count = TextView(context)

        init {
            icon.scaleType = ImageView.ScaleType.FIT_CENTER
            // As far as the web's own bar lets the system's text size go: five names have to stand beside each other.
            val metrics = resources.displayMetrics
            label.setTextSize(TypedValue.COMPLEX_UNIT_PX, minOf(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11f, metrics), 14 * density))
            label.maxLines = 1
            label.ellipsize = TextUtils.TruncateAt.END
            label.gravity = Gravity.CENTER
            label.includeFontPadding = false
            count.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10 * density)
            count.setTextColor(0xFFFFFFFF.toInt())
            count.gravity = Gravity.CENTER
            count.includeFontPadding = false
            count.minWidth = dp(16)
            count.setPadding(dp(4), 0, dp(4), 0)
            addView(icon, LayoutParams(dp(24), dp(24), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(8) })
            addView(label, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.TOP).apply { topMargin = dp(35); leftMargin = dp(2); rightMargin = dp(2) })
            // Its left edge a little right of the icon's middle, however wide the number is.
            addView(count, LayoutParams(LayoutParams.WRAP_CONTENT, dp(16), Gravity.TOP or Gravity.START).apply { topMargin = dp(4) })
            for (part in listOf(icon, label, count)) part.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            isFocusable = true
            tag = entry.id
            setOnClickListener { pressed(entry) }
        }

        override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
            super.onLayout(changed, left, top, right, bottom)
            count.offsetLeftAndRight(width / 2 + dp(3) - count.left)
        }

        override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(info)
            info.className = "android.widget.Button"
        }

        fun draw() {
            val active = entry.id == bar.active && !entry.opensOver
            val dimmed = entry.id == "new" && !bar.canCreate
            val unread = if (entry.id == "notifications") bar.unread else 0
            val color = if (active) look.brand else look.muted
            icon.setImageResource(iconOf(entry.icon, active))
            icon.imageTintList = ColorStateList.valueOf(color)
            label.setTextColor(color)
            // Dimmed, but it still takes a press: the web then says why there is nothing to make here.
            icon.alpha = if (dimmed) 0.4f else 1f
            label.alpha = icon.alpha
            isSelected = active
            stateDescription = if (dimmed) context.getString(R.string.not_here) else null
            count.visibility = if (unread > 0) VISIBLE else GONE
            count.text = if (unread > 99) "99+" else unread.toString()
            count.background = GradientDrawable().apply { cornerRadius = dp(8).toFloat(); setColor(look.count) }
            contentDescription = if (unread > 0) resources.getQuantityString(R.plurals.unread, unread, label.text, unread) else label.text
            background = RippleDrawable(ColorStateList.valueOf(look.brand and 0x00FFFFFF or 0x1F000000), null, null).apply { radius = dp(32) }
        }
    }

    companion object {
        private const val HEIGHT = 56
        private const val MOVE = 250L

        /** The names are those of Google's Material Symbols. */
        private fun iconOf(name: String, filled: Boolean) = when (name) {
            "home" -> if (filled) R.drawable.nav_home_filled else R.drawable.nav_home
            "search" -> R.drawable.nav_search
            "add" -> R.drawable.nav_add
            "notifications" -> if (filled) R.drawable.nav_notifications_filled else R.drawable.nav_notifications
            "account_circle" -> if (filled) R.drawable.nav_account_circle_filled else R.drawable.nav_account_circle
            // A name the app has no picture for: the word stands alone.
            else -> 0
        }
    }
}
