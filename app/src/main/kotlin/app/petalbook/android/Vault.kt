package app.petalbook.android

import android.content.Context
import android.os.Build
import android.security.KeyStoreException
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.util.Properties
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Bytes that nobody but the app can read. */
interface Sealed {
    /** What is there can never be read again: its key is gone, or it was damaged or brought from another device. */
    class Useless : Exception()

    /** Null: nothing is there. An [IOException]: not now, which says nothing of what is there. */
    fun read(): ByteArray?

    /** It is on the disk when this returns, whole, or else what was there before. */
    fun write(bytes: ByteArray)

    /** Needs no key. */
    fun delete()
}

/**
 * What the app keeps of the sign-in: Core's docs/design/milestones/native-sign-in.md §5.6. All of it is one file, so that each
 * step is there whole or not at all, whenever the app is ended.
 */
class Vault(private val file: Sealed) {
    /** Not a data class: its text would have the tokens in it. */
    class Held(
        /** The id the server has for this device. Kept after a sign-out: the server then knows the device again. */
        val device: String? = null,
        /** Whose sign-in it is or was, where the server said it. */
        val user: String? = null,
        val refresh: String? = null,
        /** Whose stored data may still be on this device although somebody else has signed in since. */
        val leftover: String? = null,
        /** Only there to be ended on the server: [TOKEN] or [SESSION], and what it is. */
        val revoke: List<String> = emptyList(),
    ) {
        fun with(device: String? = this.device, user: String? = this.user, refresh: String? = this.refresh, leftover: String? = this.leftover, revoke: List<String> = this.revoke) =
            Held(device, user, refresh, leftover, revoke.distinct())
    }

    /** What is of no use is as nothing: nobody is signed in. It stays where it is until something else is written. */
    @Synchronized fun read(): Held {
        val bytes = try { file.read() } catch (_: Sealed.Useless) { null } ?: return Held()
        val all = Properties()
        try { all.load(ByteArrayInputStream(bytes)) } catch (_: IllegalArgumentException) { return Held() }
        val count = all.getProperty("revoke")?.toIntOrNull() ?: 0
        return Held(all.getProperty("device"), all.getProperty("user"), all.getProperty("refresh"), all.getProperty("leftover"), (0 until count).mapNotNull { all.getProperty("revoke.$it") })
    }

    @Synchronized fun change(change: (Held) -> Held): Held {
        val new = change(read())
        val all = Properties()
        for ((name, value) in listOf("device" to new.device, "user" to new.user, "refresh" to new.refresh, "leftover" to new.leftover)) value?.let { all.setProperty(name, it) }
        all.setProperty("revoke", new.revoke.size.toString())
        new.revoke.forEachIndexed { at, one -> all.setProperty("revoke.$at", one) }
        file.write(ByteArrayOutputStream().also { all.store(it, null) }.toByteArray())
        return new
    }

    @Synchronized fun delete() = file.delete()

    companion object {
        const val TOKEN = "token:"
        const val SESSION = "session:"
    }
}

/**
 * A file under a key that the Android Keystore holds and never gives out. The key asks for no fingerprint and no lock screen, so
 * that it stays when the person changes those. The file is where no backup looks; brought to another device all the same, it is of no use.
 */
class KeystoreFile(context: Context, name: String, private val belongs: String) : Sealed {
    private val file = AtomicFile(File(context.noBackupFilesDir, name))
    private val alias = name

    override fun read(): ByteArray? {
        val all = try { file.readFully() } catch (_: FileNotFoundException) { return null }
        if (all.size <= IV) throw Sealed.Useless()
        return guarded {
            val key = key() ?: throw Sealed.Useless()
            cipher().run {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG, all, 0, IV))
                updateAAD(belongs.toByteArray())
                doFinal(all, IV, all.size - IV)
            }
        }
    }

    override fun write(bytes: ByteArray) {
        val sealed = try {
            guarded { seal(key() ?: make(), bytes) }
        } catch (_: Sealed.Useless) {
            // A key that is of no use would be in the way for ever.
            try { guarded { store().deleteEntry(alias); seal(make(), bytes) } } catch (_: Sealed.Useless) { throw IOException("no key") }
        }
        val stream = file.startWrite()
        try { stream.write(sealed) } catch (e: IOException) {
            file.failWrite(stream)
            throw e
        }
        file.finishWrite(stream)
        // It says nothing when it could not be written.
        if (!try { file.readFully() } catch (_: IOException) { null }.contentEquals(sealed)) throw IOException("not written")
    }

    override fun delete() {
        file.delete()
        if (file.baseFile.exists()) throw IOException("not deleted")
    }

    private fun seal(key: SecretKey, bytes: ByteArray) = cipher().run {
        init(Cipher.ENCRYPT_MODE, key)
        updateAAD(belongs.toByteArray())
        iv + doFinal(bytes)
    }

    /** The keystore is a service of the system's, and can fail for a moment: that is no reason to give up what is there. */
    private fun <T> guarded(work: () -> T): T = try { work() } catch (e: GeneralSecurityException) {
        if (isPassing(e)) throw IOException("the keystore does not answer") else throw Sealed.Useless()
    } catch (_: java.security.ProviderException) {
        throw IOException("the keystore does not answer")
    }

    private fun isPassing(e: Throwable) = Build.VERSION.SDK_INT >= 33 && generateSequence(e) { it.cause }.take(5).any { it is KeyStoreException && it.isTransientFailure }

    private fun cipher() = Cipher.getInstance("AES/GCM/NoPadding")
    private fun store() = KeyStore.getInstance(STORE).apply { load(null) }
    private fun key() = store().getKey(alias, null) as SecretKey?

    private fun make(): SecretKey = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).run {
        init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
        generateKey()
    }

    private companion object {
        const val STORE = "AndroidKeyStore"
        const val IV = 12
        const val TAG = 128
    }
}
