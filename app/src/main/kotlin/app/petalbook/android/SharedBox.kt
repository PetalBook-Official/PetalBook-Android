package app.petalbook.android

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * What another app shared, until the page says that it is done with it: Core's docs/design/apps.md §7.11. A folder for each
 * item, which gets its name by one rename once all in it is on the disk: what is listed is whole, however the app was ended.
 * It may be the only copy, so nothing here expires. Every call may take a while: none on the main thread.
 */
class SharedBox(private val folder: File, private val free: () -> Long, private val codec: Codec, private val limits: Limits = Limits(), private val now: () -> Long = System::currentTimeMillis) {
    /** JSON, which the tests of a computer do not have. */
    interface Codec {
        fun text(map: Map<String, Any?>): String
        fun map(text: String): Map<String, Any?>?
    }

    /** As Core's contract has them. [stall] and [whole], in milliseconds: so long without a byte, and for one item. */
    data class Limits(
        val files: Int = 20, val file: Long = 100L shl 20, val item: Long = 250L shl 20, val all: Long = 500L shl 20, val items: Int = 50,
        val freeAfter: Long = 64L shl 20, val stall: Long = 30_000, val whole: Long = 10 * 60_000,
    )

    /** One file of theirs. [fallback]: a name where it is not opened. */
    interface Source {
        val fallback: String?
        /** May wait for the other app for ever. */
        fun open(): Given
    }

    /** What the other app gives. [length]: how long the opened stream is said to be, if at all: less than that is cut off. [check]: throws where it broke off. */
    class Given(val name: String?, val type: String?, val length: Long?, val stream: InputStream, val check: () -> Unit = {}, val close: () -> Unit = { stream.close() })

    /** [isTooLong]: there was a text that is, and it is not in [text] or [html]. */
    data class Shared(val text: String? = null, val html: String? = null, val title: String? = null, val files: List<Source> = emptyList(), val isTooLong: Boolean = false)

    enum class Why {
        EMPTY, UNREADABLE, TOO_LARGE, TOO_MANY, TEXT_TOO_LONG, DEVICE_FULL, OUTBOX_FULL,
        /** The app was ended while it was copied, or whose it is signed out and gave up all of theirs. */
        INTERRUPTED,
    }

    sealed interface Outcome {
        /** [isTooLong]: all but the text. */
        data class Kept(val id: String, val isTooLong: Boolean = false) : Outcome
        /** Nothing is there. [name]: of the file that [why] is about. */
        data class Nothing(val why: Why, val name: String? = null) : Outcome
        data object Canceled : Outcome
    }

    private class Refused(val name: String, val why: Why)
    private class Kept(val n: Int, val name: String, val type: String, val size: Long)
    private class Stopped(val outcome: Outcome) : Exception()
    private class Unread(val why: Why, val name: String) : Exception()

    // ---- Taking in

    /** One that is not in its place yet. */
    class Coming(val at: Long, who: () -> Who?) {
        val owner by lazy(who)
        /** Who has given up all of theirs since it came, and what came until when. */
        val forgotten = CopyOnWriteArrayList<Pair<Who, Long?>>()
    }
    private val coming = CopyOnWriteArrayList<Coming>()

    /** On any thread, at once as something comes. [who]: who was there then, asked for only as it is [put]. Null: somebody, and nobody can say who. */
    fun comes(who: () -> Who?) = Coming(now(), who).also(coming::add)

    private fun isForgotten(one: Coming) = one.forgotten.isNotEmpty() && one.owner?.takeIf { it.isSomebody }?.let(::by)?.let { by -> one.forgotten.any { (who, until) -> isTheirs(by, who) && isGivenUp(by, one.at, until) } } == true

    fun put(shared: Shared, coming: Coming, isCanceled: () -> Boolean): Outcome = try {
        val outcome = take(shared, coming) { isCanceled() || isForgotten(coming) }
        if (outcome is Outcome.Canceled && !isCanceled()) Outcome.Nothing(Why.INTERRUPTED) else outcome
    } finally {
        this.coming -= coming
    }

