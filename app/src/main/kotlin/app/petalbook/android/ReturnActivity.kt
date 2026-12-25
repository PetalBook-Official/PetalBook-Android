package app.petalbook.android

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/**
 * Where a provider's sign-in comes back to: the server's address `/app/callback/android`, as an App Link. Any app can open this, with
 * anything. So the address is looked at here, before the window hears of it: what no open sign-in has asked for changes nothing,
 * and the browser with the real one stays where it is.
 */
class ReturnActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val address = intent?.takeIf { it.action == Intent.ACTION_VIEW }?.dataString
        if (address != null && waiting?.invoke(address) == true) startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        finish()
    }

    companion object {
        /** Whether an open sign-in has asked for this address. Null: none is open. */
        var waiting: ((String) -> Boolean)? = null
    }
}
