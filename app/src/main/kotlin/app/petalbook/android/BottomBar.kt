package app.petalbook.android

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewTreeObserver
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.AnimationUtils
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

/**
 * The bar at the bottom of a narrow window. The web says what it shows (`nav.bar`) and what a press does; the app draws it
 * and reports every press (`nav.select`). It never selects an entry by itself.
 *
 * It floats: a capsule over the page ([BarPlace]), and behind it the page fades into the bar's ground. This view is as wide as the
 * window and holds both, so that they move as one. Only the capsule takes a finger; beside it the page does.
 */
@SuppressLint("ViewConstructor") // Made in code only, never from a layout.
class BottomBar(context: Context, private val entries: List<NavEntry>, private val pressed: (NavEntry) -> Unit) : FrameLayout(context) {
    private val density = resources.displayMetrics.density
    private fun dp(value: Number) = (value.toFloat() * density + 0.5f).toInt()

    private val items = entries.map(::Item)
    private var bar = NavBar()
    private var look = Look(Palette.DEFAULT.light, false)
    private var shown = false
    val isUp get() = shown
    /** Where it is at a time, as it goes with its page, and what goes on moving it. */
    private var path: (Long) -> BarSlide.Look = { BarSlide.HERE }
    private var slide: Runnable? = null
    private var watch: ViewTreeObserver.OnPreDrawListener? = null
    /** Still to be seen, until the keyboard has covered it. */
    private var stands = false

    /** The keyboard lies over it: nobody finds it there, a screen reader or a key as little as a finger. */
    var isCovered = false
        set(value) {
            if (field == value) return
            field = value
            reach()
        }

    /** Nobody finds it under the keyboard, nor once it is on its way out. */
    private fun reach() {
        val isOut = isCovered || !shown
        importantForAccessibility = if (isOut) IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS else IMPORTANT_FOR_ACCESSIBILITY_NO
        descendantFocusability = if (isOut) FOCUS_BLOCK_DESCENDANTS else FOCUS_BEFORE_DESCENDANTS
    }

    /** What the page keeps free for it, without what is under the bar. */
    val room = dp(BarPlace.ROOM)
    /** The system's bar, or the strip of a keyboard on the desk. */
    private var under = 0
    private var shade = 0f
    private var sides = Sides.NONE
    private var corners = Corner.NONE to Corner.NONE

    /** Behind the capsule: the page goes over into the ground of the bar. */
    private val fade = object : Drawable() {
        private val paint = Paint()
        override fun draw(canvas: Canvas) {
            val end = (bounds.bottom - under).toFloat()
            val from = end - dp(FADE)
            val color = shaded(look.bar)
            // Clamped: full from the system's bar down.
            paint.shader = LinearGradient(0f, from, 0f, end, color and 0x00FFFFFF, color, Shader.TileMode.CLAMP)
            canvas.drawRect(bounds.left.toFloat(), from, bounds.right.toFloat(), bounds.bottom.toFloat(), paint)
        }
        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(filter: ColorFilter?) = Unit
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    private val capsule = object : LinearLayout(context) {
        /** Beside the round ends is the page. */
        override fun dispatchTouchEvent(event: MotionEvent) =
            (event.actionMasked != MotionEvent.ACTION_DOWN || BarPlace.isOn(event.x, event.y, width, height)) && super.dispatchTouchEvent(event)

        override fun onMeasure(widthSpec: Int, heightSpec: Int) {
            fit(MeasureSpec.getSize(widthSpec))
            super.onMeasure(widthSpec, heightSpec)
        }
    }

    init {
        // The shadow is wider than the capsule.
        clipChildren = false
        background = fade
        capsule.orientation = LinearLayout.HORIZONTAL
        capsule.setPadding(dp(BarPlace.INSIDE), 0, dp(BarPlace.INSIDE), 0)
        capsule.elevation = dp(SHADOW).toFloat()
        // A press between two entries is not the page's.
        capsule.isClickable = true
        capsule.isFocusable = false
        capsule.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        addView(capsule, placeOfCapsule())
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        visibility = INVISIBLE
        items.forEach { capsule.addView(it, LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)) }
        name()
    }

    @SuppressLint("RtlHardcoded") // Counted from the left in every language: the screen's corners and cutouts do not change sides.
    private fun placeOfCapsule() = LayoutParams(0, dp(BarPlace.HEIGHT), Gravity.BOTTOM or Gravity.LEFT)

    /** The names, in the language of the app's words. */
    fun name() {
        val language = context.words.getString(R.string.words_language)
        items.forEach { it.label.text = it.entry.title(language) }
        capsule.requestLayout()
        draw()
    }

