package app.petalbook.android

import android.annotation.SuppressLint
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/** What Google brings, with a window or without. It gives a thread for each, and waits some seconds for it. */
@SuppressLint("MissingFirebaseInstanceTokenRefresh") // Of the addresses before these: [onRegistered] hears of each.
class PushService : FirebaseMessagingService() {
    override fun onCreate() {
        super.onCreate()
        // The library wants to be started before a message is looked at.
        if (SystemPush.isBuilt) SystemPush.app(this)
    }

    override fun onMessageReceived(message: RemoteMessage) = SystemPush.came(this, message.data)

    /** Google has another address for this device, or says the one it has: also each time it is asked. */
    override fun onRegistered(id: String) = SystemPush.of(this).registered(id)
}
