package app.petalbook.android

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.PixelCopy
import android.view.View
import android.webkit.WebView

/** Takes the pictures of the pages: when a page has come to rest, and at each touch, before it can lead anywhere. */
class Camera(
    private val activity: Activity,
    private val root: View,
    private val pictures: Pictures<Bitmap>,
    private val hasBar: () -> Boolean,
    private val scroll: () -> Int,
    /** The page, while it alone is seen in the window. */
    private val page: () -> WebView?,
) {
    /** The page has come just now, and is still on its way or shows the one before. */
    private var isNew = false
    private var visit = 0L
    /** Until then the page itself is on its way in, or something is on its way out over it. */
    private var clearFrom = 0L
    private var taking = 0
    val isTaking get() = taking > 0
    private val soon = Runnable {
        page()?.postVisualStateCallback(visit, object : WebView.VisualStateCallback() {
            override fun onComplete(id: Long) {
                if (id != visit) return
                isNew = false
                shoot()
            }
        })
    }

    /** [slides]: the page may draw its own way in, and has ended it after that many milliseconds. Null under a picture of ours, where it does not. */
    fun isElsewhere(other: Boolean, slides: Long?) {
        if (other) {
            isNew = true
            visit++
            isClearIn(if (slides != null) slides + LATER else FADES)
        }
        shootLater()
    }

    private fun isClearIn(milliseconds: Long) {
        clearFrom = maxOf(clearFrom, SystemClock.uptimeMillis() + milliseconds)
    }

    fun shootLater() {
        root.removeCallbacks(soon)
        root.postDelayed(soon, maxOf(RESTS, clearFrom - SystemClock.uptimeMillis()))
    }

    /** What lay over the page was closed, and still fades. */
    fun layerGoes() {
        isClearIn(FADES)
        shootLater()
    }

    fun shoot() {
        if (isNew || SystemClock.uptimeMillis() < clearFrom) return
        val view = page() ?: return
        val surface = activity.window.peekDecorView()?.takeIf { it.isAttachedToWindow && it.isHardwareAccelerated } ?: return
        val ticket = pictures.ask(scroll(), Pictures.Size(root.width, root.height), hasBar()) ?: return
        val at = IntArray(2).also(root::getLocationInWindow)
        val image = Bitmap.createBitmap(maxOf(1, root.width / PART), maxOf(1, root.height / PART), Bitmap.Config.ARGB_8888)
        try {
            PixelCopy.request(activity.window, Rect(at[0], at[1], at[0] + root.width, at[1] + root.height), image, { result ->
                root.post {
                    taking--
                    if (result == PixelCopy.SUCCESS && page() === view) pictures.take(ticket, image)
                }
            }, worker)
            taking++
        } catch (_: IllegalArgumentException) {
            // The window has no surface (yet, or any more).
        }
    }

    companion object {
        /** Of the window's width and height: a picture is seen for a moment, and takes a quarter of the memory. */
        private const val PART = 2
        /** What the end of a slide may take to be seen. */
        private const val LATER = 10L
        /** What fades out over the page is gone. */
        private const val FADES = 350L
        private const val RESTS = 50L
        // One for the app: a thread for each window would stay when that is made anew.
        private val worker by lazy { Handler(HandlerThread("pictures").apply { start() }.looper) }
    }
}
