package app.petalbook.android

import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.hypot

/**
 * A finger that came down on the picture. What is under that may be another thing than it shows, so the page hears nothing of
 * it; but once the page is there the finger goes on in it, from where it is then. It is given over as it moves, never while it
 * rests: so it scrolls, and presses nothing, neither shortly nor long.
 */
class Handover(private val to: View, private val isThere: () -> Boolean) : View.OnTouchListener {
    private var isGiven = false
    /** Where it was when the page was there. NaN: not yet. */
    private var x = Float.NaN
    private var y = 0f

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouch(cover: View, event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            isGiven = false
            x = Float.NaN
            return !isThere()
        }
        if (!isGiven) {
            // The first finger only: the page has to hear of each from its beginning.
            if (event.actionMasked != MotionEvent.ACTION_MOVE || event.pointerCount > 1 || event.getPointerId(0) != 0 || !isThere()) return true
            if (x.isNaN()) {
                x = event.x
                y = event.y
            }
            if (hypot(event.x - x, event.y - y) <= ViewConfiguration.get(cover.context).scaledTouchSlop) return true
            isGiven = true
            give(MotionEvent.obtain(event.eventTime, event.eventTime, MotionEvent.ACTION_DOWN, x, y, event.metaState).apply { source = event.source })
        }
        give(MotionEvent.obtain(event))
        return true
    }

    private fun give(event: MotionEvent) {
        to.dispatchTouchEvent(event)
        event.recycle()
    }
}