    private fun take(shared: Shared, coming: Coming, isCanceled: () -> Boolean): Outcome {
        val who = coming.owner ?: Who(Who.UNKNOWN)
        val id = UUID.randomUUID().toString()
        val at = File(folder, "$TMP$id")
        return try {
            val (items, used) = waiting(who)
            if (items >= limits.items) return Outcome.Nothing(Why.OUTBOX_FULL)
            if (!at.mkdirs()) return Outcome.Nothing(Why.DEVICE_FULL)
            val kept = mutableListOf<Kept>()
            val refused = mutableListOf<Refused>()
            val until = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(limits.whole)
            var total = 0L
            for ((i, source) in shared.files.withIndex()) {
                if (i >= limits.files) {
                    // Only so many are named: there can be thousands.
                    if (i < 2 * limits.files) refused += Refused(name(source.fallback), Why.TOO_MANY)
                    continue
                }
                val into = File(at, "${kept.size}")
                try {
                    val one = copy(source, into, kept.size, minOf(limits.file, limits.item - total), limits.all - used - total, until, isCanceled)
                    kept += one
                    total += one.size
                } catch (e: Unread) {
                    into.delete()
                    refused += Refused(e.name, e.why)
                }
            }
            if (isCanceled()) throw Stopped(Outcome.Canceled)
            val text = shared.text?.takeIf { it.isNotBlank() }
            val html = shared.html?.takeIf { it.isNotBlank() }
            if (kept.isEmpty() && text == null && html == null) {
                val first = refused.firstOrNull()
                val why = first?.why ?: if (shared.isTooLong) Why.TEXT_TOO_LONG else Why.EMPTY
                return Outcome.Nothing(why, first?.name)
            }
            val item = listOfNotNull(
                "id" to id, "at" to now(), "came" to coming.at, "checked" to false,
                text?.let { "text" to it }, html?.let { "html" to it }, shared.title?.let { "title" to it },
                "files" to kept.map { mapOf("n" to it.n, "name" to it.name, "type" to it.type, "size" to it.size) },
                refused.takeIf { it.isNotEmpty() }?.let { all -> "refused" to all.map { mapOf("name" to it.name, "why" to it.why.name.lowercase()) } },
                who.takeIf { it.isSomebody }?.let { "by" to by(it) },
            ).toMap()
            val bytes = codec.text(item).encodeToByteArray()
            if (free() - bytes.size < limits.freeAfter) return Outcome.Nothing(Why.DEVICE_FULL)
            write(File(at, ITEM), bytes)
            sync(at)
            // In one step with [forget], which deletes what is in its place and stops what is not.
            synchronized(this) {
                if (isCanceled()) throw Stopped(Outcome.Canceled)
                if (!at.renameTo(File(folder, id))) throw IOException("not renamed")
            }
            sync(folder)
            Outcome.Kept(id, shared.isTooLong)
        } catch (e: Stopped) {
            e.outcome
        } catch (e: IOException) {
            Outcome.Nothing(Why.DEVICE_FULL)
        } finally {
            if (at.exists()) remove(at, id)
        }
    }

    private fun name(of: String?) = of?.let(FileName::clean) ?: UNNAMED

    /** What the one that reads and the one that waits for it share. */
    private class Job {
        @Volatile var isGivenUp = false
        @Volatile var lastAt = System.nanoTime()
        @Volatile var given: Given? = null
        @Volatile var name: String? = null
    }

    /**
     * Reads one on a thread of its own, which is left behind if the other app lets it wait too long: a stream of somebody
     * else's cannot be made to return. [room]: what still fits of all that waits.
     */
    private fun copy(source: Source, into: File, n: Int, most: Long, room: Long, until: Long, isCanceled: () -> Boolean): Kept {
        val job = Job()
        val result = reading.submit(Callable { read(source, into, n, most, room, job) })
        while (true) {
            try {
                return result.get(TICK, TimeUnit.MILLISECONDS)
            } catch (e: ExecutionException) {
                when (val cause = e.cause) {
                    is Stopped, is Unread -> throw cause
                    else -> throw Unread(Why.UNREADABLE, name(job.name ?: source.fallback))
                }
            } catch (_: TimeoutException) {
                val now = System.nanoTime()
                val isLate = now - job.lastAt > TimeUnit.MILLISECONDS.toNanos(limits.stall) || now > until
                if (!isLate && !isCanceled()) continue
                synchronized(job) { job.isGivenUp = true }
                // Not waited for: closing may wait for the other app too.
                job.given?.let { given -> reading.execute { try { given.close() } catch (_: Exception) {} } }
                if (!isLate) throw Stopped(Outcome.Canceled)
                throw Unread(Why.UNREADABLE, name(job.name ?: source.fallback))
            }
        }
    }

