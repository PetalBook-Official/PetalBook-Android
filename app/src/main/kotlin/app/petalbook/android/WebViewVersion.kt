package app.petalbook.android

import android.webkit.WebView

/** The system's web view, which is updated apart from the system. docs/checks.md and Core's docs/design/android-web-view.md have the reasons. */
object WebViewVersion {
    /** 139 is the first where the page notices the keyboard by itself, but it was seen to draw no list markers. */
    const val LOWEST = 140

    /** From here on the page is told of the system's bars; before, only of the camera's cutout. */
    private const val TELLS_BARS = 144

    fun major(version: String?) = version?.substringBefore('.')?.toIntOrNull() ?: 0
    fun isEnough(version: String?) = major(version) >= LOWEST
    fun tellsBars(version: String?) = major(version) >= TELLS_BARS

    /** Null where the system has none, or it is turned off. Does not load it. */
    val installed get() = WebView.getCurrentWebViewPackage()
}
