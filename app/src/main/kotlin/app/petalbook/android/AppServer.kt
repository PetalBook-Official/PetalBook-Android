package app.petalbook.android

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLConnection
import java.net.URLEncoder

/** The app's own requests to the server, which the page neither makes nor sees. They wait for the answer; without one they throw. */
interface AppServer {
    /** [json]: null where the answer is none, so not the server's word. Nothing of it is ever put into a text. */
    class Answer(val status: Int, val json: Map<String, Any?>? = null, val cookies: List<String> = emptyList(), val headers: Map<String, String> = emptyMap(), val body: ByteArray = ByteArray(0)) {
        /** The server's word for a refusal. */
        val error get() = json?.get("error") as? String
        fun text(name: String) = (json?.get(name) as? String)?.takeIf { it.isNotEmpty() }
    }

    val origin: String

    @Throws(IOException::class)
    fun send(method: String, path: String, headers: Map<String, String> = emptyMap(), body: ByteArray? = null): Answer
    fun json(path: String, body: Map<String, String> = emptyMap(), headers: Map<String, String> = emptyMap()) =
        send("POST", path, headers + ("Content-Type" to "application/json"), write(body).toByteArray())
    fun form(path: String, fields: List<Pair<String, String>>) =
        send("POST", path, mapOf("Content-Type" to "application/x-www-form-urlencoded"), form(fields).toByteArray())

    fun write(body: Map<String, String>): String

    companion object {
        fun form(fields: List<Pair<String, String>>) = fields.joinToString("&") { (name, value) -> "${escaped(name)}=${escaped(value)}" }
        private fun escaped(text: String) = URLEncoder.encode(text, "UTF-8").replace("+", "%20")
    }
}

/** What this app says it is with each request, whichever part of it asks: Core's docs/api.md, "What a client says it is, and request numbers". The engine says it by itself, with the same version. */
class Client(private val version: String) {
    val header = "android/$version (os android)"

    /** The page says more of the same app. What names another version, or none, a server might take for an app that is too old. */
    fun of(said: String) = if (said.startsWith("android/$version ")) said else header

    companion object {
        const val HEADER = "PetalBook-Client"
        val ours = Client(BuildConfig.VERSION_NAME)

        /** Whether a server can compare it. The build asks the same of every variant. */
        fun isVersion(text: String) = text.length <= 32 && Regex("[0-9]+(\\.[0-9]+){0,3}(-[0-9A-Za-z-]+(\\.[0-9A-Za-z-]+)*)?").matches(text)
    }
}

/** No cookies but those that are named, nothing kept on the disk, and no redirect followed. */
class HttpServer(override val origin: String, private val client: Client, private val connect: (URL) -> URLConnection) : AppServer {
    override fun write(body: Map<String, String>) = Json.text(body)

    override fun send(method: String, path: String, headers: Map<String, String>, body: ByteArray?): AppServer.Answer {
        val connection = connect(URL(origin + path)) as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.connectTimeout = PATIENCE
            connection.readTimeout = PATIENCE
            // The credential would go along to wherever it leads.
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            for ((name, value) in headers) if (!name.equals(Client.HEADER, ignoreCase = true)) connection.setRequestProperty(name, value)
            connection.setRequestProperty(Client.HEADER, headers.entries.firstOrNull { it.key.equals(Client.HEADER, ignoreCase = true) }?.let { client.of(it.value) } ?: client.header)
            if (body != null) {
                connection.doOutput = true
                // Its length is known, so it is not sent a second time by itself.
                connection.setFixedLengthStreamingMode(body.size)
                connection.outputStream.use { it.write(body) }
            }
            val status = connection.responseCode
            val stream = if (status >= 400) connection.errorStream else connection.inputStream
            val got = ByteArrayOutputStream()
            stream?.use { from ->
                val piece = ByteArray(16 * 1024)
                while (true) {
                    val count = from.read(piece)
                    if (count < 0) break
                    got.write(piece, 0, count)
                    if (got.size() > MOST) throw IOException("too long")
                }
            }
            val fields = connection.headerFields.filterKeys { it != null }
            val said = fields.filterKeys { it.lowercase() !in unsaid }.mapValues { it.value.joinToString(", ") }
            val cookies = fields.filterKeys { it.equals("Set-Cookie", ignoreCase = true) }.values.flatten()
            return AppServer.Answer(status, Json.map(got.toString("UTF-8")), cookies, said, got.toByteArray())
        } catch (_: RuntimeException) {
            throw IOException("not sent")
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val PATIENCE = 20_000
        const val MOST = 4 * 1024 * 1024

        /** Not for the page, or no longer true of what was read. */
        val unsaid = setOf("set-cookie", "set-cookie2", "content-encoding", "content-length", "transfer-encoding", "connection", "keep-alive")
    }
}
