package app.petalbook.android

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import java.io.File
import java.util.concurrent.Executors

/** Android's own notices, and the alarm that starts the app for them. */
class SystemNotices(private val context: Context) : Notices {
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val kept = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)

    override fun standing() = ofApp().let { if (it == Standing.ON && manager.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) Standing.OFF else it }

    /** Of all notices of the app, whatever is said of one channel. */
    fun ofApp() = Standing.of(
        isAllowed = manager.areNotificationsEnabled(),
        // Before Android 13 there is no question, and notices are on until somebody turns them off.
        isAnswered = Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED || kept.getBoolean(ANSWERED, false),
    )

    override val isAsked get() = kept.getBoolean(ASKED, false)

    /** The question is about to be put: the app does not bring it by itself again, nor for a reminder. */
    @SuppressLint("ApplySharedPref", "UseKtx") // The app may be ended while it stands.
    fun asks() {
        kept.edit().putBoolean(ASKED, true).commit()
    }

    override val isExact get() = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()

    /** In the language the app has now: the channel of before gets the new name. */
    fun name() = manager.createNotificationChannel(channel(CHANNEL, context.words.getString(R.string.reminders), NotificationManager.IMPORTANCE_HIGH))

    override fun post(one: Due) {
        name()
        fun notice(title: String) = Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.notice).setColor(context.getColor(R.color.start)).setContentTitle(title)
            .setCategory(Notification.CATEGORY_REMINDER).setWhen(one.reminder.at).setShowWhen(true)
        val opens = Intent(context, MainActivity::class.java).setAction(OPENS).setIdentifier(one.key).putExtra(KEY, one.key).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        manager.notify(one.key, 0, notice(one.reminder.title)
            .setContentText(one.reminder.body.ifEmpty { null })
            .setContentIntent(PendingIntent.getActivity(context, 0, opens, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .setAutoCancel(true)
            // A locked screen that is to hide what is private says only what it is.
            .setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(notice(context.words.getString(R.string.reminder)).build())
            .build())
    }

    override fun shown() = manager.activeNotifications.mapNotNull { it.tag }.filter { it.startsWith(Due.START) }.toSet()
    override fun remove(key: String) = manager.cancel(key, 0)

    /**
     * Two alarms, of which the first to come takes the other away. At the minute where the app may; one that may not gets a window of ten minutes, and
     * beside it one that also comes while the device sleeps, though later. That one stands beside an exact one too: Android drops those, and
     * says nothing, when the person takes the permission back.
     */
    override fun wake(at: Long?) {
        if (at != null || manager.getNotificationChannel(CHANNEL) != null) name()
        val (first, second) = listOf(1, 2).map { PendingIntent.getBroadcast(context, it, Intent(context, ReminderReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT) }
        alarms.cancel(first)
        alarms.cancel(second)
        if (at == null) return
        if (!setExact(at, first)) alarms.setWindow(AlarmManager.RTC_WAKEUP, at, WINDOW, first)
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, second)
    }

    @SuppressLint("ScheduleExactAlarm", "MissingPermission") // Named only in the builds that keep spaces: src/keeps.
    private fun setExact(at: Long, wakes: PendingIntent): Boolean {
        if (!isExact) return false
        // It may be taken back this very moment.
        return try {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, wakes)
            true
        } catch (_: SecurityException) { false }
    }

    /** The question has gone, with this answer. One that was only wiped away is none: Android would ask again, when the person presses for it. */
    @SuppressLint("ApplySharedPref", "UseKtx") // The app may be ended the next moment.
    fun heard(activity: Activity, results: IntArray) {
        val isAnswer = results.firstOrNull() == PackageManager.PERMISSION_GRANTED || Build.VERSION.SDK_INT >= 33 && activity.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
        if (isAnswer) kept.edit().putBoolean(ANSWERED, true).commit()
    }

    companion object {
        const val CHANNEL = "reminders"

        /** One of the app's. Android puts the person's choice in the place of what an app says of the locked screen (docs/shell.md); it is said all the same, as a channel cannot be changed once it is there. */
        fun channel(id: String, name: String, importance: Int) = NotificationChannel(id, name, importance).apply { lockscreenVisibility = Notification.VISIBILITY_PRIVATE }

        private const val ANSWERED = "answered"
        private const val ASKED = "asked"
        private const val WINDOW = 10 * Due.MINUTE
        private const val OPENS = "app.petalbook.android.REMINDER"
        private const val KEY = "reminder"
        /** Of the question for the permission. */
        const val QUESTION = 7

        /** The system's page for the notices of the app, or for alarms at the minute. Null: this Android has none, as none is needed. */
        fun settings(context: Context, ofTimes: Boolean): Intent? = when {
            !ofTimes -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            Build.VERSION.SDK_INT >= 31 -> Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.fromParts("package", context.packageName, null))
            else -> null
        }

        @SuppressLint("StaticFieldLeak") // The application's context, which is there as long as this.
        private var one: Reminders? = null

        /** The one for the whole app, with a window or without. */
        @Synchronized fun reminders(context: Context): Reminders = one ?: context.applicationContext.let {
            Reminders(File(it.noBackupFilesDir, "reminders"), SystemNotices(it), Executors.newSingleThreadExecutor(), System::currentTimeMillis, { SystemPush.of(it).until }) { SystemPush.of(it).look() }
        }.also { one = it }

        /** Where a tapped notice leads. Another app can start the window too, but knows none of these keys. */
        fun target(context: Context, intent: Intent) = if (intent.action != OPENS || !Places.areThere) null else reminders(context).target(intent.getStringExtra(KEY))
    }
}
