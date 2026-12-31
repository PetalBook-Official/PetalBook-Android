package app.petalbook.android

import android.app.Activity

/** The app's own updates, in the builds that have them: `AppUpdates` of each says whether, and docs/updates.md how. On the main thread. */
interface AppUpdate {
    /** What the page is told: Core's docs/design/apps.md §7.9. */
    val state: Map<String, Any?>
    /** The window that is there. */
    var window: Window?

    interface Window {
        /** The state is another one. */
        fun changed()
        /** The version that is asked for is on its way, ready, or cannot be had. [action] and [act]: what can be pressed. */
        fun says(words: Int, name: String, action: Int, act: (Activity) -> Unit)
        /** The app is about to be replaced: the page goes, so that all it has is on the disk, and then it goes on. */
        fun ends(then: () -> Unit)
    }

    /** Looks now. [then]: once it is known whether there is one. */
    fun check(then: () -> Unit)
    /** Whatever the connection costs. */
    fun download()
    /** False: there is none that is ready. */
    fun restart(activity: Activity): Boolean
    /** `update.store`: whatever leads to the newest version, from where things stand. */
    fun lead(activity: Activity)
    /** The app is in front, or no longer. */
    fun seen(isSeen: Boolean)
    /** Where the page was as the app was replaced, once. */
    fun cameFrom(): Pair<Place, String>?
    /** Where the page is as the app is replaced. */
    fun goesFrom(place: Place, path: String)
}
