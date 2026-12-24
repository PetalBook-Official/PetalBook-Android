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
    /** Until then something is still on its way out over the page. */
    private var clearFrom = 0L
    private val soon = Runnable {
        page()?.postVisualStateCallback(visit, object : WebView.VisualStateCallback() {
            override fun onComplete(id: Long) {
                if (id != visit) return
                isNew = false
                shoot()
            }
        })
    }

    fun isElsewhere(other: Boolean) {
        if (other) {
            isNew = true
            visit++
        }
        shootLater()
    }

    fun shootLater(milliseconds: Long = if (isNew) COMES else RESTS) {
        root.removeCallbacks(soon)
        root.postDelayed(soon, maxOf(milliseconds, clearFrom - SystemClock.uptimeMillis()))
    }

    /** What lay over the page was closed, and still fades. */
    fun layerGoes() {
        clearFrom = SystemClock.uptimeMillis() + FADES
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
                root.post { if (result == PixelCopy.SUCCESS && page() === view) pictures.take(ticket, image) }
            }, worker)
        } catch (_: IllegalArgumentException) {
            // The window has no surface (yet, or any more).
        }
    }

    companion object {
        /** Of the window's width and height: a picture is seen for a moment, and takes a quarter of the memory. */
        private const val PART = 2
        /** A page that slides in stands by then: Core's `web/src/components/ui/slide.ts` ends it after 640 ms at the latest. */
        private const val COMES = 650L
        /** What fades out over the page is gone. */
        private const val FADES = 350L
        private const val RESTS = 50L
        // One for the app: a thread for each window would stay when that is made anew.
        private val worker by lazy { Handler(HandlerThread("pictures").apply { start() }.looper) }
    }
}
