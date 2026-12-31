package app.petalbook.android

import android.annotation.SuppressLint
import android.content.Context
import app.petalbook.android.update.SystemUpdates
import app.petalbook.android.update.UpdateSource

/** From the website: the app updates itself, and never leads to a store. */
object AppUpdates {
    const val HAS_STORE = false
    /** Null: this build has no address for its updates. */
    private val source = UpdateSource.of(BuildConfig.UPDATES_ADDRESS, BuildConfig.UPDATES_KEYS, BuildConfig.UPDATES_CHANNEL)
    @SuppressLint("StaticFieldLeak") // The application's context, which is there as long as this.
    private var one: SystemUpdates? = null

    @Synchronized fun of(context: Context): SystemUpdates? = source?.let { one ?: SystemUpdates(context.applicationContext, it).also { new -> one = new } }
}
