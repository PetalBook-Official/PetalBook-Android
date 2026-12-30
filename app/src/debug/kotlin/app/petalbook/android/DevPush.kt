package app.petalbook.android

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlin.concurrent.thread

/** `am broadcast -n app.petalbook.android/.DevPush --es n … --es g … --es s …`: a message, handed to the same place as one from Google. */
class DevPush : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val data = intent.extras?.run { keySet().mapNotNull { name -> getString(name)?.let { name to it } }.toMap() }.orEmpty()
        thread {
            SystemPush.came(context, data)
            pending.finish()
        }
    }
}
