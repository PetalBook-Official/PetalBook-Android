package app.petalbook.android

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.DateTimeException
import java.time.OffsetDateTime
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor

/** A to-do with a time, as a page hands it over: Core's docs/design/apps.md §7.2, "Reminders". [at]: an instant, in milliseconds. [title] and [body]: what the notice says. [path]: where a tap leads. */
data class Reminder(val id: String, val at: Long, val title: String, val body: String, val path: String) {
    companion object {
        const val MOST = 100
        private val ID = Regex("[A-Za-z0-9_-]{1,64}")
        private val INSTANT = Regex("\\d{4}-\\d\\d-\\d\\dT\\d\\d:\\d\\d:\\d\\d(\\.\\d{1,9})?(Z|[+-]\\d\\d:\\d\\d)")

        /** `asOf`: the server's time of the list, as it came. */
        fun asOf(value: Any?): String? = value?.let { (it as? String)?.takeIf { it.length <= 40 && INSTANT.matches(it) }?.also(::instant) ?: throw Refusal.denied() }

        /** The whole list of `reminders.set`. Refused where anything in it is not as the contract has it. */
        fun read(items: Any?): List<Reminder> {
            val all = (items as? List<*>)?.takeIf { it.size <= MOST } ?: throw Refusal.denied()
            return all.map { read(it as? Map<*, *> ?: throw Refusal.denied()) }.also { if (it.distinctBy(Reminder::id).size != it.size) throw Refusal.denied() }
        }

        private fun read(item: Map<*, *>): Reminder {
            fun words(of: String, length: IntRange) = (item[of] as? String)?.takeIf { it.codePointCount(0, it.length) in length } ?: throw Refusal.denied()
            return Reminder(
                id = (item["id"] as? String)?.takeIf(ID::matches) ?: throw Refusal.denied(),
                at = instant((item["at"] as? String)?.takeIf(INSTANT::matches) ?: throw Refusal.denied()),
                title = words("title", 1..200),
                body = words("body", 0..200),
                path = words("path", 1..500).takeIf(Call::isAddress) ?: throw Refusal.denied(),
            )
        }

        private fun instant(text: String) = try { OffsetDateTime.parse(text).toInstant().toEpochMilli() } catch (_: DateTimeException) { throw Refusal.denied() }
    }
}

/** A reminder of a place, as the system is given it. */
data class Due(val place: Place, val reminder: Reminder) {
    /** Of the to-do and its time: with another time it is another one. */
    val key get() = "$START${place.id}.${reminder.id}.${reminder.at}"
    /** What two of them have in common that say the same. */
    private val says get() = reminder.title to Math.floorDiv(reminder.at, MINUTE)

    /** The to-do, by its id: one that repeats has the minute behind it in later times. */
    fun isOf(isIt: (todo: String) -> Boolean) = isIt(reminder.id) || '-' in reminder.id && isIt(reminder.id.substringBeforeLast('-'))

    companion object {
        const val START = "reminder."
        const val MINUTE = 60_000L
        fun time(key: String) = key.substringAfterLast('.').toLongOrNull()

        /** Of both places. A to-do that was copied to the account is in both: the same title at the same minute is one, the account's. */
        fun all(lists: List<Due>): List<Due> {
            val account = lists.filter { it.place == Place.ACCOUNT }
            val said = account.map { it.says }.toSet()
            return (account + lists.filter { it.place != Place.ACCOUNT && it.says !in said }).sortedBy { it.reminder.at }
        }

        /** [said], and what says the same in the other place. */
        fun alike(lists: List<Due>, said: Set<String>): Set<String> {
            val words = lists.filter { it.key in said }.map { it.says }.toSet()
            return said + lists.filter { it.says in words }.map { it.key }
        }
    }
}

/** Whether the app may show notices. */
enum class Standing {
    ON, OFF, UNASKED;

    companion object {
        fun of(isAllowed: Boolean, isAnswered: Boolean) = if (isAllowed) ON else if (isAnswered) OFF else UNASKED
    }
}

