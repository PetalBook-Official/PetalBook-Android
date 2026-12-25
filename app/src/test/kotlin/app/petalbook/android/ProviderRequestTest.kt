package app.petalbook.android

import java.net.URLDecoder
import java.security.MessageDigest
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderRequestTest {
    private val request = ProviderRequest(OURS, "a1", "acme", "nora+x@example.com", null)
    private val asked = request.url.substringAfter('?').split('&').associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
    private val back = "$OURS/app/callback/android"
    private val state = asked.getValue("state")
    private val foreign = ProviderRequest.Answer.Foreign

    @Test fun theQuestion() {
        assertTrue(request.url.startsWith("$OURS/oauth/authorize?"))
        assertEquals(setOf("response_type", "client_id", "redirect_uri", "code_challenge", "code_challenge_method", "resource", "state", "attempt", "provider", "login_hint"), asked.keys)
        assertEquals(back, asked["redirect_uri"])
        assertEquals("$OURS/oauth/clients/android", asked["client_id"])
        assertEquals("nora+x@example.com", asked["login_hint"])
        assertEquals(Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(request.verifier.toByteArray())), asked["code_challenge"])
        assertTrue(state.length >= 43)
        assertFalse(request.verifier in request.url)
        assertNotEquals(request.verifier, ProviderRequest(OURS, "a1", "acme", null, null).verifier)
    }

    @Test fun theAnswer() {
        val answer = request.read("$back?code=c%2B1&state=$state&iss=https%3A%2F%2Fapp.petalbook.test")
        assertEquals("c+1", (answer as ProviderRequest.Answer.Code).code)
        assertEquals(ProviderRequest.Answer.Refused("access_denied"), request.read("$back?error=access_denied&state=$state&iss=$OURS"))
        assertEquals(ProviderRequest.Answer.Refused("expired"), request.read("$back?error=expired&iss=$OURS"))
    }

    /** Android gives the app any port of its host. Which one is right is said here. */
    @Test fun aServerWithAPortOfItsOwn() {
        val ours = "$OURS:8443"
        val one = ProviderRequest(ours, "a1", "acme", null, null)
        val state = one.url.substringAfter("&state=").substringBefore('&')
        assertTrue(one.read("$ours/app/callback/android?code=c&state=$state&iss=$ours") is ProviderRequest.Answer.Code)
        for (other in listOf(OURS, "$OURS:443", "$OURS:8444")) assertEquals(other, foreign, one.read("$other/app/callback/android?code=c&state=$state&iss=$ours"))
    }

    /** A page on the way may write the address anew. */
    @Test fun theOrderAndTheWritingOfThePartsDoNotMatter() {
        for (query in listOf("iss=https%3A%2F%2Fapp.petalbook.test&state=$state&code=c%2B1", "state=$state&code=c%2b1&iss=$OURS"))
            assertEquals("c+1", (request.read("$back?$query") as ProviderRequest.Answer.Code).code)
    }

    @Test fun whatWasNotAskedForIsNotTaken() {
        val good = "code=c&state=$state&iss=$OURS"
        for (address in listOf(
            "$back?code=c&state=${state.reversed()}&iss=$OURS", "$back?code=c&iss=$OURS", "$back?code=c&state=&iss=$OURS", "$back?code=c&state=$state",
            "$back?code=c&state=$state&iss=https://evil.test", "$back?code=c&state=$state&iss=$OURS/", "$back?state=$state&iss=$OURS", "$back?code=&state=$state&iss=$OURS",
            "$back?$good&code=d", "$back?$good&state=x", "$back?$good&iss=x", "$back?$good&error=a&error=b", "$back?error=access_denied&iss=$OURS",
            "$back/?$good", "$back/x?$good", "$back#?$good", "$back?$good#x", back, "$OURS:8443/app/callback/android?$good", "http://app.petalbook.test/app/callback/android?$good",
            "https://x@app.petalbook.test/app/callback/android?$good", "https://app.petalbook.test.evil.test/app/callback/android?$good", "$OURS/app/callback/ios?$good", "petalbook://callback?$good", "$back?%zz", "", "$back?$good&x=" + "y".repeat(5000),
        )) assertEquals(address, foreign, request.read(address))
        // Of another question.
        assertEquals(foreign, ProviderRequest(OURS, "a1", "acme", null, null).read("$back?$good"))
    }
}
