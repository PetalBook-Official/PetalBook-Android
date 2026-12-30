package app.petalbook.android

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.MimeTypeMap
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask
import java.util.concurrent.atomic.AtomicReference

/**
 * The files the person saves, from the server or made by the page, and the list of them: Core's docs/design/apps.md §7.7.
 * There is one for as long as the app runs, whatever becomes of the window. Everything but the fetching is on the main thread.
 */
class Downloads private constructor(private val context: Context) {
    private val origin = Origin(BuildConfig.ORIGIN)
    private val main = Handler(Looper.getMainLooper())
    private val fetching = Executors.newFixedThreadPool(AT_ONCE)
    private val closing = Executors.newSingleThreadExecutor()
    private val finishing = Executors.newSingleThreadExecutor()
    private val kept = context.getSharedPreferences("downloads", Context.MODE_PRIVATE)
    private val jobs = mutableMapOf<Int, Job>()
    private var last = 0

    private val owned = OwnedDownloads()
    /** Of whomever. */
    private var all by owned::all
    /** Of the person who is there: nothing else is ever shown or spoken of. */
    val list get() = owned.shown

    /** The window that hears of it. */
    var hearer: Any? = null
    /** The list changed. */
    var changed: () -> Unit = {}
    /** One is under way. */
    var begins: (Download) -> Unit = {}
    /** One has ended, by itself. */
    var ended: (Download) -> Unit = {}

    init {
        // A file is published before that is written down, so it may be there although the list says that it was still coming.
        all = Json.list(kept.getString(LIST, null) ?: "[]").orEmpty().mapNotNull {
            @Suppress("UNCHECKED_CAST")
            val one = (it as? Map<String, Any?>)?.let(Download::of) ?: return@mapNotNull null
            if (one.state != Download.State.RUNNING) return@mapNotNull one
            val name = one.file?.let { file -> Saved.name(context.contentResolver, Uri.parse(file)) }
            if (name != null) one.copy(state = Download.State.DONE, name = name) else one.copy(state = Download.State.FAILED, why = Download.Why.STOPPED, file = null)
        }
        last = all.maxOfOrNull { it.id } ?: 0
        Saved.dropUnfinished(context.contentResolver, context.packageName)
        keep()
    }

    /** What is under way of one: whoever ends it first, by publishing or by dropping, has ended it. */
    private inner class Job(val id: Int) {
        private var saved: Saved? = null
        private var isOver = false
        /** The page has given all of it. */
        var isGiven = false
        val closes = AtomicReference<() -> Unit>()

        val isStopped @Synchronized get() = isOver

        @Synchronized fun into(file: Saved): Boolean {
            if (isOver) file.drop() else saved = file
            return !isOver
        }

        @Synchronized fun write(bytes: ByteArray, count: Int) {
            if (isOver) throw IOException("stopped")
            (saved ?: throw IOException("no file")).write(bytes, count)
        }

        /** It may take a while, and somebody may stop it meanwhile. */
        fun settle() = synchronized(this) { saved.takeIf { !isOver } }?.settle()

        /** Null: it was stopped meanwhile. */
        @Synchronized fun publish(): Pair<Uri, String?>? {
            if (isOver) return null
            val file = saved ?: throw IOException("no file")
            val name = file.publish()
            isOver = true
            return file.uri to name
        }

        /** Nothing of it stays. */
        @Synchronized fun stop() {
            if (isOver) return
            isOver = true
            saved?.drop()
            // Not here: it may take a while, and the main thread may not speak to the network.
            closes.get()?.let { close -> closing.execute { close() } }
        }
    }

    /** Fetches [url] of the server's with the person's session, or of the engine of the place that is shown. [wished]: the name the link gives it. */
    fun fetch(url: String, wished: String?) {
        val own = origin.own(url) ?: throw Refusal.denied()
        val path = Uri.parse(own).path ?: "/"
        val isLocal = owned.who?.key == Who.LOCAL
        if (Route.of(path) != Route.Device && (Route.of(path) != Route.Server || isLocal || Elsewhere.isWay(path))) throw Refusal.denied()
        val id = add(Download(++last, FileName.of(null, wished, path), own))
        start(id, own, wished)
    }

    private fun start(id: Int, url: String, wished: String?) {
        val job = Job(id).also { jobs[id] = it }
        fetching.execute {
            try { if (Route.of(Uri.parse(url).path ?: "/") == Route.Device) ofEngine(job, url, wished) else ofServer(job, url, wished) } catch (e: IOException) { fail(job, why(e) ?: Download.Why.NETWORK) } catch (_: RuntimeException) { fail(job, Download.Why.REFUSED) }
        }
    }

