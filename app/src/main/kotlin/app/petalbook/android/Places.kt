package app.petalbook.android

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import androidx.webkit.WebViewFeature
import java.util.concurrent.Executors

/** Where the pages are that the window shows: the account's, or those of this device that no account has. Core's docs/design/apps.md §6.8. */
enum class Place {
    ACCOUNT, LOCAL;

    /** As the contract with the page has it. */
    val id get() = name.lowercase()

    companion object {
        fun of(id: Any?) = entries.firstOrNull { it.id == id }
    }
}

/** Which place the app starts in, and whether there is more than the account's. */
class Places(context: Context) {
    private val kept = context.getSharedPreferences("places", Context.MODE_PRIVATE)

    /** The one that was shown last. */
    var last: Place
        get() = if (areThere) Place.of(kept.getString(LAST, null)) ?: Place.ACCOUNT else Place.ACCOUNT
        @SuppressLint("ApplySharedPref", "UseKtx") // The app may be ended the next moment.
        set(value) { kept.edit().putString(LAST, value.id).commit() }

    companion object {
        /** The web view's profile of the local place: its storage, cookies and caches are apart from the account's, which a sign-out clears as a whole. */
        const val PROFILE = "local"
        private const val LAST = "last"

        /**
         * Without the engine there are no pages of this device, and without a storage of their own they are not safe from a sign-out: then the
         * page is told of no other place. Every web view from [WebViewVersion.LOWEST] on has profiles, but for a device that is too small to run its pages in a process of their own.
         */
        val areThere get() = GoEngine.isHere && WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)
    }
}

/** The one engine of the pages of this device, for the whole app and not for each window. */
object LocalPages {
    @SuppressLint("StaticFieldLeak") // The application's context, which is there as long as this.
    private var one: LocalKeeper? = null

    @Synchronized fun of(context: Context): LocalKeeper = one ?: LocalKeeper(
        GoEngine.LocalMaker(context.applicationContext), steps = Executors.newSingleThreadExecutor(), calls = Executors.newCachedThreadPool(),
    ) { what, word -> Log.w(GoEngine.TAG, "$what: $word") }.also { one = it }
}
