package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OriginTest {
    private val origin = Origin("https://app.example")

    @Test fun ourAddressIsInside() {
        for (url in listOf("https://app.example", "https://app.example/", "https://app.example:443/p/1?q#f", "HTTPS://App.Example/x", "https://app.example?x")) {
            assertEquals(url, Origin.Place.INSIDE, origin.place(url))
        }
    }

    @Test fun otherSitesAreOutside() {
        for (url in listOf("http://app.example/", "https://app.example:8443/", "https://app.example.evil.test/", "https://evil.test/app.example", "https://evil.test\\@app.example/", "mailto:a@b.test", "https://[::1]/")) {
            assertEquals(url, Origin.Place.OUTSIDE, origin.place(url))
        }
    }

    @Test fun restGoesNowhere() {
        for (url in listOf("", "/p/1", "javascript:alert(1)", "file:///etc/hosts", "content://x/y", "intent://x#Intent;end", "blob:https://app.example/1", "data:text/html,x",
            "https://user@app.example/", "https://app.example:x@evil.test/", "https:///x", "https://app.example/a b", "https://app.example/\n", "https://app.example/" + "x".repeat(4096))) {
            assertEquals(url, Origin.Place.NOWHERE, origin.place(url))
        }
    }

    @Test fun onlyAPlainHttpsAddressIsAnOrigin() {
        for (text in listOf("http://app.example", "https://app.example/", "https://app.example:443", "https://app.example:08443", "https://app.example:0", "https://app.example:65536", "https://app.example:", "https://a@app.example", "https://App.example", "app.example", "")) {
            assertTrue(text, runCatching { Origin(text) }.isFailure)
        }
    }

    @Test fun aPortBelongsToTheAddress() {
        val origin = Origin("https://app.example:8443")
        for (url in listOf("https://app.example:8443", "https://APP.example:8443/api/x")) assertEquals(url, Origin.Place.INSIDE, origin.place(url))
        for (url in listOf("https://app.example/", "https://app.example:443/", "https://app.example:84430/", "http://app.example:8443/")) assertEquals(url, Origin.Place.OUTSIDE, origin.place(url))
    }

    @Test fun ourHostAtAnotherPortIsBesideUs() {
        for (url in listOf("https://app.example:8443/x.png", "http://app.example/", "https://App.Example:1")) assertTrue(url, origin.isBeside(url))
        for (url in listOf("https://app.example/x", "https://app.example:443", "https://www.app.example:8443/", "https://evil.test:8443/", "data:image/png,x")) assertFalse(url, origin.isBeside(url))
    }

    @Test fun onlyTheBuiltInAddressMakesARelease() {
        assertEquals("release", Origin.channel(isDebug = false, isOfficial = true))
        assertEquals("test", Origin.channel(isDebug = false, isOfficial = false))
        assertEquals("development", Origin.channel(isDebug = true, isOfficial = true))
    }

    @Test fun anAddressOfOursIsWrittenAnew() {
        for (own in listOf("https://app.petalbook.test", "https://app.petalbook.test:8443")) {
            val origin = Origin(own)
            assertEquals("$own/api/a?b=1", origin.own("$own/api/a?b=1#c"))
            assertEquals("$own/api/a", origin.own(own.uppercase() + "/api/a"))
            assertEquals("$own/?x", origin.own("$own?x"))
            assertEquals("$own/", origin.own("$own#/api/x"))
            for (other in listOf("https://app.petalbook.test:444/api/a", "http://app.petalbook.test/api/a", "https://app.petalbook.test@evil.test/api/a", "https://evil.test/https://app.petalbook.test/api", "https://app.petalbook.test.evil.test/a", "/api/a", "blob:$own/x", ""))
                assertEquals(other, null, origin.own(other))
            // A browser reads "\\" as "/": it is our host, and stays so.
            assertEquals("$own/", origin.own("$own\\@evil.test/"))
        }
    }

    @Test fun whereARequestComesFrom() {
        val own = Origin("https://app.petalbook.test")
        assertTrue(own.isOwn(emptyMap()))
        assertTrue(own.isOwn(mapOf("Origin" to "https://app.petalbook.test", "referer" to "https://app.petalbook.test/s/x")))
        for ((name, value) in listOf("Origin" to "null", "origin" to "https://app.petalbook.test:444", "Referer" to "https://else.test/", "Referer" to "http://app.petalbook.test/")) assertFalse(own.isOwn(mapOf(name to value)))
    }
}
