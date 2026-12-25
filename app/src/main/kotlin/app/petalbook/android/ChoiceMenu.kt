package app.petalbook.android

import android.animation.Animator
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.annotation.SuppressLint
import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.view.accessibility.AccessibilityNodeInfo
import android.transition.TransitionValues
import android.transition.Visibility
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.roundToInt

/**
 * A menu over an entry of the bar, in the measures of Material 3 and the colors of the bar. The system's own
 * `PopupMenu` has no second line, and its ground and its corners are those of the device and not of the bar beside it.
 *
 * Its window covers the whole of the app's: a press beside the menu only closes it, as with every menu of the system, also one on
 * the entry it came from. It takes the focus, so that back, Escape, the arrow keys and a screen reader are in it.
 */
@SuppressLint("ViewConstructor") // Made in code only, never from a layout.
class ChoiceMenu(private val activity: Activity, private val ground: Ground, private val name: CharSequence, choices: List<MenuChoice>, private val anchor: View, private val bar: View, private val chosen: (MenuChoice) -> Unit, private val closed: () -> Unit) {
    private val look = Look.of(ground.dark)
    /** The icons grow with the words, and the room around both with them. */
    private val growth = MenuPlace.growth(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, LABEL, activity.resources.displayMetrics), dp(LABEL.toInt()).toFloat())
    private val rows = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(8), 0, dp(8)) }
    private val card = ScrollView(activity).apply {
        background = GradientDrawable().apply { cornerRadius = dp(CORNER).toFloat(); setColor(look.bar.ground) }
        clipToOutline = true
        elevation = dp(3).toFloat()
        // Between two lines, and on one that is disabled, a press does nothing.
        isClickable = true
        isFocusable = false
        addView(rows)
    }
    private val area = Area()
    private val window = PopupWindow(area, MATCH_PARENT, MATCH_PARENT, true)

    init {
        val hasPictures = choices.any { iconOf(it.icon) != 0 }
        choices.forEach { rows.addView(row(it, hasPictures), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)) }
        window.apply {
            setBackgroundDrawable(ColorDrawable(0))
            isClippingEnabled = false
            inputMethodMode = PopupWindow.INPUT_METHOD_NOT_NEEDED
            // It grows and goes by itself.
            animationStyle = 0
            setOnDismissListener {
                area.isFoundNoLonger()
                closed()
            }
        }
    }

    /** False: the window is on its way out, and takes none. */
    fun show(): Boolean {
        val decor = activity.window.decorView
        if (activity.isFinishing || decor.windowToken == null) return false
        // For every way of closing it, back and Escape too. While it goes, its window takes neither a finger nor the focus.
        window.exitTransition = Moving.MENU_GOES.takes(Motion.animates())?.let { Goes().setDuration(it.time).setInterpolator(it.interpolator()) }
        window.showAtLocation(decor, Gravity.NO_GRAVITY, 0, 0)
        area.requestFocus()
        return window.isShowing
    }

    fun close() = window.dismiss()

    /** At once, also one that is on its way out: its place or the app's window is no more. */
    fun drop() {
        window.exitTransition = null
        close()
        area.rootView.takeIf { it !== area && it.isAttachedToWindow }?.let(activity.windowManager::removeViewImmediate)
    }

    /** Fades, and draws back toward its entry. */
    private inner class Goes : Visibility() {
        override fun onDisappear(sceneRoot: ViewGroup, view: View, startValues: TransitionValues?, endValues: TransitionValues?): Animator {
            card.animate().cancel()
            return ObjectAnimator.ofPropertyValuesHolder(
                card, PropertyValuesHolder.ofFloat(View.SCALE_X, Motion.MENU_TO), PropertyValuesHolder.ofFloat(View.SCALE_Y, Motion.MENU_TO), PropertyValuesHolder.ofFloat(View.ALPHA, 0f),
            )
        }
    }

    /** [hasPictures]: others in the menu have one, and the words of all begin at the same place. */
    private fun row(choice: MenuChoice, hasPictures: Boolean) = object : LinearLayout(activity) {
        override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(info)
            info.className = "android.widget.Button"
        }
    }.apply {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(56)
        setPadding(dp(16), large(8), dp(24), large(8))
        val picture = iconOf(choice.icon)
        if (hasPictures) addView(ImageView(activity).apply { setImageResource(picture); imageTintList = ColorStateList.valueOf(look.bar.muted) }, LinearLayout.LayoutParams(large(24), large(24)).apply { marginEnd = dp(16) })
        addView(LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            addView(line(choice.label, LABEL, look.text))
            choice.detail?.let { addView(line(it, 13f, look.bar.muted)) }
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        contentDescription = listOfNotNull(choice.label, choice.detail).joinToString(", ")
        for (at in 0 until childCount) getChildAt(at).importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        background = RippleDrawable(ColorStateList.valueOf(look.text and 0x00FFFFFF or 0x1F000000), null, ColorDrawable(-1))
        // The ripple shows it, inside the menu's corners.
        defaultFocusHighlightEnabled = false
        isEnabled = choice.isEnabled
        isFocusable = choice.isEnabled
        if (choice.isEnabled) setOnClickListener { chosen(choice) } else for (at in 0 until childCount) getChildAt(at).alpha = 0.38f
    }

    private fun line(text: String, size: Float, color: Int) = TextView(activity).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        setTextColor(color)
        // With large text a line may need a second one.
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
        textAlignment = View.TEXT_ALIGNMENT_VIEW_START
    }

    /** What lies over the app while the menu is open: finds the place of the menu, and closes it. */
    private inner class Area : FrameLayout(activity) {
        private var isNew = true

        init {
            card.accessibilityPaneTitle = name
            addView(card, LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
            // Without a view that has the focus no key arrives, and on a touch screen a choice cannot have it. The first arrow key
            // passes it on to the first choice, as in the system's lists.
            isFocusable = true
            isFocusableInTouchMode = true
            descendantFocusability = FOCUS_AFTER_DESCENDANTS
            defaultFocusHighlightEnabled = false
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        @SuppressLint("DrawAllocation") // It is laid out when it opens, and not again and again.
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            // Both in the same window's measures: this one need not begin where the app's does.
            val here = IntArray(2).also(::getLocationOnScreen)
            val at = IntArray(2).also(anchor::getLocationOnScreen)
            val insets = activity.window.decorView.rootWindowInsets?.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()) ?: android.graphics.Insets.NONE
            val decor = IntArray(2).also(activity.window.decorView::getLocationOnScreen)
            // Where the entry is when the bar has come to rest.
            val entry = at[0] - here[0] - bar.translationX.roundToInt()
            val top = at[1] - here[1] - bar.translationY.roundToInt()
            val x = decor[0] - here[0]
            val y = decor[1] - here[1]
            val free = Box(x + insets.left, y + insets.top, x + activity.window.decorView.width - insets.right, y + activity.window.decorView.height - insets.bottom)
            val most = minOf(large(WIDEST), maxOf(0, free.right - free.left - 2 * dp(SIDE)))
            card.measure(MeasureSpec.makeMeasureSpec(most, MeasureSpec.AT_MOST), MeasureSpec.UNSPECIFIED)
            val wide = maxOf(card.measuredWidth, minOf(most, dp(NARROWEST)))
            card.measure(MeasureSpec.makeMeasureSpec(wide, MeasureSpec.EXACTLY), MeasureSpec.UNSPECIFIED)
            val place = MenuPlace.over(entry, entry + anchor.width, top, free, wide, card.measuredHeight, dp(GAP), dp(SIDE))
            card.measure(MeasureSpec.makeMeasureSpec(place.right - place.left, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(place.bottom - place.top, MeasureSpec.EXACTLY))
            card.layout(place.left, place.top, place.right, place.bottom)
            if (isNew) grow((entry + anchor.width / 2 - place.left).toFloat())
            isNew = false
        }

        /** Out of the entry, as the web's menus on a phone. */
        private fun grow(from: Float) {
            card.apply { pivotX = from; pivotY = height.toFloat() }
            val timing = Moving.MENU_COMES.takes(Motion.animates()) ?: return
            card.apply { scaleX = Motion.MENU_FROM; scaleY = Motion.MENU_FROM; alpha = 0f }
            card.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(timing.time).setInterpolator(timing.interpolator())
        }

        @SuppressLint("ClickableViewAccessibility") // A screen reader closes it by back; there is nothing to press here.
        override fun onTouchEvent(event: MotionEvent): Boolean {
            // Not as the finger comes down: at the edge that is the beginning of the system's back, which then went to the app and
            // left it. The system takes such a touch away, and back closes the menu.
            if (event.actionMasked == MotionEvent.ACTION_UP) close()
            return true
        }

        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (event.keyCode != KeyEvent.KEYCODE_ESCAPE) return super.dispatchKeyEvent(event)
            if (event.action == KeyEvent.ACTION_UP) close()
            return true
        }
    }

    private fun dp(value: Int) = activity.dp(value)
    private fun large(value: Int) = (dp(value) * growth).roundToInt()

    companion object {
        private const val CORNER = 16
        /** In sp. */
        private const val LABEL = 16f
        private const val NARROWEST = 200
        private const val WIDEST = 320
        /** To the bar, and to the edge of what is free. */
        private const val GAP = 10
        private const val SIDE = 12

        /** The names are those of Google's Material Symbols, as in the bar. One the app has no picture for: the words stand alone. */
        fun iconOf(name: String?) = when (name) {
            "note_add" -> R.drawable.menu_note_add
            "edit_note" -> R.drawable.menu_edit_note
            else -> 0
        }
    }
}
