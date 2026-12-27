package app.petalbook.android

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * The alarm has come; or the phone was started, the app updated, the clock, the time zone or the language changed, or alarms at the minute were allowed, after which the
 * alarm is set anew. Whatever it is, what is due is shown. Open to nobody but the system (src/keeps/AndroidManifest.xml), and only in builds that keep spaces.
 */
class ReminderReceiver : BroadcastReceiver() {
    @SuppressLint("UnsafeProtectedBroadcastReceiver") // No other app reaches it, and nothing depends on what the intent says.
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        SystemNotices.reminders(context).look(pending::finish)
    }
}
