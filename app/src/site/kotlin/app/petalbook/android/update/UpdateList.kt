package app.petalbook.android.update

import app.petalbook.android.Json
import com.google.crypto.tink.subtle.Ed25519Verify
import java.security.GeneralSecurityException
import java.util.Base64

/** Not to be believed: the signature, the form, the serial, the hash or the package itself is wrong. */
class Refused(why: String) : Exception(why)

/** One package of one version. [system]: the lowest API level it runs on. [abi]: of its machine code; null is any. */
data class Offer(val code: Long, val version: String, val name: String, val size: Long, val sha512: String, val system: Int = 1, val abi: String? = null) {
    /** For what is not tried again: a version that is put right under the same number is another one. */
    val id get() = "$code $sha512"
}

/** The signed list of releases, and what is believed of it: docs/updates.md. */
class UpdateList(val serial: Long, val offers: List<Offer>) {
    /** The newest above [running] that suits this device, but for those [left] out. */
    fun choose(running: Long, system: Int, abis: List<String>, left: List<String> = emptyList()) =
        offers.filter { it.code > running && it.system <= system && (it.abi == null || it.abi in abis) && it.id !in left }.maxByOrNull { it.code }

    companion object {
        const val MOST = 1024 * 1024
        /** One a day for 2700 years. A larger one is a mistake, and an app that took it would refuse every list after it. */
        const val MOST_SERIAL = 1_000_000L
        private const val MOST_PACKAGE = 1024L * 1024 * 1024
        /** Not the desktop's: a list of one app is never one of the other. */
        private const val DOMAIN = "petalbook-android-updates-v1\n"
        private val VERSION = Regex("(0|[1-9][0-9]{0,8})(\\.(0|[1-9][0-9]{0,8})){2}")
        private val CANDIDATE = Regex("(0|[1-9][0-9]{0,8})(\\.(0|[1-9][0-9]{0,8})){2}(-rc\\.[1-9][0-9]{0,8})?")
        private val NAME = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,199}")
        private val HASH = Regex("[0-9a-f]{128}")
        private val ABI = Regex("[a-z0-9_-]{1,32}")

        fun signedBytes(text: String) = (DOMAIN + text).encodeToByteArray()

        /** Reads a list that one of the [keys] has signed, each the 32 bytes of an Ed25519 public key, for this [channel]: `stable`, or `beta` with the candidates. */
        fun read(text: String, keys: List<ByteArray>, channel: String): UpdateList {
            val said = map(text) ?: throw Refused("the list is not JSON")
            val signed = said["signed"] as? String ?: throw Refused("the list has the wrong form")
            val signatures = said["signatures"] as? List<*> ?: throw Refused("the list has the wrong form")
            val bytes = signedBytes(signed)
            if (signatures.take(10).none { one -> one is String && keys.any { isSigned(bytes, one, it) } }) throw Refused("the list is not signed with a key of this app")
            val list = map(signed) ?: throw Refused("the signed list is not JSON")
            if (list["v"] != 1) throw Refused("the list is of another kind")
            if (list["channel"] != channel) throw Refused("the list is of another channel")
            val serial = whole(list["serial"], 1, MOST_SERIAL) ?: throw Refused("the list has no usable serial")
            val releases = list["releases"] as? List<*> ?: throw Refused("the list has the wrong form")
            return UpdateList(serial, releases.flatMap { release(it, if (channel == "beta") CANDIDATE else VERSION) })
        }

        private fun isSigned(bytes: ByteArray, signature: String, key: ByteArray) = try {
            Ed25519Verify(key).verify(Base64.getDecoder().decode(signature), bytes)
            true
        } catch (_: GeneralSecurityException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }

        private fun release(value: Any?, form: Regex): List<Offer> {
            val release = value as? Map<*, *> ?: throw Refused("a release has the wrong form")
            val version = (release["version"] as? String)?.takeIf(form::matches) ?: throw Refused("a release has no version")
            val code = whole(release["code"], 1, Int.MAX_VALUE.toLong()) ?: throw Refused("a release has no version code")
            return (release["packages"] as? List<*> ?: throw Refused("a release has no packages")).map {
                val one = it as? Map<*, *> ?: throw Refused("a package has the wrong form")
                if (one["os"] != "android") throw Refused("a package is of another system")
                Offer(
                    code, version,
                    name = (one["name"] as? String)?.takeIf(NAME::matches) ?: throw Refused("a package has no usable name"),
                    size = whole(one["size"], 1, MOST_PACKAGE) ?: throw Refused("a package has no usable size"),
                    sha512 = (one["sha512"] as? String)?.takeIf(HASH::matches) ?: throw Refused("a package has no hash"),
                    system = (whole(one["system"], 1, 10_000) ?: throw Refused("a package has no usable system version")).toInt(),
                    abi = one["arch"]?.let { arch -> (arch as? String)?.takeIf(ABI::matches) ?: throw Refused("a package has no usable architecture") },
                )
            }
        }

        private fun whole(value: Any?, from: Long, to: Long) = when (value) {
            is Int -> value.toLong()
            is Long -> value
            else -> null
        }?.takeIf { it in from..to }

        /** What is nested without end would end the app. */
        private fun map(text: String) = try { Json.map(text) } catch (_: StackOverflowError) { null }
    }
}