/** The system's notices and its alarm: [SystemNotices]. */
interface Notices {
    fun standing(): Standing
    /** The system's question was put on this device, whatever came of it. */
    val isAsked: Boolean
    /** Whether an alarm comes at its minute. */
    val isExact: Boolean
    fun post(one: Due)
    /** The keys of those that lie in the system's list. */
    fun shown(): Set<String>
    fun remove(key: String)
    /** The app is to look again then, whether it runs or not. Null: there is nothing to come. */
    fun wake(at: Long?)
}

/**
 * Keeps the list of each place, and shows what is due of both, whichever place has the window. There is one alarm, for the next one. Files in [folder],
 * which is in no backup: the pages hand the lists over again.
 */
class Reminders(
    private val folder: File,
    private val system: Notices,
    /** One after the other, in the order they come. */
    private val steps: Executor,
    private val now: () -> Long,
    /** From when on the server reminds of the account's to-dos. Null: the phone does, of all it has. */
    private val until: () -> Long? = { null },
    /** The account's list is another one: the server is to know of which the phone reminds. */
    private val changed: () -> Unit = {},
) {
    /** [asOf]: as the server wrote it. */
    data class Reminds(val asOf: String, val until: Long?)

    class Answer(val notices: Standing, val isExact: Boolean)

    /** The system's question stands, perhaps for long, and what comes meanwhile waits. */
    @Volatile private var isAsking = false

    /**
     * `reminders.set`: the list of a place, in place of the one there was. [ask]: the person has just set a time, so the system's question may come, if it was
     * never put; it calls back once that is gone. It fails where the list cannot be kept, which is then as it was. [done] and [ask] are called on [steps].
     */
    fun set(place: Place, list: List<Reminder>, asOf: String?, ask: ((done: () -> Unit) -> Unit)?, done: (Result<Answer>) -> Unit) = steps.execute {
        done(runCatching {
            val before = lists().map { it.key }.toSet()
            // First, as the question may stand for long.
            try { store(place.id) { out -> write(out, list, asOf) } } catch (_: IOException) { throw Refusal.failed() }
            // Its time had passed before it was here: whoever set it knows, or another phone has said it.
            val old = list.map { Due(place, it) }.filter { it.key !in before && it.reminder.at < now() - Due.MINUTE }.map { it.key }
            if (old.isNotEmpty()) keepSaid(said() + old)
            if (ask != null && system.standing() == Standing.UNASKED && !system.isAsked) {
                val answered = CountDownLatch(1)
                isAsking = true
                try {
                    ask(answered::countDown)
                    answered.await()
                } finally { isAsking = false }
            }
            show()
            if (place == Place.ACCOUNT) changed()
            Answer(system.standing(), system.isExact)
        })
    }

    /** What the server needs to know, so that no to-do comes twice: Core's docs/api.md, `asOf` and `until`. Null: the account's list says of no time, or there is none. */
    fun reminds(): Reminds? = read(Place.ACCOUNT.id) { all ->
        val asOf = all.readUTF()
        val list = readItems(all)
        // As many as a page hands over at most: there may be more, and the last one is where they begin.
        if (asOf.isEmpty()) null else Reminds(asOf, if (list.size < Reminder.MOST) null else list.maxOf { it.at })
    }

    /** The server says one of the account's to-dos now. The phone does not say it as well, nor leave there what it has said of the same time. */
    fun isSaid(isIt: (todo: String) -> Boolean) = steps.execute {
        val now = now()
        val same = lists().filter { it.place == Place.ACCOUNT && it.isOf(isIt) && it.reminder.at in now - LATE..now + Due.MINUTE }.map { it.key }
        if (same.isEmpty()) return@execute
        keepSaid(said() + same)
        (system.shown() intersect same.toSet()).forEach(system::remove)
        show()
    }

    /** Whoever had the place has signed out. At once, as the app may be ended; and after what is still under way. */
    fun clear(place: Place) {
        file(place.id).delete()
        steps.execute {
            file(place.id).delete()
            show()
        }
    }

    /** An alarm has come, the app is in front, or the system has lost what it was given. */
    fun look(done: () -> Unit = {}) {
        // After the question it is looked anyway, and whoever wakes the app gives it only seconds.
        if (isAsking) return done()
        steps.execute {
            try { if (folder.exists()) show() } finally { done() }
        }
    }

    /** Where a tap on the notice leads. Null: it is none of ours, or its to-do is done. */
    fun target(key: String?): Pair<Place, String>? = lists().firstOrNull { it.key == key }?.let { it.place to it.reminder.path }

    // On `steps`.
    private fun show() {
        val lists = lists()
        val known = lists.map { it.key }.toSet()
        val before = said()
        val now = now()
        var said = Due.alike(lists, before)
        val until = until() ?: Long.MAX_VALUE
        val (open, others) = Due.all(lists).filter { it.key !in said }.partition { it.place != Place.ACCOUNT || it.reminder.at < until }
        val due = open.filter { it.reminder.at <= now }
        // What comes due while there are to be no notices is over: it does not come in a heap once they are allowed.
        if (system.standing() == Standing.ON) due.forEach(system::post)
        // Of what is the server's the time passes too: it is not said once the phone has room for it.
        said = Due.alike(lists, said + (due + others.filter { it.reminder.at <= now }).map { it.key })
        // Longer than the pages send a reminder that has passed, so that one which was cleared and comes again is known.
        said = said.filter { it in known || (Due.time(it) ?: 0) > now - REMEMBERED }.toSet()
        if (said != before) keepSaid(said)
        // One of a to-do that is done, deleted or has another time says nothing any more.
        (system.shown() - known).forEach(system::remove)
        system.wake(open.firstOrNull { it.reminder.at > now }?.reminder?.at)
    }

    // ---- The files

    private fun file(name: String) = File(folder, name)
    private fun lists() = Place.entries.flatMap { place -> (read(place.id, ::readList) ?: emptyList()).map { Due(place, it) } }
    private fun said() = read(SAID) { all -> List(count(all, MOST_SAID)) { all.readUTF() }.toSet() } ?: emptySet()
    /** Where that cannot be kept, a notice may come twice. */
    private fun keepSaid(said: Set<String>) {
        try {
            store(SAID) { out ->
                out.writeInt(said.size)
                said.forEach(out::writeUTF)
            }
        } catch (_: IOException) {}
    }

    private fun write(out: DataOutputStream, list: List<Reminder>, asOf: String?) {
        out.writeUTF(asOf.orEmpty())
        out.writeInt(list.size)
        for (one in list) {
            out.writeUTF(one.id)
            out.writeLong(one.at)
            out.writeUTF(one.title)
            out.writeUTF(one.body)
            out.writeUTF(one.path)
        }
    }

    private fun readList(all: DataInputStream): List<Reminder> {
        all.readUTF()
        return readItems(all)
    }
    private fun readItems(all: DataInputStream) = List(count(all, Reminder.MOST)) { Reminder(all.readUTF(), all.readLong(), all.readUTF(), all.readUTF(), all.readUTF()) }
    private fun count(all: DataInputStream, most: Int) = all.readInt().also { if (it !in 0..most) throw IOException("damaged") }

    /** Null where there is none or it cannot be read: the page sends it again. */
    private fun <T> read(name: String, read: (DataInputStream) -> T): T? = try {
        DataInputStream(file(name).inputStream().buffered()).use { if (it.readInt() == FORM) read(it) else null }
    } catch (_: IOException) { null }

    /** The whole file or the one before, at every moment. */
    private fun store(name: String, write: (DataOutputStream) -> Unit) {
        val new = file("$name.new")
        try {
            Files.createDirectories(folder.toPath())
            FileOutputStream(new).use { file ->
                DataOutputStream(file.buffered()).also {
                    it.writeInt(FORM)
                    write(it)
                    it.flush()
                }
                file.fd.sync()
            }
            Files.move(new.toPath(), file(name).toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally { new.delete() }
    }

    private companion object {
        const val SAID = "said"
        const val FORM = 2
        const val MOST_SAID = 10_000
        /** The server says no to-do later than that. */
        const val LATE = 60 * Due.MINUTE
        const val REMEMBERED = 48 * 60 * Due.MINUTE
    }
}
