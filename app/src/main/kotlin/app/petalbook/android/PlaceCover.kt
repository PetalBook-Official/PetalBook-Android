package app.petalbook.android

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView

/** What lies over the whole window until the page under it has something to show. */
interface Cover {
    val isUp: Boolean
    /** The icons of the system's bars lie on the brand's ground. */
    val isGround: Boolean
    fun pageBegins()
    fun pageIsThere()
}

/** The window as it was in the place that is left. The other one's page opens under it, and then it fades. [changed]: it leaves, or it has gone. */
@SuppressLint("ViewConstructor") // Made in code only, never from a layout.
class PlaceCover(activity: Activity, picture: Bitmap?, look: Look, private val changed: () -> Unit) : FrameLayout(activity), Cover {
    private enum class Step { STANDS, LEAVES, GONE }
    private var step = Step.STANDS
    override val isUp get() = step != Step.GONE
    override val isGround get() = false

    init {
        setBackgroundColor(look.ground)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        // Not stretched where the window has another size by then.
        picture?.let { addView(ImageView(activity).apply { setImageBitmap(it); scaleType = ImageView.ScaleType.MATRIX }) }
        // The page may never say it.
        Ticker(this).after(Start.LONGEST, ::pageIsThere)
    }

    override fun pageBegins() {}

    override fun pageIsThere() {
        if (step != Step.STANDS) return
        step = Step.LEAVES
        val timing = Moving.PLACE.takes(Motion.animates()) ?: return goes()
        animate().alpha(0f).setDuration(timing.time).setInterpolator(timing.interpolator()).withEndAction { post(::goes) }
        // It has no end while nobody sees the window.
        Ticker(this).after(4 * timing.time, ::goes)
        changed()
    }

    private fun goes() {
        if (step == Step.GONE) return
        step = Step.GONE
        (parent as? ViewGroup)?.removeView(this)
        changed()
    }

    // Nothing reaches the page or the bar under it.
    @SuppressLint("ClickableViewAccessibility") // There is nothing to press.
    override fun onTouchEvent(event: MotionEvent) = step == Step.STANDS

    companion object {
        /** [then] gets the window as it is on the screen, or null where there is none to be had. */
        fun photograph(activity: Activity, of: View, then: (Bitmap?) -> Unit) {
            if (of.width == 0 || of.height == 0) return then(null)
            val at = IntArray(2).also(of::getLocationInWindow)
            val image = Bitmap.createBitmap(of.width, of.height, Bitmap.Config.ARGB_8888)
            try {
                PixelCopy.request(activity.window, Rect(at[0], at[1], at[0] + of.width, at[1] + of.height), image, { then(image.takeIf { _ -> it == PixelCopy.SUCCESS }) }, Handler(Looper.getMainLooper()))
            } catch (_: IllegalArgumentException) {
                // The window has no surface now.
                then(null)
            }
        }
    }
}
