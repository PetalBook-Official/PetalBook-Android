package app.petalbook.android.update

import app.petalbook.android.Json
import java.math.BigInteger
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class UpdateListTest {
    private val key = Publisher.newKey()
    private val hash = "ab".repeat(64)
    private val one = mapOf("os" to "android", "name" to "PetalBook-1.1.0-android.apk", "size" to 7, "sha512" to hash, "system" to 30)
    private val release = mapOf("version" to "1.1.0", "code" to 3, "date" to "2027-01-01", "packages" to listOf(one))
    private val good = mapOf("v" to 1, "channel" to "stable", "serial" to 5, "releases" to listOf(release))

    private fun read(text: String, vararg keys: ByteArray = arrayOf(Publisher.raw(key))) = UpdateList.read(text, keys.toList(), "stable")
    private fun refused(text: String, vararg keys: ByteArray = arrayOf(Publisher.raw(key))) = assertThrows(text.take(200), Refused::class.java) { read(text, *keys) }
    private fun signed(list: Map<String, Any?>) = Publisher.envelope(Json.text(list), key)

    @Test fun aSignedListIsRead() {
        val list = read(signed(good))
        assertEquals(5L, list.serial)
        assertEquals(listOf(Offer(3, "1.1.0", "PetalBook-1.1.0-android.apk", 7, hash, 30)), list.offers)
        assertEquals("one of several keys is enough", 5L, read(signed(good), Publisher.raw(Publisher.newKey()), Publisher.raw(key)).serial)
    }

    @Test fun whatNoKeyOfThisAppHasSignedIsRefused() {
        val text = Json.text(good)
        refused(text)
        refused(Json.text(mapOf("signed" to text)))
        refused(Json.text(mapOf("signed" to text, "signatures" to emptyList<String>())))
        refused(Json.text(mapOf("signed" to text, "signatures" to listOf("", "x", "AAAA", null, 3, "A".repeat(86) + "=="))))
        refused(Publisher.envelope(text, Publisher.newKey()))
        refused(signed(good), Publisher.raw(Publisher.newKey()))
        refused(signed(good), *emptyArray())
        // One letter of what was signed.
        refused(signed(good).replace("1.1.0-android", "1.1.1-android"))
        for (none in listOf("", "[]", "null", "{", "<html>")) refused(none)
    }

    @Test fun aListOfTheDesktopIsNone() {
        refused(Publisher.envelope(Json.text(good), key, "petalbook-desktop-updates-v1\n"))
        // Nor one of its form, if somebody signs it as ours.
        refused(signed(good + ("releases" to listOf(release - "code"))))
        refused(signed(good + ("releases" to listOf(release + ("packages" to listOf(one + ("os" to "linux")))))))
    }

    @Test fun aListOfAnotherChannelIsNone() {
        val candidate = release + ("version" to "1.2.0-rc.1")
        fun beta(list: Map<String, Any?>) = UpdateList.read(signed(list), listOf(Publisher.raw(key)), "beta")
        for (other in listOf(good + ("channel" to "beta"), good - "channel", good + ("channel" to null), good + ("channel" to "stable "))) refused(signed(other))
        assertThrows(Refused::class.java) { beta(good) }
        assertEquals("a stable release is offered to testers too", listOf("1.2.0-rc.1", "1.1.0"), beta(good + ("channel" to "beta") + ("releases" to listOf(candidate, release))).offers.map { it.version })
        // A candidate that came into the stable list by mistake.
        refused(signed(good + ("releases" to listOf(release, candidate))))
        for (wrong in listOf("1.2.0-rc.0", "1.2.0-rc", "1.2.0-beta.1", "1.2.0-rc.01")) assertThrows(wrong, Refused::class.java) { beta(good + ("channel" to "beta") + ("releases" to listOf(release + ("version" to wrong)))) }
    }

    @Test fun aListOfAnotherFormIsRefusedAsAWhole() {
        for (wrong in listOf(good + ("v" to 2), good - "v", good + ("serial" to 0), good + ("serial" to UpdateList.MOST_SERIAL + 1), good + ("serial" to Long.MAX_VALUE), good + ("serial" to "5"), good + ("serial" to 1.5), good - "releases", good + ("releases" to listOf(3)))) refused(signed(wrong))
        for (wrong in listOf("version" to "1.1", "version" to "1.1.0-test", "version" to "01.1.0", "code" to 0, "code" to 3.5, "code" to 3_000_000_000, "packages" to null))
            refused(signed(good + ("releases" to listOf(release, release + wrong))))
        for (wrong in listOf(
            "name" to "../state.json", "name" to "a/b.apk", "name" to ".apk", "name" to "a?b", "name" to "", "name" to "a".repeat(201), "name" to "https://elsewhere.test/a.apk",
            "size" to 0, "size" to -1, "size" to 2_000_000_000, "size" to "7", "sha512" to hash.uppercase(), "sha512" to hash.drop(2), "sha512" to null,
            "system" to null, "system" to "11", "system" to 0, "arch" to 3, "arch" to "x/y",
        )) refused(signed(good + ("releases" to listOf(release + ("packages" to listOf(one + wrong))))))
    }

    @Test fun whatIsNestedWithoutEndDoesNotEndTheApp() {
        refused("{\"signed\":" + "[".repeat(500_000))
        refused(Publisher.envelope("[".repeat(500_000), key))
    }

    @Test fun theNewestThatSuitsTheDeviceIsChosen() {
        fun offer(code: Long, system: Int = 30, abi: String? = null) = Offer(code, "1.$code.0", "$code.apk", 1, hash, system, abi)
        val list = UpdateList(1, listOf(offer(3), offer(5, system = 36), offer(4), offer(2), offer(6, abi = "riscv64")))
        fun chosen(running: Long, system: Int = 34, left: List<String> = emptyList()) = list.choose(running, system, listOf("arm64-v8a"), left)?.code
        assertEquals(4L, chosen(2))
        assertEquals(5L, chosen(2, system = 36))
        assertEquals(3L, chosen(2, left = listOf(offer(4).id)))
        assertNull("the same", chosen(4))
        assertNull("older ones", chosen(9))
        assertNull(chosen(2, system = 29))
        assertEquals(6L, list.choose(2, 36, listOf("arm64-v8a", "riscv64"))?.code)
    }

    /** The library against Java's own Ed25519, and what must not pass: a second signature made from the first. */
    @Test fun aSignatureCannotBeChangedIntoAnother() {
        val text = Json.text(good)
        val signature = Publisher.sign(UpdateList.signedBytes(text), key)
        fun said(signature: ByteArray) = Json.text(mapOf("signed" to text, "signatures" to listOf(Base64.getEncoder().encodeToString(signature))))
        read(said(signature))
        val order = BigInteger.TWO.pow(252) + BigInteger("27742317777372353535851937790883648493")
        val s = BigInteger(1, signature.copyOfRange(32, 64).reversedArray()) + order
        val other = s.toByteArray().reversedArray().copyOf(32)
        refused(said(signature.copyOf(32) + other))
        for (at in listOf(0, 31, 32, 63)) refused(said(signature.copyOf().also { it[at] = (it[at].toInt() xor 1).toByte() }))
    }
}
