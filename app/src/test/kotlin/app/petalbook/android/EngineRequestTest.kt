package app.petalbook.android

import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URL
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineRequestTest {
    private val socket = ServerSocket(0, 5, InetAddress.getLoopbackAddress())
    private var asked = ""

    /** Answers once, with what it is given, after it has read the head and as many bytes. */
    private fun answers(text: String, reads: Int = 0) = thread {
        try {
            socket.accept().use { one ->
                val from = one.getInputStream()
                val got = StringBuilder()
                while (!got.endsWith("\r\n\r\n")) got.append(from.read().also { if (it < 0) return@use }.toChar())
                repeat(reads) { got.append(from.read().toChar()) }
                asked = got.toString()
                one.getOutputStream().run { write(text.toByteArray()); flush() }
            }
        } catch (_: IOException) {}
    }
    private fun request(method: String = "GET", length: Long = 0) = EngineRequest({ it.openConnection() }, method, "http://127.0.0.1:${socket.localPort}/api/sync/x", mapOf("Authorization" to "Bearer t"), length)
    private fun EngineRequest.rest(): String {
        val all = StringBuilder()
        while (true) all.append(read().also { if (it.isEmpty()) return all.toString() }.decodeToString())
    }
    private fun parts(vararg parts: String): () -> ByteArray {
        val left = parts.toMutableList()
        return { left.removeFirstOrNull()?.toByteArray() ?: ByteArray(0) }
    }

    @After fun over() = socket.close()

    @Test fun readWithItsHeadAndWithoutItsCookies() {
        answers("HTTP/1.1 200 OK\r\nContent-Length: 5\r\nPetalBook-API: 1\r\nSet-Cookie: a=b\r\n\r\nhello")
        val request = request()
        val head = request.begin(parts())
        assertEquals(200, head.status)
        assertEquals("1", head.headers["PetalBook-API"])
        assertTrue(head.headers.keys.none { it.equals("Set-Cookie", ignoreCase = true) })
        assertEquals("hello", request.rest())
        assertTrue(asked, asked.startsWith("GET /api/sync/x HTTP/1.1") && "Authorization: Bearer t" in asked && "Cookie" !in asked)
        request.stop()
    }

    @Test fun aRedirectIsAnAnswerAndNotFollowed() {
        answers("HTTP/1.1 302 Found\r\nLocation: http://127.0.0.1:1/\r\nContent-Length: 0\r\n\r\n")
        assertEquals(302, request().begin(parts()).status)
    }

    @Test fun whatIsSentGoesInParts() {
        answers("HTTP/1.1 201 Created\r\nContent-Length: 0\r\n\r\n", reads = 6)
        assertEquals(201, request("POST", 6).begin(parts("abc", "def")).status)
        assertTrue(asked, "Content-Length: 6" in asked && asked.endsWith("abcdef"))
        answers("HTTP/1.1 200 OK\r\nContent-Length: 0\r\n\r\n", reads = 16)
        request("POST", -1).begin(parts("abc", "def"))
        assertTrue(asked, "chunked" in asked)
    }

    @Test fun aRefusalHasItsText() {
        answers("HTTP/1.1 403 Forbidden\r\nContent-Length: 2\r\n\r\n{}")
        val request = request()
        assertEquals(403, request.begin(parts()).status)
        assertEquals("{}", request.rest())
    }

    /** Else a part of a space would be taken for all of it. */
    @Test fun anAnswerThatBreaksOffIsAnErrorAndNotItsEnd() {
        answers("HTTP/1.1 200 OK\r\nContent-Length: 50\r\n\r\nhello")
        val request = request()
        request.begin(parts())
        assertThrows(IOException::class.java) { request.rest() }
    }

    /** That a read which waits ends too is Android's doing, and is seen on a device alone. */
    @Test fun stoppedBeforeItBegins() {
        val request = request()
        request.stop()
        assertThrows(IOException::class.java) { request.begin(parts()) }
    }

    @Test fun anErrorSaysNothingOfTheAddress() {
        val request = EngineRequest({ URL("mailto:secret").openConnection() }, "GET", "http://x/secret", emptyMap(), 0)
        assertFalse("secret" in runCatching { request.begin(parts()) }.exceptionOrNull()!!.message.orEmpty())
    }
}
