package app.petalbook.android.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.petalbook.android.AppUpdates
import app.petalbook.android.MainActivity

/** Hears from Android what became of an installation. Nobody else can send it anything. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Made for the first time it also deletes the package that was installed.
        val updates = AppUpdates.of(context) ?: return
        when (intent.action) {
            ANSWER -> updates.heard(intent)
            // The person has pressed "Restart". Android may not let the app come to the front by itself; then it is opened by hand, at the same page.
            Intent.ACTION_MY_PACKAGE_REPLACED -> if (updates.isReplaced) context.startActivity(Intent(context, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    companion object { const val ANSWER = "app.petalbook.android.update.ANSWER" }
}