    fun set(bar: NavBar) {
        this.bar = bar
        draw()
    }

    fun paint(look: Look) {
        this.look = look
        capsule.background = GradientDrawable().apply { cornerRadius = dp(BarPlace.HEIGHT) / 2f; setColor(look.bar) }
        // Soft: on a light page as light as this, on a dark one there is little to see of it anyway.
        capsule.outlineSpotShadowColor = if (look.dark) 0xFF000000.toInt() else 0xB0000000.toInt()
        fade.invalidateSelf()
        items.forEach { it.tint() }
    }

    /** [sides]: what the system has beside it. [under]: what it has under it. */
    fun keepClear(sides: Sides, under: Int, corners: Pair<Corner, Corner>) {
        this.sides = sides
        this.under = under
        this.corners = corners
        val tall = under + dp(BarPlace.GAP + BarPlace.HEIGHT + OVER)
        if (layoutParams.height != tall) layoutParams = layoutParams.apply { height = tall }
        fade.invalidateSelf()
        stands(width)
    }

    /** The capsule's place in a window of that [width]. */
    private fun stands(width: Int) {
        if (width == 0) return
        val at = BarPlace.across(width, density, sides, under, corners.first, corners.second)
        val place = capsule.layoutParams as LayoutParams
        val bottom = under + dp(BarPlace.GAP)
        if (place.leftMargin == at.first && place.width == at.last - at.first && place.bottomMargin == bottom) return
        place.leftMargin = at.first
        place.width = at.last - at.first
        place.bottomMargin = bottom
        capsule.layoutParams = place
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        stands(MeasureSpec.getSize(widthSpec))
        super.onMeasure(widthSpec, heightSpec)
    }