    private fun read(source: Source, into: File, n: Int, most: Long, room: Long, job: Job): Kept {
        val given = source.open()
        job.given = given
        job.name = given.name
        job.lastAt = System.nanoTime()
        val name = name(given.name)
        try {
            var size = 0L
            val out = synchronized(job) { if (job.isGivenUp) throw IOException("late") else FileOutputStream(into) }
            out.use {
                val piece = ByteArray(64 * 1024)
                while (true) {
                    val count = given.stream.read(piece)
                    if (job.isGivenUp) throw IOException("late")
                    if (count < 0) break
                    job.lastAt = System.nanoTime()
                    size += count
                    if (size > most) throw Unread(Why.TOO_LARGE, name)
                    if (size > room) throw Stopped(Outcome.Nothing(Why.OUTBOX_FULL))
                    if (free() - count < limits.freeAfter) throw Stopped(Outcome.Nothing(Why.DEVICE_FULL))
                    try { it.write(piece, 0, count) } catch (_: IOException) { throw Stopped(Outcome.Nothing(Why.DEVICE_FULL)) }
                }
                try { it.fd.sync() } catch (_: IOException) { throw Stopped(Outcome.Nothing(Why.DEVICE_FULL)) }
            }
            given.check()
            if (size < (given.length ?: 0)) throw IOException("cut off")
            val type = given.type?.lowercase()?.takeIf { it.length <= 100 && TYPE.matches(it) } ?: Answer.UNKNOWN
            return Kept(n, name, type, size)
        } finally {
            try { given.close() } catch (_: Exception) {}
        }
    }

    private fun write(to: File, bytes: ByteArray) = FileOutputStream(to).use {
        it.write(bytes)
        it.fd.sync()
    }

    /** So that the names in it are on the disk too. Not every file system lets one. */
    private fun sync(folder: File) = try { FileChannel.open(folder.toPath(), StandardOpenOption.READ).use { it.force(true) } } catch (_: IOException) {}

    // ---- What waits

    private fun ids() = folder.list().orEmpty().filter(::isId)
    private fun item(id: String) = try { codec.map(File(File(folder, id), ITEM).readText()) } catch (_: IOException) { null }

    /**
     * How many [who] can see and clear, and their bytes: what is hidden from them must not be in their way. How much there may be of
     * everybody's says the space that is left free.
     */
    private fun waiting(who: Who) = ids().filter { id -> item(id)?.let { isNobodysOr(it, who) } == true }.let { all -> all.size to all.sumOf { id -> File(folder, id).listFiles().orEmpty().filter { it.name != ITEM }.sumOf { it.length() } } }

    /**
     * What a page is given while [who] is there, oldest first. [claims]: what came while nobody was is theirs from now on,
     * as who signs in next sees it first.
     */
    @Synchronized fun list(who: Who?, claims: Boolean): List<Map<String, Any?>> = ids().mapNotNull { id ->
        var item = item(id)?.takeIf { it["id"] == id && isOf(it, who) } ?: return@mapNotNull null
        if (who?.isPerson == true && isToBeNamed(item["by"] as? Map<*, *>, who, claims)) item = claim(id, item, who)
        item - "by" - "came"
    }.sortedWith(compareBy({ (it["at"] as? Number)?.toLong() ?: 0 }, { it["id"] as String }))

    fun count(who: Who?) = list(who, claims = false).size

    /** Whether more can be said by now of whose it is: a session ends, and then only the person's id or their device finds it. */
    private fun isToBeNamed(by: Map<*, *>?, who: Who, claims: Boolean): Boolean {
        if (who.key == who.session?.let(Who::ofSession)) return false
        val key = by?.get("key") as? String ?: return claims
        return if (key == who.key) by["user"] == null && who.user != null else key.startsWith("?")
    }

