package app.petalbook.android.update

import app.petalbook.android.Json
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URL
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.util.Base64

/** Signs lists as the owner's tool does, and serves them with the packages: over HTTP, as only the tests may. */
class Publisher : AutoCloseable {
    val key = newKey()
    val files = mutableMapOf<String, ByteArray>()
    /** Answers in place of the files. */
    val answers = mutableMapOf<String, (HttpExchange) -> Unit>()
    /** Path and `Range`. */
    val asked = mutableListOf<Pair<String, String?>>()
    val headers = mutableListOf<Map<String, String>>()
    private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
        createContext("/") { one ->
            val name = one.requestURI.path.removePrefix("/")
            synchronized(asked) {
                asked += name to one.requestHeaders.getFirst("Range")
                headers += one.requestHeaders.entries.associate { it.key.lowercase() to it.value.joinToString() }
            }
            one.use { answers[name]?.invoke(one) ?: serve(one, files[name]) }
        }
        start()
    }

    fun connect(url: String) = URL(url.replace(ADDRESS, "http://127.0.0.1:${server.address.port}")).openConnection() as HttpURLConnection

    fun serve(one: HttpExchange, all: ByteArray?, knowsRanges: Boolean = true) {
        val from = one.requestHeaders.getFirst("Range")?.takeIf { knowsRanges }?.removePrefix("bytes=")?.removeSuffix("-")?.toInt()
        if (all == null) return one.sendResponseHeaders(404, -1)
        if (from == null) one.sendResponseHeaders(200, all.size.toLong()) else {
            one.responseHeaders.add("Content-Range", "bytes $from-${all.size - 1}/${all.size}")
            one.sendResponseHeaders(206, (all.size - from).toLong())
        }
        one.responseBody.write(all, from ?: 0, all.size - (from ?: 0))
    }

    /** Sends the first [count] bytes of what it says is all of it, and breaks off. */
    fun breaksOff(name: String, count: Int) {
        answers[name] = { one ->
            val all = files.getValue(name)
            one.sendResponseHeaders(200, all.size.toLong())
            one.responseBody.write(all, 0, count)
            one.responseBody.flush()
        }
    }

    fun publish(serial: Long, vararg releases: Map<String, Any?>, by: KeyPair = key, domain: String = "petalbook-android-updates-v1\n", channel: String = "stable") {
        files["updates.json"] = envelope(Json.text(mapOf("v" to 1, "channel" to channel, "serial" to serial, "releases" to releases.toList())), by, domain).encodeToByteArray()
    }

    /** A release whose package is [bytes], which are served too. */
    fun release(code: Int, bytes: ByteArray, version: String = "1.$code.0", more: Map<String, Any?> = emptyMap()): Map<String, Any?> {
        val name = "PetalBook-$version-android.apk"
        files[name] = bytes
        return mapOf("version" to version, "code" to code, "date" to "2027-01-01", "packages" to listOf(mapOf("os" to "android", "name" to name, "size" to bytes.size, "sha512" to hash(bytes), "system" to 30) + more))
    }

    override fun close() = server.stop(0)

    companion object {
        const val ADDRESS = "https://updates.test/apps"
        fun newKey(): KeyPair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
        /** The last 32 bytes of the form that Java writes. */
        fun raw(key: KeyPair) = key.public.encoded.takeLast(32).toByteArray()
        fun hash(bytes: ByteArray) = MessageDigest.getInstance("SHA-512").digest(bytes).joinToString("") { "%02x".format(it) }
        fun sign(bytes: ByteArray, by: KeyPair): ByteArray = Signature.getInstance("Ed25519").run { initSign(by.private); update(bytes); sign() }
        fun envelope(signed: String, by: KeyPair, domain: String = "petalbook-android-updates-v1\n") =
            Json.text(mapOf("signed" to signed, "signatures" to listOf(Base64.getEncoder().encodeToString(sign((domain + signed).encodeToByteArray(), by)))))
    }
}
