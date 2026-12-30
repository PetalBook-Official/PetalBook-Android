package app.petalbook.android

import android.content.Context

/** From Google Play, which updates it: there is nothing here that could. */
object AppUpdates {
    /** `update.store` opens the app's page there. */
    const val HAS_STORE = true
    @Suppress("UNUSED_PARAMETER") fun of(context: Context): AppUpdate? = null
}
