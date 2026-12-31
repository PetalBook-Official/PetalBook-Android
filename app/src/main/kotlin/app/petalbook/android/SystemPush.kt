package app.petalbook.android

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailabilityLight
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.installations.FirebaseInstallations
import com.google.firebase.messaging.FirebaseMessaging
import java.io.IOException
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** Android's and Google's part of the account's notices. */
class SystemPush private constructor(private val context: Context) : PushNotices {
    private val manager = context.getSystemService(NotificationManager::class.java)

    // Not the channels' own: a person who has turned one of them off still gets the others.
    override fun standing() = SystemNotices(context).ofApp()

    private fun channel(group: PushGroup) = if (group == PushGroup.REMINDERS) SystemNotices.CHANNEL else group.id

    /** What a channel is made with stays for good: only its name follows. */
    override fun name() {
        for ((group, name, importance) in listOf(
            Triple(PushGroup.SHARES, R.string.push_shares, NotificationManager.IMPORTANCE_DEFAULT), Triple(PushGroup.ACCOUNT, R.string.push_account, NotificationManager.IMPORTANCE_HIGH),
            Triple(PushGroup.ANNOUNCEMENTS, R.string.push_announcements, NotificationManager.IMPORTANCE_HIGH), Triple(PushGroup.RESULTS, R.string.push_results, NotificationManager.IMPORTANCE_DEFAULT),
        )) manager.createNotificationChannel(SystemNotices.channel(group.id, context.words.getString(name), importance))
        SystemNotices(context).name()
    }

    private fun sentence(group: PushGroup) = context.words.getString(when (group) {
        PushGroup.SHARES -> R.string.push_shares_public
        PushGroup.REMINDERS -> R.string.reminder
        PushGroup.ACCOUNT -> R.string.push_account_public
        PushGroup.ANNOUNCEMENTS -> R.string.push_announcements_public
        PushGroup.RESULTS -> R.string.push_results_public
    })

    override fun post(one: Pushed.Notice, details: Pushed.Details?): Collection<String> {
        name()
        val sentence = one.sentence ?: sentence(one.group)
        val stack = STACK + one.belongs
        val now = System.currentTimeMillis()
        fun notice(title: String) = Notification.Builder(context, channel(one.group)).setSmallIcon(R.drawable.notice).setColor(context.getColor(R.color.start)).setContentTitle(title)
            .setWhen(now).setShowWhen(true).setGroup(stack).setGroupAlertBehavior(Notification.GROUP_ALERT_CHILDREN).apply { if (one.group == PushGroup.REMINDERS) setCategory(Notification.CATEGORY_REMINDER) }
        // A locked screen that is to hide what is private says only the sentence.
        val public = notice(sentence).build()
        manager.notify(START + one.replaces, 0, notice(details?.title ?: sentence).setContentText(details?.body?.ifEmpty { null }).addExtras(Bundle().apply { putString(ID, one.id) })
            .setContentIntent(opens(one.id)).setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(public).build())
        // Two and more of one space lie in one stack, for which Android wants a notice of its own.
        // This one may not be in the list yet.
        if (manager.activeNotifications.none { it.isOurs && it.tag != START + one.replaces && it.notification.group == stack }) return listOf(START + one.replaces)
        manager.notify(stack, 0, notice(sentence(PushGroup.RESULTS)).setGroupSummary(true).setContentIntent(opens(null)).setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(notice(sentence(PushGroup.RESULTS)).setGroupSummary(true).build()).build())
        return listOf(START + one.replaces, stack)
    }

