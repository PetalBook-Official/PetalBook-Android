package app.petalbook.android

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle

/**
 * The system's browser over the app, for a sign-in at a provider: an Auth Tab where the person's browser has one, else a
 * Custom Tab. Both are intents with a few extras (developer.chrome.com/docs/android/custom-tabs), so the app needs no library for them.
 */
class Browser(private val activity: Activity) {
    /** False: there is none. */
    fun open(url: String, callback: String): Boolean {
        val back = Uri.parse(callback)
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
        // Never an app that says the server's address is its own, and not ourselves: only one that opens any address.
        val browser = choose() ?: return false
        intent.setPackage(browser.name)
        // This is what makes it a Custom Tab. A browser that has none shows an ordinary page.
        intent.putExtras(Bundle().apply { putBinder(EXTRA_SESSION, null) })
        if (browser.hasAuthTab) intent.putExtra(EXTRA_AUTH_TAB, true).putExtra(EXTRA_HOST, back.host).putExtra(EXTRA_PATH, back.path)
        return try {
            @Suppress("DEPRECATION") activity.startActivityForResult(intent, if (browser.hasAuthTab) AUTH_TAB else TAB)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    fun close() {
        activity.finishActivity(AUTH_TAB)
        activity.finishActivity(TAB)
    }

    /** Whether [request] is of the browser. [then] is given what it says itself: an address, or null where it was closed. */
    fun answered(request: Int, result: Int, data: Intent?, then: (String?) -> Unit): Boolean {
        // A Custom Tab may say that it was closed at once, though the page is only opening: that says nothing.
        if (request == AUTH_TAB) then(if (result == Activity.RESULT_OK) data?.dataString.orEmpty() else if (result == Activity.RESULT_CANCELED) null else "")
        return request == AUTH_TAB || request == TAB
    }

    data class Found(val name: String, val hasTabs: Boolean, val hasAuthTab: Boolean)

    private fun choose(): Found? {
        val manager = activity.packageManager
        val page = Intent(Intent.ACTION_VIEW, Uri.parse("https://")).addCategory(Intent.CATEGORY_BROWSABLE)
        val default = manager.resolveActivity(page, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        val all = manager.queryIntentActivities(page, PackageManager.MATCH_ALL).filter { it.activityInfo.exported }.map { it.activityInfo.packageName }.distinct().map { name ->
            val service = manager.resolveService(Intent(ACTION_SERVICE).setPackage(name), PackageManager.GET_RESOLVED_FILTER)
            Found(name, service != null, service?.filter?.hasCategory(CATEGORY_AUTH_TAB) == true)
        }
        return pick(all, default, activity.packageName)
    }

    companion object {
        /** The person's own browser, whatever it can: they know it. Without one that is set, the first that has tabs, else any. */
        fun pick(all: List<Found>, default: String?, own: String): Found? {
            val others = all.filter { it.name != own }
            return others.firstOrNull { it.name == default } ?: others.firstOrNull { it.hasAuthTab } ?: others.firstOrNull { it.hasTabs } ?: others.firstOrNull()
        }

        private const val AUTH_TAB = 41
        private const val TAB = 42
        // androidx.browser 1.9: CustomTabsIntent, CustomTabsService and AuthTabIntent.
        private const val EXTRA_SESSION = "android.support.customtabs.extra.SESSION"
        private const val ACTION_SERVICE = "android.support.customtabs.action.CustomTabsService"
        private const val CATEGORY_AUTH_TAB = "androidx.browser.auth.category.AuthTab"
        private const val EXTRA_AUTH_TAB = "androidx.browser.auth.extra.LAUNCH_AUTH_TAB"
        private const val EXTRA_HOST = "androidx.browser.auth.extra.HTTPS_REDIRECT_HOST"
        private const val EXTRA_PATH = "androidx.browser.auth.extra.HTTPS_REDIRECT_PATH"
    }
}
