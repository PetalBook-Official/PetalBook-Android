package app.petalbook.android

import org.junit.Assert.assertEquals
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
        for (text in listOf("http://app.example", "https://app.example/", "https://app.example:8443", "https://App.example", "app.example", "")) {
            assertTrue(text, runCatching { Origin(text) }.isFailure)
        }
    }
}