    /** In no network, and with nothing of a sign-in. */
    private fun ofEngine(job: Job, url: String, wished: String?) {
        if (job.isStopped) return
        val answer = engine(job.id, url.removePrefix(origin.text)) ?: return fail(job, Download.Why.REFUSED)
        answer.body.use { body ->
            job.closes.set(body::close)
            fun header(name: String) = answer.headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
            receive(job, wished, Received(answer.status, header("Content-Type"), header("Content-Disposition"), header("Content-Length")?.toLongOrNull() ?: -1, url) { body })
        }
    }

    private fun engine(id: Int, path: String): Engine.Answer? {
        val isLocal = FutureTask { if (all.any { it.id == id && it.of == Who.LOCAL }) true else if (owned.mayStart(id)) false else null }
        main.post(isLocal)
        // By whose it is, and not by what is shown now: that may be another place already.
        return when (isLocal.get()) {
            true -> LocalPages.of(context).answer("GET", path, emptyMap(), ofAccount = false)
            false -> SignIn.ofEngine(path)
            null -> null
        }
    }

    private fun ofServer(job: Job, url: String, wished: String?) {
        if (job.isStopped) return
        val connection = Dev.connect(context, URL(url)) as HttpURLConnection
        job.closes.set(connection::disconnect)
        try {
            connection.connectTimeout = PATIENCE
            connection.readTimeout = PATIENCE
            // The session would go along to wherever it leads.
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            // Packed, nobody could say whether all of it came.
            connection.setRequestProperty("Accept-Encoding", "identity")
            connection.setRequestProperty(Client.HEADER, Client.ours.header)
            val cookies = CookieManager.getInstance().getCookie(url)
            // It may have waited for others. After the cookies: who has them is said before they are there.
            val may = FutureTask { owned.mayStart(job.id) }
            main.post(may)
            if (!may.get()) return fail(job, Download.Why.SIGNED_OUT)
            cookies?.let { connection.setRequestProperty("Cookie", it) }
            receive(job, wished, Received(connection.responseCode, connection.contentType, connection.getHeaderField("Content-Disposition"), connection.contentLengthLong, url) { connection.inputStream })
        } finally {
            connection.disconnect()
        }
    }

    /** What the server or the engine answers with. [size]: -1 where it does not say. */
    private class Received(val status: Int, val type: String?, val disposition: String?, val size: Long, val url: String, val body: () -> InputStream)

    private fun receive(job: Job, wished: String?, from: Received) {
        Answer.why(from.status, from.type, from.disposition)?.let { return fail(job, it) }
        val size = from.size
        val name = FileName.of(from.disposition, wished, Uri.parse(from.url).path)
        val type = Answer.type(name, from.type, ::typeOf)
        val file = Saved.make(context.contentResolver, name, type)
        if (!job.into(file)) return
        say(job) { it.copy(name = name, type = type, size = size, file = file.uri.toString()) }
        var got = 0L
        var said = 0L
        from.body().use { body ->
            val piece = ByteArray(64 * 1024)
            while (true) {
                val count = body.read(piece)
                if (count < 0) break
                job.write(piece, count)
                got += count
                val now = System.nanoTime() / 1_000_000
                if (now - said < OFTEN) continue
                said = now
                val sofar = got
                say(job, isWritten = false) { it.copy(got = sofar) }
            }
        }
        if (size >= 0 && got != size) return fail(job, Download.Why.NETWORK)
        finish(job, got)
    }

    private fun finish(job: Job, got: Long) {
        try { job.settle() } catch (e: IOException) { if (job.isStopped) return else throw e }
        val (uri, name) = job.publish() ?: return
        main.post { over(job) { it.copy(state = Download.State.DONE, name = name ?: it.name, file = uri.toString(), size = got, got = got) } }
    }

    private fun fail(job: Job, why: Download.Why) {
        job.stop()
        main.post { over(job) { it.copy(state = Download.State.FAILED, why = why, file = null) } }
    }

    private fun why(e: IOException) = when (e) { is NoSpace -> Download.Why.SPACE; is NotSaved -> Download.Why.REFUSED; else -> null }

    private fun over(job: Job, change: (Download) -> Download) {
        if (jobs[job.id] !== job) return
        jobs -= job.id
        change(job.id, change = change)
        list.firstOrNull { it.id == job.id }?.let(ended)
    }

    /** Of a job that nobody has ended meanwhile. */
    private fun say(job: Job, isWritten: Boolean = true, change: (Download) -> Download) {
        main.post { if (jobs[job.id] === job) change(job.id, isWritten, change) }
    }

    // ---- What the page made itself: it comes in parts, as no other program can read it there

