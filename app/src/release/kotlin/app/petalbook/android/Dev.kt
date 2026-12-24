package app.petalbook.android

import android.content.Context
import android.content.Intent

/** A release has none of this. */
object Dev {
    fun prepare(@Suppress("UNUSED_PARAMETER") context: Context, then: () -> Unit) = then()
    fun path(@Suppress("UNUSED_PARAMETER") intent: Intent): String? = null
}
