package app.petalbook.android

import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLConnection

/**
 * One request that the engine has the app make, by the system's network: its proxies, its certificates, and the app's rules for them. No
 * cookies, nothing kept on the disk, no redirect followed. Its texts hold a token and belong in no log.
 */
class EngineRequest(private val connect: (URL) -> URLConnection, private val method: String, private val url: String, private val headers: Map<String, String>, private val length: Long) {
    class Head(val status: Int, val headers: Map<String, String>)

    private var connection: HttpURLConnection? = null
    private var isStopped = false
    private var from: InputStream? = null
    /** So many are still to come. Null: the server did not say. */
    private var left: Long? = null
    private val piece = ByteArray(PIECE)

    /** [body]: the next bytes of what is sent, none at the end. */
    fun begin(body: () -> ByteArray): Head = trying {
        val connection = connect(URL(url)) as HttpURLConnection
        synchronized(this) {
            if (isStopped) throw IOException("stopped")
            this.connection = connection
        }
        connection.requestMethod = method
        connection.connectTimeout = PATIENCE
        // The engine has its own patience, which is shorter.
        connection.readTimeout = LONGEST
        connection.instanceFollowRedirects = false
        connection.useCaches = false
        for ((name, value) in headers) connection.setRequestProperty(name, value)
        var broke: IOException? = null
        if (method != "GET" && method != "HEAD") {
            connection.doOutput = true
            // Never sent a second time by itself.
            if (length >= 0) connection.setFixedLengthStreamingMode(length) else connection.setChunkedStreamingMode(0)
            try {
                connection.outputStream.use { to ->
                    while (true) {
                        val part = body()
                        if (part.isEmpty()) break
                        to.write(part)
                    }
                }
            } catch (e: IOException) {
                // The server may have refused it before all of it was there.
                broke = e
            }
        }
        val status = try { connection.responseCode } catch (e: IOException) { throw broke ?: e }
        // What is not whole was not accepted.
        if (status < 0 || broke != null && status < 400) throw broke ?: IOException("no answer")
        from = if (status >= 400) connection.errorStream else connection.inputStream
        left = connection.contentLengthLong.takeIf { it >= 0 && method != "HEAD" && from != null }
        Head(status, connection.headerFields.filterKeys { it != null && it.lowercase() !in unsaid }.mapValues { it.value.joinToString(", ") })
    }

    /** What has come. None at the end. */
    fun read(): ByteArray = trying {
        val count = from?.read(piece) ?: -1
        left = left?.minus(maxOf(count, 0))
        // A part must not be taken for the whole. Not every system says so itself.
        if (count < 0 && (left ?: 0) > 0) throw IOException("broke off")
        if (count < 0) ByteArray(0) else piece.copyOf(count)
    }

    /** From any thread, also while another waits in one of the above. */
    fun stop() {
        val connection = synchronized(this) {
            isStopped = true
            connection
        }
        try { connection?.disconnect() } catch (_: RuntimeException) {}
    }

    private fun <T> trying(work: () -> T): T = try { work() } catch (_: RuntimeException) { throw IOException("not sent") }

    private companion object {
        const val PATIENCE = 20_000
        const val LONGEST = 6 * 60_000
        const val PIECE = 64 * 1024
        val unsaid = setOf("set-cookie", "set-cookie2")
    }
}
