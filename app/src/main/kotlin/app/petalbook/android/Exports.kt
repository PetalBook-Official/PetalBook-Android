package app.petalbook.android

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Has the person say where a file is to go, and looks whether it is there. It may take minutes, and waits. */
fun interface FileSaver {
    enum class Outcome { SAVED, CANCELED, FAILED }

    fun save(file: File, name: String): Outcome
}

/**
 * Files of what is on this device alone, on their way to where the person wants them: one archive, with a folder for each space. In [folder], which is
 * in no backup, and not where the engine has its accounts.
 */
class Exports(folder: File, private val saver: FileSaver, private val zone: () -> TimeZone = TimeZone::getDefault, private val now: () -> Date = ::Date) {
    /** Only until they are saved, or not: the engine still has all of it. */
    private val out = File(folder, "out")
    /** What the engine wrote as it deleted an account. It is nowhere else, so it outlives the app and waits until it is saved. */
    private val left = File(folder, "left")

    /** At a start: nobody waits for these any more. */
    fun clear() { out.deleteRecursively() }

    /** A new folder, not made yet. The engine writes a folder into it for each space, by its id. */
    fun newOut() = new(out)
    fun newLeft() = new(left)

    /** By the clock and the calendar of the device: the person reads it. */
    private fun new(within: File): File {
        val day = SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.ROOT).apply { timeZone = zone() }.format(now())
        return generateSequence(1) { it + 1 }.map { File(within, if (it == 1) day else "$day $it") }.first { !it.exists() }
            .also { if (!within.isDirectory && !within.mkdirs()) throw IOException("no folder") }
    }

    /** Null: there is nothing in it. [names]: of the spaces, by their ids. [called]: the archive, before the day. */
    fun save(place: File, names: Map<String, String>, called: String): FileSaver.Outcome? {
        if (files(place).isEmpty()) return null
        val archive = File(out, "${place.name}.zip")
        try {
            out.mkdirs()
            pack(place, named(place, names), archive)
            return saver.save(archive, "${plain(called)} ${place.name}.zip")
        } finally { archive.delete() }
    }

    /** A slash is part of the name here, and not of a path. */
    private fun plain(space: String) = FileName.clean(space.replace('/', ' ').replace('\\', ' '))?.take(60)?.trim() ?: "PetalBook"

    /** For each folder of a space one that can be read, and no two alike. */
    private fun named(place: File, names: Map<String, String>): Map<String, String> {
        val taken = mutableSetOf<String>()
        return place.list().orEmpty().sorted().associateWith { folder ->
            val plain = names[folder]?.let(::plain) ?: folder
            generateSequence(1) { it + 1 }.map { if (it == 1) plain else "$plain $it" }.first { taken.add(it.lowercase()) }
        }
    }

    /** Takes away what is in [saved] too, at the same place and with the same content: the person has it already. Both are as the engine wrote them. */
    fun drop(place: File, saved: File) {
        for ((path, file) in files(place)) if (File(saved, path).let { it.isFile && same(it, file) }) file.delete()
        place.walkBottomUp().filter { it.isDirectory }.forEach { it.delete() }
    }

    /** What waits, the oldest first: of one sign-out each. */
    private fun waiting() = left.listFiles().orEmpty().sortedBy { it.name }.filter { files(it).isNotEmpty() || !it.deleteRecursively() }

    /** Whether something is left that is nowhere else. */
    val isWaiting get() = waiting().isNotEmpty()

    /** Offers it, and deletes what was saved. The last outcome; null: nothing waits any more. */
    fun saveLeft(): FileSaver.Outcome? {
        for (place in waiting()) {
            val outcome = save(place, emptyMap(), "PetalBook")
            if (outcome != null && outcome != FileSaver.Outcome.SAVED) return outcome
            place.deleteRecursively()
        }
        return null
    }

    /** The engine wrote it and then deleted nothing. */
    fun forget(place: File) { place.deleteRecursively() }

    /** Names the folders of what is left, while it is known what they are of. */
    fun keepLeft(place: File, names: Map<String, String>) {
        // One that cannot be renamed goes by its id.
        for ((folder, name) in named(place, names)) if (name != folder) File(place, folder).renameTo(File(place, name))
    }

    private fun files(place: File) = place.walkTopDown().filter { it.isFile }.associateBy { it.toRelativeString(place) }

    private fun pack(place: File, names: Map<String, String>, archive: File) = archive.outputStream().use { file ->
        val zip = ZipOutputStream(file.buffered())
        for ((path, from) in files(place).toSortedMap()) {
            val folder = path.substringBefore('/')
            zip.putNextEntry(ZipEntry(names[folder] + path.removePrefix(folder)).apply { time = from.lastModified() })
            from.inputStream().use { it.copyTo(zip) }
            zip.closeEntry()
        }
        zip.finish()
        zip.flush()
        file.fd.sync()
    }

    private fun same(one: File, other: File) = one.length() == other.length() && one.inputStream().use { a -> other.inputStream().use { b -> isSame(a, b) } }

    companion object {
        /** Reads both to their ends. */
        fun isSame(one: InputStream, other: InputStream): Boolean {
            val a = one.buffered(64 * 1024)
            val b = other.buffered(64 * 1024)
            while (true) {
                val next = a.read()
                if (next != b.read()) return false
                if (next < 0) return true
            }
        }
    }
}
