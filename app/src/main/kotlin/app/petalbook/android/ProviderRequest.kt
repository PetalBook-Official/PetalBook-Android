package app.petalbook.android

import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** One question to a provider, and what its answer has to be: Core's docs/api.md, "A provider, in an app". */
class ProviderRequest(private val origin: String, attempt: String, provider: String, address: String?, invite: String?) {
    sealed interface Answer {
        /** Not to this question: anybody can open an address in the app. */
        data object Foreign : Answer
        class Code(val code: String) : Answer
        data class Refused(val code: String) : Answer
    }

    val verifier = random()
    private val state = random()
    private val callback = origin + CALLBACK
    val url = "$origin/oauth/authorize?" + AppServer.form(
        listOf(
            "response_type" to "code", "client_id" to "$origin/oauth/clients/android", "redirect_uri" to callback,
            "code_challenge" to coded(digest(verifier)), "code_challenge_method" to "S256", "resource" to "$origin/api/app",
            "state" to state, "attempt" to attempt, "provider" to provider,
        ) + listOfNotNull(address?.let { "login_hint" to it }, invite?.let { "invite" to it }),
    )

    fun read(answer: String): Answer {
        val said = parts(origin, answer) ?: return Answer.Foreign
        val error = said["error"]
        // The server no longer knows the sign-in, and so not its state.
        val given = said["state"] ?: return if (error == "expired") Answer.Refused(error) else Answer.Foreign
        if (!MessageDigest.isEqual(digest(given), digest(state))) return Answer.Foreign
        if (error != null) return Answer.Refused(error)
        return said["code"]?.takeIf { it.isNotEmpty() }?.let { Answer.Code(it) } ?: Answer.Foreign
    }

    companion object {
        const val CALLBACK = "/app/callback/android"

        /** What stands in [address], where that is exactly the server's way back into the app. Null: it is something else. */
        fun parts(origin: String, address: String): Map<String, String>? {
            if (address.length > Origin.MOST || !address.startsWith("$origin$CALLBACK?") || '#' in address) return null
            val all = try {
                address.substringAfter('?').split('&').map { URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('=', ""), "UTF-8") }
            } catch (_: IllegalArgumentException) { return null }
            if (all.groupBy { it.first }.any { it.value.size > 1 }) return null
            return all.toMap().takeIf { it["iss"] == origin }
        }

        private fun random() = coded(ByteArray(32).also(SecureRandom()::nextBytes))
        private fun digest(text: String) = MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
        private fun coded(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }
}
