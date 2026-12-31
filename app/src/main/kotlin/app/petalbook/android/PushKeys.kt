package app.petalbook.android

import java.math.BigInteger
import java.security.AlgorithmParameters
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.SecureRandom
import java.security.interfaces.ECPrivateKey
import java.security.interfaces.ECPublicKey
import java.security.spec.ECFieldFp
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPrivateKeySpec
import java.security.spec.ECPublicKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * What the server seals the details of a notice for: Core's docs/api.md, "Sealing". A pair of keys and a secret of one sign-in on this device; they are
 * never in a text or a log. The keystore cannot hold them itself before Android 12, so they lie in a [SealedFile] under a key of its.
 */
class PushKeys private constructor(private val private: ByteArray, val public: ByteArray, val auth: ByteArray) {
    fun bytes() = private + public + auth

    /** The plain text of one message of RFC 8291. Null: it is not for these keys, or not whole. */
    fun open(sealed: ByteArray): ByteArray? {
        // One record alone: salt, its size, the length of the sender's key and the key, and then all there is.
        if (sealed.size < HEAD + TAG + 1 || sealed[20].toInt() != POINT) return null
        val size = BigInteger(1, sealed.copyOfRange(16, 20)).toLong()
        if (sealed.size - HEAD > size) return null
        val sender = sealed.copyOfRange(21, HEAD)
        return try {
            val shared = KeyAgreement.getInstance("ECDH").run {
                init(KeyFactory.getInstance("EC").generatePrivate(ECPrivateKeySpec(BigInteger(1, private), curve)))
                doPhase(KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(point(sender) ?: return null, curve)), true)
                generateSecret()
            }
            val secret = derived(auth, shared, "WebPush: info\u0000".toByteArray() + public + sender, 32)
            val salt = sealed.copyOfRange(0, 16)
            val plain = Cipher.getInstance("AES/GCM/NoPadding").run {
                init(Cipher.DECRYPT_MODE, SecretKeySpec(derived(salt, secret, "Content-Encoding: aes128gcm\u0000".toByteArray(), 16), "AES"),
                    GCMParameterSpec(TAG * 8, derived(salt, secret, "Content-Encoding: nonce\u0000".toByteArray(), 12)))
                doFinal(sealed, HEAD, sealed.size - HEAD)
            }
            val end = plain.indexOfLast { it.toInt() != 0 }
            if (end < 0 || plain[end].toInt() != LAST) null else plain.copyOf(end)
        } catch (_: GeneralSecurityException) { null } catch (_: RuntimeException) { null }
    }

    /** The name under which the server puts [of] in a message (`c` and `t`). */
    fun mark(of: String) = mac(auth, of.toByteArray()).copyOf(8).joinToString("") { "%02x".format(it) }

    companion object {
        private const val POINT = 65
        private const val HEAD = 21 + POINT
        private const val TAG = 16
        /** Before the zeros at the end of the last record. */
        private const val LAST = 2

        private val curve: ECParameterSpec by lazy { AlgorithmParameters.getInstance("EC").run { init(ECGenParameterSpec("secp256r1")); getParameterSpec(ECParameterSpec::class.java) } }

        fun make(): PushKeys {
            val pair = KeyPairGenerator.getInstance("EC").run { initialize(ECGenParameterSpec("secp256r1")); generateKeyPair() }
            val public = (pair.public as ECPublicKey).w
            return PushKeys(number((pair.private as ECPrivateKey).s), byteArrayOf(4) + number(public.affineX) + number(public.affineY), ByteArray(16).also(SecureRandom()::nextBytes))
        }

        /** Null: it is none. */
        fun of(bytes: ByteArray) = if (bytes.size != 32 + POINT + 16) null else PushKeys(bytes.copyOf(32), bytes.copyOfRange(32, 32 + POINT), bytes.copyOfRange(32 + POINT, bytes.size))

        fun text(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        fun bytes(text: String): ByteArray? = try { Base64.getUrlDecoder().decode(text) } catch (_: IllegalArgumentException) { null }

        private fun number(of: BigInteger) = of.toByteArray().let { if (it.size >= 32) it.copyOfRange(it.size - 32, it.size) else ByteArray(32 - it.size) + it }

        /** Null: it is not on the curve, and would say something of the private key. */
        private fun point(bytes: ByteArray): ECPoint? {
            if (bytes[0].toInt() != 4) return null
            val x = BigInteger(1, bytes.copyOfRange(1, 33))
            val y = BigInteger(1, bytes.copyOfRange(33, POINT))
            val p = (curve.curve.field as ECFieldFp).p
            val isOn = x < p && y < p && (y * y - (x * x * x + curve.curve.a * x + curve.curve.b)).mod(p).signum() == 0
            return if (isOn) ECPoint(x, y) else null
        }

        private fun mac(key: ByteArray, bytes: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); doFinal(bytes) }
        /** HKDF with SHA-256, for at most 32 bytes. */
        private fun derived(salt: ByteArray, secret: ByteArray, info: ByteArray, length: Int) = mac(mac(salt, secret), info + 1.toByte()).copyOf(length)
    }
}
