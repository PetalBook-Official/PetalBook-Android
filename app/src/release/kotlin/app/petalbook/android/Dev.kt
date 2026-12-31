package app.petalbook.android

import android.content.Context
import android.content.Intent
import java.net.URL
import java.net.URLConnection

/** A release has none of this. */
object Dev {
    fun prepare(@Suppress("UNUSED_PARAMETER") context: Context, then: () -> Unit) = then()
    fun path(@Suppress("UNUSED_PARAMETER") intent: Intent): String? = null
    fun connect(@Suppress("UNUSED_PARAMETER") context: Context, url: URL): URLConnection = url.openConnection()
    fun addresses(@Suppress("UNUSED_PARAMETER") context: Context): PushAddresses? = null
}
