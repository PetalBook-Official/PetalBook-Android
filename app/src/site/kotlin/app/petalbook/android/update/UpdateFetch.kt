package app.petalbook.android.update

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.security.MessageDigest

/** No answer, or not all of it: nothing is wrong with what is there. */
class Offline(why: String) : IOException(why)

/** The device has no room for it. */
class NoRoom : IOException("no room")

/** Ends what is under way, from any thread. */
class Stop {
    @Volatile var isStopped = false
        private set
    private var connection: HttpURLConnection? = null

    @Synchronized fun holds(connection: HttpURLConnection?) {
        this.connection = connection
        if (isStopped) connection?.disconnect()
    }

    fun stop() {
        isStopped = true
        val connection = synchronized(this) { connection }
        try { connection?.disconnect() } catch (_: RuntimeException) {}
    }
}

/** Fetches the list, and packages, which go on where they stopped. All of it waits: not on the main thread. */
class UpdateFetch(private val address: String, private val agent: String, private val room: () -> Long, private val connect: (String) -> HttpURLConnection) {
    fun list(stop: Stop): String = asking("updates.json", 0, stop, LIST_SILENCE) { connection ->
        val ends = System.nanoTime() + LIST * 1_000_000L
        val all = ByteArrayOutputStream()
        val piece = ByteArray(16 * 1024)
        connection.inputStream.use { from ->
            while (true) {
                val count = from.read(piece)
                if (count < 0) break
                if (all.size() + count > UpdateList.MOST) throw Refused("the list is too large")
                all.write(piece, 0, count)
                if (System.nanoTime() > ends) throw Offline("the list came too slowly")
            }
        }
        all.toString("UTF-8")
    }

    /** Brings a package to [file], where it only ever is whole and with its hash. What has arrived stays beside it for the next try. [goesOn] is told how much there is, and may end it. */
    fun bring(want: Offer, file: File, stop: Stop, goesOn: (Long) -> Unit) {
        if (isWhole(file, want)) return
        file.delete()
        val part = partOf(file)
        if (part.length() > want.size) part.delete()
        val from = part.length()
        if (from < want.size) {
            // Android copies it as it installs it.
            if (room() < want.size - from + want.size) throw NoRoom()
            try { receive(want, part, from, stop, goesOn) } catch (_: CannotGoOn) {
                part.delete()
                throw Offline("what is there cannot be continued")
            }
        }
        if (part.length() != want.size) throw Offline("the download ended early")
        if (hash(part) != want.sha512) {
            part.delete()
            // What was there before may be what is wrong.
            if (from > 0) return bring(want, file, stop, goesOn)
            throw Refused("the package is not the one of the list")
        }
        if (!part.renameTo(file)) throw IOException("the package cannot be put in its place")
    }

    private fun receive(want: Offer, part: File, from: Long, stop: Stop, goesOn: (Long) -> Unit) = asking(want.name, from, stop, SILENCE) { connection ->
        val status = connection.responseCode
        if (status == 206 && connection.getHeaderField("Content-Range")?.startsWith("bytes $from-") != true) throw Offline("the server answered another range")
        // A server that knows no ranges sends it all again.
        val isRest = status == 206 && from > 0
        var got = if (isRest) from else 0
        val piece = ByteArray(64 * 1024)
        connection.inputStream.use { source ->
            local { FileOutputStream(part, isRest) }.use { to ->
                try {
                    while (true) {
                        val count = source.read(piece)
                        if (count < 0) break
                        got += count
                        if (got > want.size) {
                            part.delete()
                            throw Refused("the package is larger than the list says")
                        }
                        local { to.write(piece, 0, count) }
                        goesOn(got)
                        if (stop.isStopped) throw Offline("stopped")
                    }
                } catch (e: Exception) {
                    // What went wrong first is what is said.
                    try { to.fd.sync() } catch (_: IOException) {}
                    throw e
                }
                // What is counted as there has to be there after the phone went out.
                local { to.fd.sync() }
            }
        }
    }

    private fun <T> asking(name: String, from: Long, stop: Stop, silence: Int, answer: (HttpURLConnection) -> T): T {
        try {
            val connection = connect("$address/$name")
            stop.holds(connection)
            try {
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                connection.connectTimeout = LIST_SILENCE
                connection.readTimeout = silence
                connection.setRequestProperty("User-Agent", agent)
                // Android would unpack it, and the bytes would not be those that were counted.
                connection.setRequestProperty("Accept-Encoding", "identity")
                if (from > 0) connection.setRequestProperty("Range", "bytes=$from-")
                val status = connection.responseCode
                // 416: what is there cannot be continued.
                if (from > 0 && status == 416) throw CannotGoOn()
                // The address is the one that was built in: nothing leads to another.
                if (status != 200 && !(status == 206 && from > 0)) throw Offline("not served (HTTP $status)")
                return answer(connection)
            } finally {
                stop.holds(null)
                connection.disconnect()
            }
        } catch (e: Local) {
            throw e.why
        } catch (e: IOException) {
            throw if (e is Offline || e is CannotGoOn) e else Offline("${e.javaClass.simpleName}: ${e.message}")
        } catch (e: RuntimeException) {
            // Some versions of Android throw these as a connection is ended from outside.
            throw Offline("$e")
        }
    }

    /** What is there of a package is of no use to the server. */
    private class CannotGoOn : IOException()

    /** An error of this device's files, which is not the network's. */
    private class Local(val why: IOException) : IOException(why)
    private fun <T> local(work: () -> T): T = try { work() } catch (e: IOException) { throw Local(if (isFull(e)) NoRoom() else e) }

    companion object {
        private const val LIST = 30_000L
        private const val LIST_SILENCE = 15_000
        private const val SILENCE = 60_000

        fun partOf(file: File) = File(file.path + ".part")

        fun isFull(e: Throwable) = generateSequence(e) { it.cause }.take(5).any { it is NoRoom || listOf("ENOSPC", "EDQUOT", "No space left").any { word -> it.message?.contains(word) == true } }

        fun isWhole(file: File, want: Offer) = file.length() == want.size && try { hash(file) == want.sha512 } catch (_: IOException) { false }

        /** SHA-512, in small letters. */
        fun hash(file: File): String {
            val digest = MessageDigest.getInstance("SHA-512")
            file.inputStream().use { from ->
                val piece = ByteArray(1024 * 1024)
                while (true) {
                    val count = from.read(piece)
                    if (count < 0) break
                    digest.update(piece, 0, count)
                }
            }
            return hex(digest)
        }

        fun hex(digest: MessageDigest) = digest.digest().joinToString("") { "%02x".format(it) }
    }
}