    /** All names have one size, in which the longest of them stands in its entry. */
    private fun fit(width: Int) {
        val wide = (width - 2 * dp(BarPlace.INSIDE)) / items.size.coerceAtLeast(1) - 2 * dp(BESIDE)
        // As far as the web's own bar lets the system's text size go: five names have to stand beside each other.
        val size = minOf(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12f, resources.displayMetrics), 14 * density)
        val paint = TextPaint().apply { textSize = size; typeface = CHOSEN }
        val fitting = BarPlace.nameSize(size, LEAST * density, items.maxOfOrNull { paint.measureText(it.label.text.toString()) } ?: 0f, wide.toFloat())
        items.forEach { if (it.label.textSize != fitting) it.label.setTextSize(TypedValue.COMPLEX_UNIT_PX, fitting) }
    }

    /** As dark as the page beside it, while another one slides over that. */
    private fun shaded(color: Int): Int {
        fun part(shift: Int) = ((color shr shift and 255) * (1 - shade)).roundToInt() shl shift
        return 0xFF shl 24 or part(16) or part(8) or part(0)
    }

    /** [step]: the page's, for [BarMove.WITH_PAGE]. [isPageNew]: whether the web view has a picture that is not drawn yet. */
    fun show(show: Boolean, move: BarMove, step: PageStep? = null, isPageNew: () -> Boolean = { false }) {
        if (show == shown) return
        shown = show
        reach()
        animate().cancel()
        if (move == BarMove.WITH_PAGE && step != null && ValueAnimator.areAnimatorsEnabled()) return goWith(step, isPageNew)
        settle()
        val away = layoutParams.height.toFloat()
        stands = move == BarMove.UNDER_KEYBOARD && !show
        if (stands) return
        if (move != BarMove.SLIDES) {
            translationY = if (show) 0f else away
            visibility = if (show) VISIBLE else INVISIBLE
            return
        }
        rise()
    }

    /** Over the window's lower edge, in or out. */
    private fun rise() {
        val away = layoutParams.height.toFloat()
        val timing = BarMove.timing(shown, Motion.animates())
        if (timing == null) {
            translationY = if (shown) 0f else away
            visibility = if (shown) VISIBLE else INVISIBLE
            return
        }
        if (shown && visibility != VISIBLE) translationY = away
        visibility = VISIBLE
        animate().translationY(if (shown) 0f else away).setDuration(timing.time).setInterpolator(timing.interpolator()).withEndAction { if (!shown) visibility = INVISIBLE }
    }

    /**
     * It moves only in a frame in which the web view draws a new picture, and so never without the page, however slow that is.
     * Turned round halfway it goes on from where it is, as the page does.
     */
    private fun goWith(step: PageStep, isPageNew: () -> Boolean) {
        val away = BarSlide.away(step.opens, shown)
        val before = if (slide != null) path else { _ -> if (shown) away else BarSlide.HERE }
        val to = if (shown) BarSlide.HERE else away
        var from: BarSlide.Look? = null
        var isOver = false
        leave()
        stands = false
        translationY = 0f
        visibility = VISIBLE
        path = before
        stand(before(AnimationUtils.currentAnimationTimeMillis()))
        val pictured = ViewTreeObserver.OnPreDrawListener {
            val now = AnimationUtils.currentAnimationTimeMillis()
            if (isPageNew()) {
                step.pictured(now)
                val start = from ?: before(step.began).also { from = it }
                path = { BarSlide.at(start, to, it - step.began, step.pace) }
                stand(path(now))
                isOver = now - step.began >= step.pace.time
            }
            true
        }
        val next = object : Runnable {
            override fun run() {
                val now = AnimationUtils.currentAnimationTimeMillis()
                // (A page that draws nothing more does not keep it.)
                if (isOver || now - step.began > step.pace.longest) settle() else postOnAnimation(this)
            }
        }
        slide = next
        watch = pictured
        viewTreeObserver.addOnPreDrawListener(pictured)
        postOnAnimation(next)
    }

    private fun leave() {
        slide?.let(::removeCallbacks)
        watch?.let(viewTreeObserver::removeOnPreDrawListener)
        slide = null
        watch = null
    }

    private fun stand(place: BarSlide.Look) {
        translationX = place.x * width
        clipBounds = if (place.seen == 1f) null else Rect(0, 0, (place.seen * width).roundToInt(), height)
        // Only what is drawn here: the page darkens itself.
        shade = place.shade
        fade.invalidateSelf()
        capsule.foreground = if (shade == 0f) null else GradientDrawable().apply { cornerRadius = dp(BarPlace.HEIGHT) / 2f; setColor((shade * 255).roundToInt() shl 24) }
    }

    /** Whatever page it went with stands, or is no more. */
    fun settle() {
        if (slide == null) return
        leave()
        stand(BarSlide.HERE)
        visibility = if (shown) VISIBLE else INVISIBLE
    }

    /** Where a menu of the entry [id] stands. */
    fun entry(id: String): View? = items.find { it.entry.id == id }

    /** The entry whose menu is open looks pressed for as long. */
    fun holds(id: String?) = items.forEach { it.holds(it.entry.id == id) }

    /** The keyboard has arrived. */
    fun covered() {
        if (!stands) return
        stands = false
        visibility = INVISIBLE
    }

    private fun draw() = items.forEach { it.draw() }

    /** Not to be seen is not to be pressed: a page without the bar lies there. */
    override fun dispatchTouchEvent(event: MotionEvent) = alpha > 0 && shown && super.dispatchTouchEvent(event)

    private inner class Item(val entry: NavEntry) : FrameLayout(context) {
        /** Behind the chosen entry, as wide as that. */
        private val pill = View(context)
        /** Where a press shows: the same shape. */
        private val touch = View(context)
        private val icon = ImageView(context)
        val label = TextView(context)
        private val count = TextView(context)
        /** A new version of the app is ready, and leads on from here. */
        private val dot = View(context)
        private var isActive = false
        private var isHeld = false
        private var isDotted = false
        private var progress = 0f
        private var growth: ValueAnimator? = null

        init {
            icon.scaleType = ImageView.ScaleType.FIT_CENTER
            label.maxLines = 1
            label.ellipsize = TextUtils.TruncateAt.END
            label.gravity = Gravity.CENTER
            label.includeFontPadding = false
            count.setTextSize(TypedValue.COMPLEX_UNIT_PX, 10 * density)
            count.gravity = Gravity.CENTER
            count.includeFontPadding = false
            count.minWidth = dp(16)
            count.setPadding(dp(4), 0, dp(4), 0)
            for (part in listOf(pill, touch)) {
                addView(part, LayoutParams(LayoutParams.MATCH_PARENT, dp(2 * ROUND), Gravity.CENTER_VERTICAL))
                part.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            pill.alpha = 0f
            touch.isDuplicateParentStateEnabled = true
            addView(icon, LayoutParams(dp(24), dp(24), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(10) })
            addView(label, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.TOP).apply { topMargin = dp(36); leftMargin = dp(BESIDE); rightMargin = dp(BESIDE) })
            // Its left edge a little right of the icon's middle, however wide the number is.
            addView(count, LayoutParams(LayoutParams.WRAP_CONTENT, dp(16), Gravity.TOP or Gravity.START).apply { topMargin = dp(6) })
            addView(dot, LayoutParams(dp(DOT + 2 * RING), dp(DOT + 2 * RING), Gravity.TOP or Gravity.START).apply { topMargin = dp(6 - RING) })
            dot.alpha = 0f
            for (part in listOf(icon, label, count, dot)) part.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            isFocusable = true
            // The pill's shape shows it.
            defaultFocusHighlightEnabled = false
            tag = entry.id
            setOnClickListener { pressed(entry) }
        }

        override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
            super.onLayout(changed, left, top, right, bottom)
            count.offsetLeftAndRight(width / 2 + dp(3) - count.left)
            dot.offsetLeftAndRight(width / 2 + dp(7 - RING) - dot.left)
        }

        override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(info)
            info.className = "android.widget.Button"
        }

        fun draw() {
            val active = entry.id == bar.active
            val dimmed = entry.id == NEW && !bar.canCreate
            val unread = if (entry.id == "notifications") bar.unread else 0
            icon.setImageResource(iconOf(entry.icon, active))
            label.typeface = if (active) CHOSEN else OTHERS
            // Dimmed, but it still takes a press: the web then says why there is nothing to make here.
            icon.alpha = if (dimmed) 0.4f else 1f
            label.alpha = icon.alpha
            isSelected = active
            if (active != isActive) choose(active)
            stateDescription = if (dimmed) context.words.getString(R.string.not_here) else null
            count.visibility = if (unread > 0) VISIBLE else GONE
            count.text = if (unread > 99) "99+" else unread.toString()
            val isMarked = entry.id == "me" && bar.updateReady
            if (isMarked != isDotted) dots(isMarked)
            contentDescription = when {
                unread > 0 -> context.words.resources.getQuantityString(R.plurals.unread, unread, label.text, unread)
                isMarked -> context.words.getString(R.string.update_ready, label.text)
                else -> label.text
            }
            tint()
        }

        /** The colors alone: on every picture while they go over to others. */
        fun tint() {
            val color = if (entry.id == bar.active) look.onChosen else look.muted
            icon.imageTintList = ColorStateList.valueOf(color)
            label.setTextColor(color)
            pill.background = shape(ROUND, look.chosen)
            count.setTextColor(look.onDanger)
            count.background = shape(8, look.danger)
            dot.background = shape(DOT, look.accent).apply { setStroke(dp(RING), if (entry.id == bar.active) look.chosen else look.bar) }
            touch.background = RippleDrawable(ColorStateList.valueOf(look.pressed(look.onChosen)), if (isHeld) shape(ROUND, look.pressed(look.onChosen)) else null, shape(ROUND, look.onChosen))
        }

        fun holds(held: Boolean) {
            if (held == isHeld) return
            isHeld = held
            draw()
        }

        private fun shape(radius: Int, color: Int) = GradientDrawable().apply { cornerRadius = dp(radius).toFloat(); setColor(color) }

        private fun dots(isDotted: Boolean) {
            this.isDotted = isDotted
            val end = if (isDotted) 1f else 0f
            dot.animate().cancel()
            val timing = Moving.PILL.takes(Motion.animates())
            if (!shown || !isLaidOut || timing == null) dot.alpha = end else dot.animate().alpha(end).setDuration(timing.time).setInterpolator(timing.interpolator())
        }

        private fun choose(active: Boolean) {
            isActive = active
            growth?.cancel()
            val end = if (active) 1f else 0f
            val timing = Moving.PILL.takes(Motion.animates())
            if (!shown || !isLaidOut || timing == null) return grow(end)
            growth = ValueAnimator.ofFloat(progress, end).apply {
                duration = timing.time
                interpolator = timing.interpolator()
                addUpdateListener { grow(it.animatedValue as Float) }
                start()
            }
        }

        private fun grow(progress: Float) {
            this.progress = progress
            pill.alpha = progress
        }
    }

    companion object {
        /** In dp, and the ring around it in the color of what lies under it. */
        private const val DOT = 8
        private const val RING = 2
        /** The entry that opens something over the page, and leads nowhere. */
        const val NEW = "new"
        /** Of the ground of the chosen entry, and half its height. */
        private const val ROUND = 28
        /** Beside a name in its entry. */
        private const val BESIDE = 4
        /** Over the capsule, for its shadow. */
        private const val OVER = 24
        private const val SHADOW = 8
        /** The page begins to go over into the ground so far above the system's bar. */
        private const val FADE = 48
        /** The smallest size of a name. */
        private const val LEAST = 10
        private val CHOSEN = Typeface.create(Typeface.DEFAULT, 600, false)
        private val OTHERS = Typeface.create(Typeface.DEFAULT, 500, false)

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
