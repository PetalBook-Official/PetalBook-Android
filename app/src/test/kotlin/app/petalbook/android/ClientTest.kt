package app.petalbook.android

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ClientTest {
    /** Core's docs/design/apps.md §7.1: a server that has a lowest version takes any other form for too old. */
    @Test fun theVersionIsOneThatAServerCanCompare() {
        assertTrue(BuildConfig.VERSION_NAME, Client.isVersion(BuildConfig.VERSION_NAME))
        for (good in listOf("1", "1.2.3.4", "0.1.0-test", "0.4.0-beta.1")) assertTrue(good, Client.isVersion(good))
        for (bad in listOf("", "1.2.3.4.5", "v1", "1.", "1.0 test", "1.0-", "1.0+3", "unknown", "0.1.0-" + "a".repeat(27))) assertTrue(bad, !Client.isVersion(bad))
    }

    @Test fun everyRequestSaysTheApp() {
        val sent = mutableMapOf<String, String>()
        val server = HttpServer("https://a.test", Client("1.2.3")) { object : HttpURLConnection(it) {
            override fun setRequestProperty(key: String, value: String) { sent[key] = value }
            // Said by then, and that is all there is to see.
            override fun getResponseCode() = throw IOException("no network")
            override fun connect() {}
            override fun disconnect() {}
            override fun usingProxy() = false
        } }
        fun said(vararg headers: Pair<String, String>): String {
            sent.clear()
            assertThrows(IOException::class.java) { server.send("GET", "/api/session", mapOf(*headers), null) }
            return sent.entries.single { it.key.equals(Client.HEADER, ignoreCase = true) }.value
        }
        val own = "android/1.2.3 (os android)"
        assertEquals(own, said())
        // The page's own request says more of the same app. It is believed in nothing else.
        assertEquals("android/1.2.3 (os android; bridge 1; web abc)", said("petalbook-client" to "android/1.2.3 (os android; bridge 1; web abc)"))
        for (other in listOf("android/unknown (os android; bridge 1; web abc)", "android/1.2.30 (os android)", "android/9 (os android)", "web/abc (os android)", "")) assertEquals(other, own, said("PetalBook-Client" to other))
    }
}
