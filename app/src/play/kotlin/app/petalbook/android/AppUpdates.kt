package app.petalbook.android

import android.content.Context
import java.io.File
import kotlin.concurrent.thread

/** From Google Play, which updates it: there is nothing here that could. */
object AppUpdates {
    /** `update.store` opens the app's page there. */
    const val HAS_STORE = true
    private var isTidy = false

    fun of(context: Context): AppUpdate? {
        if (!isTidy) thread(name = "leftover") { tidy(context.noBackupFilesDir) }
        isTidy = true
        return null
    }

    /** The app from the website was here before, and may have left a whole package that nothing uses any more. */
    internal fun tidy(noBackup: File) { File(noBackup, "updates").deleteRecursively() }
}