    /** Its number. [size]: as the page says it. */
    fun begin(name: String, type: String, size: Long): Int {
        val clean = FileName.of(null, name, null)
        val known = Answer.type(clean, type, ::typeOf)
        val id = add(Download(++last, clean, type = known, size = size))
        val job = Job(id).also { jobs[id] = it }
        try {
            val file = Saved.make(context.contentResolver, clean, known)
            job.into(file)
            change(id) { it.copy(file = file.uri.toString()) }
        } catch (e: IOException) {
            fail(job, why(e) ?: Download.Why.REFUSED)
            throw Refusal.failed()
        }
        return id
    }

    fun part(id: Int, bytes: ByteArray) {
        val job = ofPage(id)
        try { job.write(bytes, bytes.size) } catch (e: IOException) {
            fail(job, why(e) ?: Download.Why.REFUSED)
            throw Refusal.failed()
        }
        change(id, isWritten = false) { it.copy(got = it.got + bytes.size) }
    }

    fun end(id: Int, isWhole: Boolean) {
        val job = ofPage(id)
        val one = all.first { it.id == id }
        if (!isWhole || one.got != one.size) return fail(job, Download.Why.REFUSED)
        job.isGiven = true
        // The disk may be slow, and this is the main thread.
        finishing.execute { try { finish(job, one.got) } catch (e: IOException) { fail(job, why(e) ?: Download.Why.REFUSED) } }
    }

    private fun ofPage(id: Int) = jobs[id]?.takeIf { !it.isGiven && all.any { one -> one.id == id && one.url == null } } ?: throw Refusal.denied()

    /** The page is gone, and with it what it was still giving. */
    fun pageGone() = all.filter { it.url == null }.forEach { one -> jobs[one.id]?.takeIf { !it.isGiven }?.let { fail(it, Download.Why.STOPPED) } }

    // ---- The list

    fun cancel(id: Int) {
        jobs.remove(id)?.stop()
        forget(id)
    }

    fun again(id: Int) {
        val one = list.firstOrNull { it.id == id && it.state == Download.State.FAILED } ?: return
        val url = one.url ?: return
        change(id) { it.copy(state = Download.State.RUNNING, why = null, got = 0, size = -1, isSeen = false, of = owned.who?.key, user = owned.who?.user) }
        start(id, url, one.name)
    }

    /** From the list alone: the file stays. */
    fun forget(id: Int) = set(all.filter { it.id != id })
    fun forgetEnded() = set(all.filter { it.state == Download.State.RUNNING || it !in list })

    /** The person has looked at the list. */
    fun seen() {
        if (list.any { !it.isSeen && it.state != Download.State.RUNNING }) set(all.map { if (it.state == Download.State.RUNNING || it !in list) it else it.copy(isSeen = true) })
    }

    /** The person has signed out. What is still coming goes, and so does the list; what they saved is theirs and stays. */
    fun clear() {
        owned.clear().forEach { jobs.remove(it.id)?.stop() }
        keep(isSure = true)
        changed()
    }

    /** Who is there now. What is of nobody or of somebody else is hidden, and goes on: they may be back. */
    fun isThere(who: Who?, isHidden: Boolean) {
        owned.isThere(who, isHidden)
        keep()
        changed()
    }

    /** Nothing is shown until the new window hears who is there. What waits or is saved meanwhile is still of whoever it was. */
    fun hide() = isThere(owned.who?.takeIf { it.key != Who.LOCAL }, true)

    /** The pages of this device are shown: what was saved there, and nothing of an account's. */
    fun showLocal() = isThere(Who(Who.LOCAL), false)

    /** It is somebody else for sure: what the ones before were still saving ends, and their list goes. */
    fun dropOthers(now: Who) {
        owned.dropOthers(now).forEach { jobs.remove(it.id)?.stop() }
        keep(isSure = true)
        changed()
    }

    private fun add(one: Download): Int {
        val new = owned.add(one)
        set(all)
        if (new in list) begins(new)
        return one.id
    }

    private fun change(id: Int, isWritten: Boolean = true, change: (Download) -> Download) = set(all.map { if (it.id == id) change(it) else it }, isWritten)

    private fun set(new: List<Download>, isWritten: Boolean = true) {
        all = new
        if (isWritten) keep()
        changed()
    }

    @SuppressLint("ApplySharedPref", "UseKtx") // At a sign-out the app may be ended the next moment.
    private fun keep(isSure: Boolean = false) {
        val edit = kept.edit().putString(LIST, Json.text(all.map(Download::toMap)))
        if (isSure) edit.commit() else edit.apply()
    }

    private fun typeOf(ending: String) = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ending)

    companion object {
        private const val LIST = "list"
        private const val AT_ONCE = 3
        /** As Core's docs/design/apps.md §9.6 has it: so long without a byte. */
        private const val PATIENCE = 30_000
        private const val OFTEN = 250L

        @SuppressLint("StaticFieldLeak") // The application's context, which is there as long as this.
        private var one: Downloads? = null
        fun of(context: Context) = one ?: Downloads(context.applicationContext).also { one = it }
    }
}
