package app.petalbook.android

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import java.io.File
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Takes in what other apps share, for as long as the app runs, whatever becomes of the window: one share after the other,
 * off the main thread. [SharedBox] keeps it.
 */
class Arrivals private constructor(private val context: Context) {
    private val folder = File(context.noBackupFilesDir, "shared")
    private val box = SharedBox(folder, { StatFs(context.noBackupFilesDir.path).availableBytes }, object : SharedBox.Codec {
        override fun text(map: Map<String, Any?>) = Json.text(map)
        override fun map(text: String) = Json.map(text)
    })
    private val origin = Origin(BuildConfig.ORIGIN)
    private val taking = Executors.newSingleThreadExecutor()
    private val asking = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val untold = Untold()

    init { taking.execute { if (box.clean()) main.post { untold.say(SharedBox.Outcome.Nothing(SharedBox.Why.INTERRUPTED)) } } }

    /** What the window shows of one that is being read. On the main thread. */
    interface Window {
        /** It takes a while. [cancel]: the person presses it. The answer takes the words away. */
        fun reading(cancel: () -> Unit): () -> Unit
        fun read(outcome: SharedBox.Outcome)
    }
    var window by untold::window

    /** Something was added. */
    var added: () -> Unit = {}

    fun take(intent: Intent) {
        val shared = Receiving.read(intent, context.contentResolver, context.packageManager, context.packageName)
        val isCanceled = AtomicBoolean()
        // Asked now: somebody else may be there by the time that those before it are copied.
        val owner = FutureTask { SignIn.ownerOfShared(context, origin) }
        val coming = box.comes { try { owner.get() } catch (_: ExecutionException) { null } }
        asking.execute(owner)
        var isOver = false
        var hide: (() -> Unit)? = null
        if (shared.files.isNotEmpty()) main.postDelayed({ if (!isOver) hide = window?.reading { isCanceled.set(true) } }, SOON)
        taking.execute {
            val outcome = try { box.put(shared, coming, isCanceled::get) } catch (_: RuntimeException) { SharedBox.Outcome.Nothing(SharedBox.Why.UNREADABLE) }
            main.post {
                isOver = true
                hide?.invoke()
                untold.say(outcome)
                if (outcome is SharedBox.Outcome.Kept) added()
            }
        }
    }

    private fun who() = SignIn.whoSeesShared(context, origin)

    /** [done] on the main thread. What cannot be done says [Refusal.failed]. */
    private fun <T> ask(work: () -> T, done: (Result<T>) -> Unit) {
        asking.execute {
            val result = runCatching(work)
            main.post { done(result) }
        }
    }

    /** `share.list` of the page of [place]. */
    fun list(place: Place, done: (Result<List<Map<String, Any?>>>) -> Unit) = ask({ box.list(who(), claims = place == Place.ACCOUNT) }, done)
    fun count(done: (Int) -> Unit) = ask({ box.count(who()) }) { it.onSuccess(done) }
    fun done(id: String, done: (Result<Unit>) -> Unit) = ask({ box.done(id, who()) }, done)
    /** For the web view's threads: `/device/share/{id}/{n}`. */
    fun file(id: String, n: Int) = box.file(id, n, who())
    /** On any thread but the main one: a sign-out that keeps nothing, or an account that was deleted. */
    fun forget(who: Who, until: Long? = null) = box.forget(who, until)

    companion object {
        private const val SOON = 500L

        @SuppressLint("StaticFieldLeak") // The application's context, which is there as long as this.
        private var one: Arrivals? = null
        @Synchronized fun of(context: Context) = one ?: Arrivals(context.applicationContext).also { one = it }
    }
}
