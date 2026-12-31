package app.petalbook.android.update

import android.annotation.SuppressLint
import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import app.petalbook.android.AppUpdate
import app.petalbook.android.BuildConfig
import app.petalbook.android.Call
import app.petalbook.android.Place
import app.petalbook.android.R
import java.io.File
import java.io.IOException
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection

/** The updater with Android around it. One for the whole app, and on the main thread but for what [Updates] does itself. */
class SystemUpdates(private val context: Context, source: UpdateSource) : AppUpdate {
    private val main = Handler(Looper.getMainLooper())
    private val packages = context.packageManager
    private val noted = context.getSharedPreferences("update", Context.MODE_PRIVATE)
    private val device = object : Updates.Device {
        override val system = Build.VERSION.SDK_INT
        override val abis = Build.SUPPORTED_ABIS.toList()
        override fun isMetered() = context.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered
        @Suppress("DEPRECATION") // Android 11 reads who signed a file only if it is asked in the old way too.
        @SuppressLint("PackageManagerGetSignatures") // What is compared are the certificates of signingInfo.
        override fun read(file: File) = packages.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES)?.let(::says)
        override fun now() = System.currentTimeMillis()
        override fun elapsed() = SystemClock.elapsedRealtime()
        override fun changed() { main.post(::stateChanged) }
        override fun log(what: String) { Log.w(TAG, what) }
    }
    @SuppressLint("UsableSpace") // Only what is free: no other app loses its cache for a package that nobody has asked for.
    private val updates = Updates(
        File(context.noBackupFilesDir, "updates"), says(packages.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)), BuildConfig.VERSION_NAME, source.keys, source.channel, device,
        // Of its own: no cookie, and nothing that the app's other requests carry.
        UpdateFetch(source.address, "PetalBook/${BuildConfig.VERSION_NAME} (android; ${Build.SUPPORTED_ABIS.first()})", { context.noBackupFilesDir.usableSpace }) { URL(it).openConnection() as HttpsURLConnection },
        looks = Executors.newSingleThreadExecutor(), loads = Executors.newSingleThreadExecutor(),
    ).also { it.starts() }

    private fun says(info: PackageInfo) = PackageSays(info.packageName, info.longVersionCode, info.signingInfo?.apkContentsSigners.orEmpty().map { UpdateFetch.hex(MessageDigest.getInstance("SHA-256").apply { update(it.toByteArray()) }) }.toSet())

    override val state get() = updates.state.toMap()
    override var window: AppUpdate.Window? = null

    // ---- When it looks: only while the app is in front

    private var isSeen = false
    private val due = Runnable {
        if (updates.due() == 0L) updates.look()
        waits()
    }

    override fun seen(isSeen: Boolean) {
        this.isSeen = isSeen
        if (isSeen) updates.seen()
        waits()
    }

    private fun waits() {
        main.removeCallbacks(due)
        // Not at once after a look that is still under way.
        if (isSeen) main.postDelayed(due, updates.due().coerceAtLeast(SHORTEST))
    }

    private fun stateChanged() {
        waits()
        window?.changed()
        if (wants) leads()
    }

    override fun check(then: () -> Unit) = updates.look { main.post(then) }
    override fun download() = updates.download()

    // ---- `update.store`

    /** Somebody has pressed "Update", and waits to hear what comes of it. */
    private var wants = false
    private var hasLooked = false
    private var isSaid = false

    override fun lead(activity: Activity) {
        if (restart(activity)) return
        wants = true
        isSaid = false
        hasLooked = updates.state.step >= Updates.Step.AVAILABLE
        if (hasLooked) leads() else check {
            hasLooked = true
            leads()
        }
    }

    private fun leads() {
        if (!wants || !hasLooked) return
        val state = updates.state
        fun says(words: Int, action: Int = R.string.close, act: (Activity) -> Unit = {}) = window?.says(words, state.next.orEmpty(), action, act)
        when (state.step) {
            Updates.Step.READY -> {
                wants = false
                // Not by itself: it was pressed a while ago, and the person may be writing.
                says(R.string.app_update_ready, R.string.app_update_install) { restart(it) }
            }
            // Asked for by the press: whatever the connection costs.
            Updates.Step.AVAILABLE -> if (state.problem == null) updates.download() else ends(state)
            Updates.Step.DOWNLOADING -> if (!isSaid) {
                isSaid = true
                updates.download()
                says(R.string.app_update_downloading)
            }
            Updates.Step.NONE -> ends(state)
            Updates.Step.CHECKING -> Unit
        }
    }

    private fun ends(state: Updates.State) {
        wants = false
        window?.says(state.problem?.let(::words) ?: R.string.app_update_latest, "", R.string.close) {}
    }

    // ---- Installing

    /** The window that the installation has: it is there until Android has decided. */
    interface Installing {
        /** Android asks the person. */
        fun asks(question: Intent)
        /** Null: the person has said no. */
        fun failed(why: Updates.Problem?)
    }
    private val handover = Handover<Installing> { try { packages.packageInstaller.abandonSession(it) } catch (_: RuntimeException) {} }

    override fun restart(activity: Activity): Boolean {
        if (updates.state.step != Updates.Step.READY) return false
        activity.startActivity(Intent(activity, UpdateActivity::class.java))
        return true
    }

    /** [then]: whether a version is ready, once what is on the disk was looked at: the app may just have been started. */
    fun isReady(then: (Boolean) -> Unit) = updates.known { main.post { then(updates.state.step == Updates.Step.READY) } }

    /** Whether the person lets this app install any. */
    val isAllowed get() = packages.canRequestPackageInstalls()

    fun install(by: Installing) {
        handover.begins(by)
        val go = { if (handover.isWanted(by)) updates.install({ file, offer -> hands(by, file, offer) }) { why -> main.post { if (handover.isWanted(by)) over(why) } } }
        // First the page: nothing of it may be only in memory as Android ends the app.
        window?.ends(go) ?: go()
    }

    /** The person turns back. False: the package is with Android, which ends the app any moment, and nothing may be typed by then. */
    fun leaves(by: Installing): Boolean {
        val isWanted = handover.isWanted(by)
        return handover.leaves(by).also { if (it && isWanted) forget() }
    }

    /** The window is no more. */
    fun gone(by: Installing) {
        if (!handover.isWanted(by)) return
        handover.gone(by)
        forget()
    }

    /** On the thread of the packages. The person may turn back at any moment until the last line. */
    private fun hands(by: Installing, file: File, offer: Offer) {
        val installer = packages.packageInstaller
        // Of an installation that the app was ended in.
        installer.mySessions.forEach { try { installer.abandonSession(it.sessionId) } catch (_: RuntimeException) {} }
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(offer.size)
            setInstallReason(PackageManager.INSTALL_REASON_USER)
            // The app itself, which the person has allowed to install: no question more. Android still asks where it sees it otherwise.
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = handover.opens(by) { installer.createSession(params) } ?: return
        installer.openSession(id).use { session ->
            try {
                val digest = MessageDigest.getInstance("SHA-512")
                session.openWrite("base.apk", 0, offer.size).use { to ->
                    file.inputStream().use { from ->
                        val piece = ByteArray(256 * 1024)
                        while (true) {
                            val count = from.read(piece)
                            if (count < 0) break
                            if (!handover.isWanted(by)) return session.abandon()
                            digest.update(piece, 0, count)
                            to.write(piece, 0, count)
                        }
                    }
                    session.fsync(to)
                }
                // Of the very bytes that Android has now.
                if (UpdateFetch.hex(digest) != offer.sha512) throw Refused("the package changed as it was handed over")
                // Android writes its answer into it, so it cannot be a fixed one; it goes to this app's receiver alone.
                val answer = PendingIntent.getBroadcast(context, id, Intent(context, UpdateReceiver::class.java).setAction(UpdateReceiver.ANSWER), PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                if (!handover.commits(by) { session.commit(answer.intentSender) }) session.abandon()
            } catch (e: Exception) {
                try { session.abandon() } catch (_: RuntimeException) {}
                // It was taken away under its hands, and nothing is wrong.
                if (!handover.isWanted(by)) return
                throw if (e is RuntimeException) IOException(e) else e
            }
        }
    }

    /** What Android says of the installation. */
    fun heard(answer: Intent) {
        if (!handover.isOf(answer.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1))) return
        val status = answer.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val question: Intent? = if (Build.VERSION.SDK_INT >= 33) answer.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java) else answer.getParcelableExtra(Intent.EXTRA_INTENT)
                val by = handover.asks()
                if (question != null) by?.asks(question)
            }
            // The app is another one by then, and hears nothing more here.
            PackageInstaller.STATUS_SUCCESS -> Unit
            PackageInstaller.STATUS_FAILURE_ABORTED -> over(null)
            else -> {
                Log.w(TAG, "not installed: $status ${answer.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
                val why = if (status == PackageInstaller.STATUS_FAILURE_STORAGE) Updates.Problem.SPACE else Updates.Problem.FAILED
                updates.notInstalled(why)
                over(why)
            }
        }
    }

    private fun over(why: Updates.Problem?) {
        forget()
        handover.ends()?.failed(why)
    }

    // ---- Where the page was

    @SuppressLint("ApplySharedPref", "UseKtx") // The app is ended the next moment.
    override fun goesFrom(place: Place, path: String) {
        noted.edit().putString(PLACE, place.id).putString(PATH, path).putLong(AT, System.currentTimeMillis()).putInt(FROM, BuildConfig.VERSION_CODE).commit()
    }
    private fun forget() = noted.edit().clear().apply()

    /** Android has put a newer version in place of the one that noted where it was, a moment ago. */
    val isReplaced get() = BuildConfig.VERSION_CODE > noted.getInt(FROM, Int.MAX_VALUE) && System.currentTimeMillis() - noted.getLong(AT, 0) in 0..FRESH

    override fun cameFrom(): Pair<Place, String>? {
        val was = if (isReplaced) Place.of(noted.getString(PLACE, null)) to noted.getString(PATH, null)?.takeIf(Call::isAddress) else null
        if (noted.contains(AT)) forget()
        return was?.let { (place, path) -> if (place != null && path != null) place to path else null }
    }

    companion object {
        private const val TAG = "PetalBookUpdates"
        private const val SHORTEST = 5_000L
        /** A start later than this is an ordinary one. */
        private const val FRESH = 10 * 60_000L
        private const val PLACE = "place"
        private const val PATH = "path"
        private const val AT = "at"
        private const val FROM = "from"

        fun words(problem: Updates.Problem) = when (problem) {
            Updates.Problem.OFFLINE -> R.string.app_update_offline
            Updates.Problem.REFUSED -> R.string.app_update_refused
            Updates.Problem.SPACE -> R.string.app_update_space
            Updates.Problem.FAILED -> R.string.app_update_failed
        }
    }
}
