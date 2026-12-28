package app.petalbook.android

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.URLDecoder
import java.util.UUID

/** A file that the page has the system's sheet give away: `share.open`. [path]: of this place, as the page would open it. */
data class SharedOut(val path: String, val name: String)

/** What the system's sheet is given: Core's docs/design/apps.md §7.11. */
object Sending {
    const val FILES = 20
    const val MOST = 100L shl 20
    /** Left free on the device. */
    private const val FREE = 64L shl 20

    /** An address of a file of a space of this place, or of the export of one page, and of nothing else: it is fetched with the person's session. */
    fun isFile(path: String): Boolean {
        if (path.length > Origin.MOST || !path.startsWith("/") || path.any { it <= ' ' || it == '#' || it == '\\' || it == '\u007f' }) return false
        val query = if ('?' in path) path.substringAfter('?') else null
        val raw = path.substringBefore('?').split('/').drop(1)
        val parts = try { raw.map { URLDecoder.decode(it.replace("+", "%2B"), "UTF-8") } } catch (_: IllegalArgumentException) { return false }
        // A slash that is written as %2F would be one for whoever answers, and not for this.
        if (parts.any { it.isEmpty() || it == "." || it == ".." || '/' in it || '\\' in it || '\u0000' in it }) return false
        if (query != null) {
            val space = when { raw.take(2) == listOf("api", "spaces") -> 2; raw.take(3) == listOf("device", "api", "spaces") -> 3; else -> return false }
            return raw.size == space + 2 && raw[space + 1] == "export" && EXPORT.matches(query)
        }
        val files = when {
            raw.take(2) == listOf("api", "spaces") -> 3
            raw.take(2) == listOf("api", "shared") -> 4
            raw.take(3) == listOf("device", "api", "spaces") -> 4
            else -> return false
        }
        return parts.size > files + 1 && raw[files] == "files"
    }

    private val EXPORT = Regex("page=[A-Za-z0-9_-]{1,64}&format=(md|html)")

    /** The text, and the address on a line of its own unless it stands on one already. */
    fun words(text: String?, url: String?) = listOfNotNull(text, url?.takeUnless { text != null && Regex("(^|\\s)${Regex.escape(it)}($|\\s)").containsMatchIn(text) }).joinToString("\n")

    /** The one type that says what all of them are, by their names. */
    fun type(names: List<String>, ofEnding: (String) -> String?): String {
        val types = names.map { ofEnding(it.substringAfterLast('.', "").lowercase()) ?: Answer.UNKNOWN }.distinct()
        return types.singleOrNull() ?: types.map { it.substringBefore('/') }.distinct().singleOrNull()?.let { "$it/*" } ?: "*/*"
    }

    /** What the server or the engine answers with. */
    class Fetched(val status: Int, val type: String?, val disposition: String?, val body: InputStream)

    /**
     * Each into a folder of its own in [folder], under its name; all of them or none. [get] throws an [IOException] where
     * there is no connection. Not on the main thread.
     */
    fun fetch(folder: File, files: List<SharedOut>, most: Long = MOST, free: () -> Long, get: (path: String) -> Fetched): List<File> {
        val made = mutableListOf<File>()
        var total = 0L
        try {
            return files.map { one ->
                val answer = try { get(one.path) } catch (e: IOException) { throw Refusal("offline") }
                answer.body.use { body ->
                    Answer.why(answer.status, answer.type, answer.disposition)?.let { throw if (it == Download.Why.GONE) Refusal("gone") else Refusal.failed() }
                    val own = File(folder, UUID.randomUUID().toString()).also { made += it }
                    if (!own.mkdirs()) throw Refusal.diskFull()
                    val file = File(own, FileName.clean(one.name) ?: "file")
                    try {
                        FileOutputStream(file).use { out ->
                            val piece = ByteArray(64 * 1024)
                            while (true) {
                                val count = try { body.read(piece) } catch (_: IOException) { throw Refusal("offline") }
                                if (count < 0) break
                                total += count
                                if (total > most) throw Refusal("too_large")
                                if (free() - count < FREE) throw Refusal.diskFull()
                                out.write(piece, 0, count)
                            }
                        }
                    } catch (_: IOException) {
                        throw Refusal.diskFull()
                    }
                    file
                }
            }
        } catch (e: Exception) {
            made.forEach { it.deleteRecursively() }
            throw e
        }
    }

    /** Takes away what was fetched before [before], by the clock that files have. */
    fun sweep(folder: File, before: Long) {
        folder.listFiles().orEmpty().filter { it.lastModified() < before }.forEach { it.deleteRecursively() }
    }
}
