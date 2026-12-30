package app.petalbook.android

import android.annotation.SuppressLint
import android.os.Build
import android.security.KeyStoreException
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.util.UUID
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Keys by name, which nobody gets to see. An [IOException]: it did not work, and nothing says that it never will. */
interface Keys {
    /** It never will. */
    class Lost : Exception()

    fun make(name: String)
    fun seal(name: String, bytes: ByteArray, belongs: ByteArray): ByteArray
    fun open(name: String, sealed: ByteArray, belongs: ByteArray): ByteArray
    fun delete(name: String)
}

/** A file under a key of [keys]. It names its key, so that one which is of no use can be left behind with what it sealed. */
class SealedFile(private val folder: File, private val name: String, belongs: String, private val keys: Keys) : Sealed {
    private val file = File(folder, name)
    private val word = File(folder, "$name.left")
    private val belongs = belongs.toByteArray()

    private class Content(val key: String, val sealed: ByteArray)

    private fun content(file: File): Content? {
        val all = try { file.readBytes() } catch (_: FileNotFoundException) { return null }
        val end = all.indexOf('\n'.code.toByte())
        // What names no key of ours was damaged.
        val key = if (end > 0) all.decodeToString(0, end) else ""
        return if (key.startsWith("$name.")) Content(key, all.copyOfRange(end + 1, all.size)) else throw Sealed.Useless()
    }

    override fun read(): ByteArray? {
        val it = content(file) ?: return null
        fun open() = try { keys.open(it.key, it.sealed, belongs) } catch (_: Keys.Lost) { throw Sealed.Useless() }
        return try { open() } catch (_: IOException) {
            // The keystore may be silent for a moment, or this one key be broken, which not every Android says. A new key tells which.
            tryNewKey()
            try { open() } catch (_: IOException) { throw Sealed.Useless() }
        }
    }

    private fun tryNewKey() {
        val key = newKey()
        try { sealed(key, byteArrayOf(1)) } finally { drop(key) }
    }

    // An answer that a key is lost says nothing of the file, where the key is new or not wanted any more.
    private fun newKey() = "$name.${UUID.randomUUID()}".also { try { keys.make(it) } catch (_: Keys.Lost) { throw IOException("no new key") } }
    private fun drop(key: String) { try { keys.delete(key) } catch (_: IOException) {} catch (_: Keys.Lost) {} }

    /** And can be opened again: a key that is broken may show only then. */
    private fun sealed(key: String, bytes: ByteArray): ByteArray = try {
        keys.seal(key, bytes, belongs).also { if (!keys.open(key, it, belongs).contentEquals(bytes)) throw IOException("the key does not open what it sealed") }
    } catch (_: Keys.Lost) { throw IOException("the key is gone") }

    override fun write(bytes: ByteArray) {
        val old = try {
            read()
            content(file)?.key
        } catch (_: Sealed.Useless) { null }
        val key = old ?: newKey()
        try {
            val all = "$key\n".toByteArray() + sealed(key, bytes)
            // A copy: at no moment is there neither.
            if (old == null && file.exists()) store(File(folder, "$name.aside.${UUID.randomUUID()}"), file.readBytes())
            store(file, all)
        } catch (e: IOException) {
            if (old == null) drop(key)
            throw e
        }
    }

    private fun store(file: File, bytes: ByteArray) {
        val new = File(folder, "$name.new")
        FileOutputStream(new).use {
            it.write(bytes)
            it.fd.sync()
        }
        Files.move(new.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        if (!file.readBytes().contentEquals(bytes)) throw IOException("not written")
    }

    override fun aside(take: (ByteArray) -> Unit) {
        val own = try { content(file)?.key } catch (_: Sealed.Useless) { null }
        for (one in folder.listFiles { it: File -> it.name.startsWith("$name.aside.") }.orEmpty()) {
            val it = try { content(one) } catch (_: Sealed.Useless) { null }
            if (it != null) take(try { keys.open(it.key, it.sealed, belongs) } catch (_: Keys.Lost) { null } catch (_: IOException) { continue } ?: ByteArray(0))
            if (one.delete() && it != null && it.key != own) drop(it.key)
        }
    }

    override fun delete() {
        file.delete()
        if (file.exists()) throw IOException("not deleted")
    }

    /** With the key, so that what may still lie somewhere on the disk is of no use. Nothing of it is set aside. */
    fun destroy() {
        val key = try { content(file)?.key } catch (_: Sealed.Useless) { null } catch (_: IOException) { null }
        file.delete()
        key?.let(::drop)
    }

    override var left: Sealed.Left?
        get() = if (!word.exists()) null else if (word.length() > 0) Sealed.Left.KEEPS_STORED else Sealed.Left.ALL
        set(value) {
            if (value != null) return store(word, if (value == Sealed.Left.KEEPS_STORED) byteArrayOf(1) else ByteArray(0))
            word.delete()
            if (word.exists()) throw IOException("not deleted")
        }
}

/**
 * Keys that the Android Keystore holds and never gives out. They ask for no fingerprint and no lock screen, so that they stay
 * when the person changes those.
 */
object KeystoreKeys : Keys {
    private const val STORE = "AndroidKeyStore"
    private const val IV = 12
    private const val TAG = 128

    override fun make(name: String): Unit = guarded {
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).run {
            init(KeyGenParameterSpec.Builder(name, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
            generateKey()
        }
    }

    override fun seal(name: String, bytes: ByteArray, belongs: ByteArray): ByteArray = guarded {
        cipher().run {
            init(Cipher.ENCRYPT_MODE, key(name))
            updateAAD(belongs)
            iv + doFinal(bytes)
        }
    }

    override fun open(name: String, sealed: ByteArray, belongs: ByteArray): ByteArray = guarded {
        if (sealed.size <= IV) throw Keys.Lost()
        cipher().run {
            init(Cipher.DECRYPT_MODE, key(name), GCMParameterSpec(TAG, sealed, 0, IV))
            updateAAD(belongs)
            doFinal(sealed, IV, sealed.size - IV)
        }
    }

    override fun delete(name: String): Unit = guarded { store().deleteEntry(name) }

    private fun cipher() = Cipher.getInstance("AES/GCM/NoPadding")
    private fun store() = KeyStore.getInstance(STORE).apply { load(null) }
    private fun key(name: String) = store().getKey(name, null) as SecretKey? ?: throw Keys.Lost()

    fun <T> guarded(work: () -> T): T = try { work() } catch (e: GeneralSecurityException) {
        if (isLost(e)) throw Keys.Lost() else throw IOException("the keystore does not answer")
    } catch (_: RuntimeException) {
        // A ProviderException, or an IllegalStateException where Android's service itself is away.
        throw IOException("the keystore does not answer")
    }

    /** A [KeyStoreException]'s number: this key, and not the whole keystore. */
    @SuppressLint("InlinedApi") // Only their numbers.
    fun isGone(code: Int) = code == KeyStoreException.ERROR_KEY_DOES_NOT_EXIST || code == KeyStoreException.ERROR_KEY_CORRUPTED

    /** Only what says so. Android calls it lasting, too, when its keystore is gone for a moment; before 13 it says nothing of that. */
    private fun isLost(e: Throwable) = generateSequence(e) { it.cause }.take(5).any {
        it is AEADBadTagException || it is KeyPermanentlyInvalidatedException || Build.VERSION.SDK_INT >= 33 && it is KeyStoreException && isGone(it.numericErrorCode)
    }
}