    private fun claim(id: String, item: Map<String, Any?>, who: Who): Map<String, Any?> {
        val new = item + ("by" to by(who))
        try {
            val beside = File(File(folder, id), "$ITEM.new")
            write(beside, codec.text(new).encodeToByteArray())
            if (!beside.renameTo(File(File(folder, id), ITEM))) return item
            sync(File(folder, id))
        } catch (_: IOException) {
            // Another time.
            return item
        }
        return new
    }

    private fun by(who: Who) = listOfNotNull("key" to who.key, who.user?.let { "user" to it }).toMap()

    private fun isOf(item: Map<String, Any?>, who: Who?): Boolean {
        if (item["by"] == null) return true
        return who?.isPerson == true && isNobodysOr(item, who)
    }

    /** Also while the server does not take their credential. */
    private fun isNobodysOr(item: Map<String, Any?>, who: Who) = (item["by"] as? Map<*, *>)?.let { isTheirs(it, who) } != false

    private fun isTheirs(by: Map<*, *>, who: Who): Boolean {
        val user = by["user"] as? String
        if (user != null && who.user != null) return user == who.user
        val key = by["key"]
        return key != Who.UNKNOWN && (key == who.key || who.session != null && key == Who.ofSession(who.session))
    }

    private fun listed(id: String, who: Who?) = isId(id) && item(id)?.let { isOf(it, who) } == true

    /** The bytes of file [n] of an item. Null: none that is listed for [who]. */
    @Synchronized fun file(id: String, n: Int, who: Who?): File? =
        if (!listed(id, who)) null else (item(id)?.get("files") as? List<*>)?.firstOrNull { ((it as? Map<*, *>)?.get("n") as? Number)?.toInt() == n }?.let { File(File(folder, id), "$n") }?.takeIf { it.isFile }

    /** `share.done` */
    @Synchronized fun done(id: String, who: Who?) {
        if (listed(id, who)) delete(id)
    }

    /** [who] has signed out and keeps nothing, or their account is no more: what is theirs goes, and what is still being copied is not kept. What nobody's is stays, and what came after [until]. */
    @Synchronized fun forget(who: Who, until: Long? = null) {
        if (!who.isSomebody) return
        coming.forEach { it.forgotten += who to until }
        for (id in ids()) if (item(id)?.let { it["by"] != null && isNobodysOr(it, who) && isGivenUp(it["by"] as? Map<*, *>, ((it["came"] ?: it["at"]) as? Number)?.toLong() ?: 0, until) } == true) delete(id)
    }

    /** Where only a session says whose it is, nobody would ever find it again. A device is known again at its person's next sign-in. */
    private fun isGivenUp(by: Map<*, *>?, came: Long, until: Long?) = until == null || came <= until || by?.get("user") == null && (by?.get("key") as? String)?.startsWith("?") != false

    /** By another name first, so that half of one is never listed. */
    private fun delete(id: String) {
        remove(File(folder, id), id)
        sync(folder)
    }

    /** What the app is ended in the middle of deleting is no copy that was cut short. */
    private fun remove(at: File, id: String) {
        val gone = File(folder, "$GONE$id")
        gone.deleteRecursively()
        at.renameTo(gone)
        gone.deleteRecursively()
    }

    /** At a start of the app, before anything is taken in: what was not put in place never will be. True: there was such a copy, which is said once. */
    fun clean(): Boolean {
        val all = folder.list().orEmpty()
        all.filter { it.startsWith(GONE) }.forEach { File(folder, it).deleteRecursively() }
        val cut = all.filter { it.startsWith(TMP) }
        cut.forEach { remove(File(folder, it), it.removePrefix(TMP)) }
        return cut.isNotEmpty()
    }

    companion object {
        fun isId(text: String) = !text.startsWith(TMP) && !text.startsWith(GONE) && ID.matches(text)

        private val ID = Regex("[a-z0-9-]{1,64}")
        private val TYPE = Regex("[a-z0-9.+-]+/[a-z0-9.+-]+")
        private const val TMP = "tmp-"
        private const val GONE = "gone-"
        private const val ITEM = "item.json"
        private const val UNNAMED = "file"
        private const val TICK = 25L
        private val reading = Executors.newCachedThreadPool { work -> Thread(work).apply { isDaemon = true } }
    }
}
