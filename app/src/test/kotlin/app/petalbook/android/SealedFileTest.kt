package app.petalbook.android

import android.security.KeyStoreException
import java.io.File
import java.io.IOException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SealedFileTest {
    /** Keys as Android's: each can be gone, broken without a word, and all of them silent for a while. */
    private class FakeKeys : Keys {
        val there = mutableSetOf<String>()
        val broken = mutableSetOf<String>()
        var isSilent = false
        private fun check(name: String) {
            if (isSilent) throw IOException("silent")
            if (name !in there) throw Keys.Lost()
            if (name in broken) throw IOException("some error")
        }
        var isLosing = false
        override fun make(name: String) { if (isLosing) throw Keys.Lost(); if (isSilent) throw IOException("silent"); there += name }
        override fun seal(name: String, bytes: ByteArray, belongs: ByteArray): ByteArray { check(name); return belongs + name.toByteArray() + bytes.map { (it.toInt() xor 90).toByte() } }
        override fun open(name: String, sealed: ByteArray, belongs: ByteArray): ByteArray {
            check(name)
            val head = belongs + name.toByteArray()
            if (sealed.size < head.size || !sealed.copyOf(head.size).contentEquals(head)) throw Keys.Lost()
            return sealed.drop(head.size).map { (it.toInt() xor 90).toByte() }.toByteArray()
        }
        override fun delete(name: String) { if (isLosing) throw Keys.Lost(); if (isSilent) throw IOException("silent"); there -= name }
    }

    private val folder = File.createTempFile("vault", "").apply { delete(); mkdir() }
    @After fun away() { folder.deleteRecursively() }
    private val keys = FakeKeys()
    private var file = sealed()
    private fun sealed(belongs: String = OURS) = SealedFile(folder, "sign-in", belongs, keys)
    private fun write(text: String) = file.write(text.toByteArray())
    private fun read() = file.read()?.decodeToString()

    @Test fun whatIsWrittenIsThereAtTheNextStart() {
        assertNull(read())
        write("one")
        write("two")
        file = sealed()
        assertEquals("two", read())
        assertEquals(1, keys.there.size)
        assertFalse(folder.listFiles()!!.any { "two" in it.readText() })
    }

    @Test fun silenceChangesNothing() {
        write("one")
        keys.isSilent = true
        assertThrows(IOException::class.java) { read() }
        assertThrows(IOException::class.java) { write("two") }
        keys.isSilent = false
        assertEquals("one", read())
        assertEquals(1, keys.there.size)
    }

    @Test fun aKeyThatIsGoneOrBrokenForGoodIsNotSilence() {
        for (harm in listOf<() -> Unit>({ keys.broken += keys.there }, { keys.there.clear() })) {
            write("one")
            harm()
            // Not "no network" at every start from then on: whoever it was can sign in.
            assertThrows(Sealed.Useless::class.java) { read() }
            write("two")
            assertEquals("two", sealed().run { read()!!.decodeToString() })
        }
    }

    @Test fun whatCouldNotBeReadIsSetAsideAndComesBack() {
        write("one")
        keys.broken += keys.there
        write("two")
        val taken = mutableListOf<String>()
        file.aside { taken += it.decodeToString() }
        assertTrue(taken.isEmpty())
        keys.broken.clear()
        // Not away before it was taken.
        assertThrows(IOException::class.java) { file.aside { throw IOException() } }
        repeat(2) { file.aside { taken += it.decodeToString() } }
        assertEquals(listOf("one"), taken)
        assertEquals("two", read())
        assertEquals(1, keys.there.size)
    }

    @Test fun whatIsDamagedOrOfAnotherServerIsOfNoUse() {
        write("one")
        assertThrows(Sealed.Useless::class.java) { sealed("https://other.test").read() }
        val main = File(folder, "sign-in")
        for (bytes in listOf(ByteArray(0), byteArrayOf(10, 1, 2), main.readBytes().copyOf(60))) {
            main.writeBytes(bytes)
            assertThrows(Sealed.Useless::class.java) { read() }
        }
        write("two")
        assertEquals("two", read())
        file.aside { }
        assertTrue(folder.listFiles()!!.none { "aside" in it.name })
    }

    @Test fun onlyWhatNamesTheKeyMeansThatItIsGone() {
        assertTrue(KeystoreKeys.isGone(KeyStoreException.ERROR_KEY_DOES_NOT_EXIST))
        assertTrue(KeystoreKeys.isGone(KeyStoreException.ERROR_KEY_CORRUPTED))
        for (code in listOf(KeyStoreException.ERROR_KEYSTORE_FAILURE, KeyStoreException.ERROR_INTERNAL_SYSTEM_ERROR, KeyStoreException.ERROR_KEYMINT_FAILURE, KeyStoreException.ERROR_OTHER, 0)) assertFalse(KeystoreKeys.isGone(code))
    }

    @Test fun aNewKeyThatIsLostAtOnceIsOnlyAFailure() {
        keys.isLosing = true
        assertThrows(IOException::class.java) { write("one") }
        keys.isLosing = false
        write("one")
        keys.broken += keys.there
        keys.isLosing = true
        assertThrows(IOException::class.java) { read() }
        keys.isLosing = false
        write("two")
        keys.broken.clear()
        keys.isLosing = true
        file.aside { }
        assertEquals("two", read())
    }

    @Test fun aKeystoreThatIsAwayEndsNothing() {
        for (what in listOf(IllegalStateException("no service"), java.security.ProviderException(), java.security.UnrecoverableKeyException())) assertThrows(IOException::class.java) { KeystoreKeys.guarded { throw what } }
        assertThrows(Keys.Lost::class.java) { KeystoreKeys.guarded { throw java.security.InvalidKeyException(javax.crypto.AEADBadTagException()) } }
    }

    @Test fun clearingWritesNothingOverWhatCannotBeRead() {
        val account = Account(FakeServer(), Vault(file)) { 0L }
        Vault(file).change { Vault.Held("d1", "u1", "one") }
        keys.broken += keys.there
        account.held().leftover?.let(account::cleared)
        keys.broken.clear()
        assertEquals("one", Vault(file).read().refresh)
    }

    @Test fun theWordNeedsNoKey() {
        keys.isSilent = true
        for (word in listOf(Sealed.Left.ALL, Sealed.Left.KEEPS_STORED, null)) {
            file.left = word
            assertEquals(word, sealed().left)
        }
    }

    @Test fun aSignInUnderABrokenKeyIsEndedOnceItCanBeRead() {
        val vault = Vault(file)
        vault.change { Vault.Held("d1", "u1", "old", revoke = listOf("token:older")) }
        keys.broken += keys.there
        assertNull(vault.read().refresh)
        vault.change { Vault.Held("d2", "u2", "new") }
        keys.broken.clear()
        vault.recover()
        vault.read().run { assertEquals(listOf("new", listOf("token:older", "token:old")), listOf(refresh, revoke)) }
    }

    @Test fun signingOutUnderAKeyThatComesBack() {
        val server = FakeServer().works()
        fun account() = Account(server, Vault(sealed())) { 0L }
        Vault(file).change { Vault.Held("d1", "u1", "old") }
        keys.broken += keys.there
        account().signOut(null)
        keys.broken.clear()
        assertFalse(account().isSignedIn)
        account().revokeWaiting()
        assertEquals("old", server.to("/oauth/revoke").single().field("token"))
        assertFalse(account().isSignedIn)
    }

    @Test fun whatWasRecoveredDoesNotEndTheDeviceThatIsSignedIn() {
        val vault = Vault(file)
        vault.change { Vault.Held("d1", "u1", "one") }
        File(folder, "sign-in").copyTo(File(folder, "sign-in.aside.x"))
        // Renewed before the copy could be read.
        vault.change { it.with(refresh = "two") }
        vault.recover()
        assertTrue(vault.read().revoke.isEmpty())
    }

    @Test fun anAppThatIsEndedAfterTheCopyDoesNotEndItsOwnSignIn() {
        val vault = Vault(file)
        vault.change { Vault.Held("d1", "u1", "same") }
        File(folder, "sign-in").copyTo(File(folder, "sign-in.aside.x"))
        vault.recover()
        vault.read().run { assertEquals(listOf("same", null, emptyList<String>()), listOf(refresh, leftover, revoke)) }
        assertEquals("same", vault.read().refresh)
    }
}