    private fun opens(id: String?) = PendingIntent.getActivity(context, 0, Intent().setClassName(context, NAME).setAction(Intent.ACTION_VIEW).setIdentifier(id.orEmpty()).putExtra(ID, id)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private val android.service.notification.StatusBarNotification.isOurs get() = tag?.startsWith(START) == true

    override fun shown() = manager.activeNotifications.filter { it.isOurs }.map { PushNotices.Shown(it.tag, it.notification.extras.getString(ID), it.postTime) }

    override fun remove(tags: Collection<String>) {
        tags.forEach { manager.cancel(it, 0) }
        val all = manager.activeNotifications
        // What has just been taken away may still be in the list, and a stack of nothing is to go too.
        val stacks = all.filter { it.isOurs && it.tag !in tags }.map { it.notification.group }.toSet()
        all.mapNotNull { it.tag }.filter { it.startsWith(STACK) && it !in stacks }.forEach { manager.cancel(it, 0) }
    }

    /** By Google's library, which is asked nothing before. */
    private class Google(private val context: Context) : PushAddresses {
        override val isPossible get() = isBuilt && GoogleApiAvailabilityLight.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS

        /** Without its ids, as where a build without them was put over one with them, the library cannot be started. */
        private fun library() = if (isBuilt) app(context) else throw IOException("no ids")

        override fun get(): String {
            val app = library()
            waits(app.get(FirebaseMessaging::class.java).register())
            return waits(FirebaseInstallations.getInstance(app).id)
        }

        override fun giveUp() {
            val app = library()
            waits(app.get(FirebaseMessaging::class.java).unregister())
            waits(FirebaseInstallations.getInstance(app).delete())
        }

        private fun <T> waits(task: Task<T>): T = try { Tasks.await(task, PATIENCE, TimeUnit.SECONDS) }
        catch (_: ExecutionException) { throw IOException("Google refused") }
        catch (_: TimeoutException) { throw IOException("Google does not answer") }
        catch (_: InterruptedException) { throw IOException("ended") }
    }

    /** Under a key of the keystore's, which goes too: what lies on the disk is then of no use to anybody. */
    private class Kept(private val file: SealedFile) : PushStore {
        override fun read() = try { file.read()?.let(PushKeys::of) } catch (_: IOException) { null } catch (_: Sealed.Useless) { null }
        override fun write(keys: PushKeys) {
            file.destroy()
            file.write(keys.bytes())
        }
        override fun destroy() = file.destroy()
    }

    companion object {
        private const val START = "push."
        private const val STACK = "stack."
        private const val ID = "notice"
        private const val PATIENCE = 30L
        /** An `activity-alias` that no other app can start. */
        private const val NAME = "app.petalbook.android.FromNotice"

        /** The build was given a project of Google's. */
        val isBuilt get() = BuildConfig.FIREBASE_APP.isNotEmpty()

        /** The library, once it is needed. It is not started with the app. */
        fun app(context: Context): FirebaseApp = FirebaseApp.getApps(context).firstOrNull() ?: FirebaseApp.initializeApp(context,
            FirebaseOptions.Builder().setApplicationId(BuildConfig.FIREBASE_APP).setApiKey(BuildConfig.FIREBASE_KEY).setProjectId(BuildConfig.FIREBASE_PROJECT).setGcmSenderId(BuildConfig.FIREBASE_SENDER).build())

        @SuppressLint("StaticFieldLeak") // The application's context, which is there as long as this.
        private var one: Pushing? = null

        /** The one for the whole app, with a window or without. */
        @Synchronized fun of(context: Context): Pushing = one ?: context.applicationContext.let { context ->
            val origin = Origin(BuildConfig.ORIGIN)
            val prefs = context.getSharedPreferences("push", Context.MODE_PRIVATE)
            val kept = object : Pushing.Kept {
                override var state: Pushing.State
                    get() = Pushing.State(prefs.getString("of", null), prefs.getBoolean("stale", false), prefs.getString("told", null), prefs.getLong("until", 0).takeIf { it != 0L }, prefs.getBoolean("refused", false))
                    @SuppressLint("ApplySharedPref", "UseKtx") // The app may be ended the next moment.
                    set(value) { prefs.edit().putString("of", value.of).putBoolean("stale", value.isStale).putString("told", value.told).putLong("until", value.until ?: 0).putBoolean("refused", value.isRefused).commit() }
            }
            val steps = Executors.newSingleThreadScheduledExecutor()
            Pushing(
                Dev.addresses(context) ?: Google(context), SystemPush(context), Kept(SealedFile(context.noBackupFilesDir, "push", origin.text, KeystoreKeys)), kept,
                people = { SignIn.whoIsPushed(context, origin) }, server = { user, method, body -> SignIn.asksForPush(context, origin, user, method, body) },
                reminds = { if (Places.areThere) SystemNotices.reminders(context).reminds() else null }, leaves = { if (Places.areThere) SystemNotices.reminders(context).look() },
                steps = steps, after = { wait, then -> steps.schedule(then, wait, TimeUnit.MILLISECONDS) }, now = System::currentTimeMillis,
            )
        }.also { one = it }

        /** What Google brought. */
        fun came(context: Context, data: Map<String, String>) = of(context).came(data) { if (Places.areThere) SystemNotices.reminders(context).isSaid(it) }

        /** Where a tapped notice leads. Null: this is none. */
        fun target(intent: Intent) = if (intent.component?.className != NAME) null else Place.ACCOUNT to Pushed.path(intent.getStringExtra(ID))
    }
}
