package app.petalbook.android.update

import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.random.Random
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UpdateFetchTest {
    @get:Rule val folder = TemporaryFolder()
    private val from = Publisher()
    @After fun close() = from.close()

    private var room = Long.MAX_VALUE / 4
    private val fetch = UpdateFetch(Publisher.ADDRESS, "PetalBook/1.0.0 (android; arm64-v8a)", { room }, from::connect)
    private val bytes = Random(1).nextBytes(300_000)
    private val want = Offer(3, "1.1.0", "a.apk", bytes.size.toLong(), Publisher.hash(bytes))
    private val file by lazy { File(folder.root, "3.apk") }
    private val part by lazy { UpdateFetch.partOf(file) }
    init { from.files["a.apk"] = bytes }

    private fun bring(goesOn: (Long) -> Unit = {}) = fetch.bring(want, file, Stop(), goesOn)
    private fun ranges() = from.asked.map { it.second }
    private fun isThere() {
        assertArrayEquals(bytes, file.readBytes())
        assertFalse(part.exists())
    }

    @Test fun aPackageIsBroughtOnce() {
        val got = mutableListOf<Long>()
        bring { got += it }
        isThere()
        assertEquals(want.size, got.last())
        assertEquals("nothing but what the file needs", setOf("user-agent", "accept-encoding"), from.headers.single().keys - setOf("host", "connection", "accept", "cache-control", "pragma"))
        assertEquals("PetalBook/1.0.0 (android; arm64-v8a)", from.headers.single()["user-agent"])
        bring()
        assertEquals(1, from.asked.size)
    }

    @Test fun aRedirectIsNotFollowed() {
        for (status in listOf(301, 302, 307, 308)) for (name in listOf("a.apk", "updates.json")) from.answers[name] = {
            it.responseHeaders.add("Location", "/other")
            it.sendResponseHeaders(status, -1)
        }
        from.files["other"] = bytes
        assertThrows(Offline::class.java) { bring() }
        assertThrows(Offline::class.java) { fetch.list(Stop()) }
        assertTrue(from.asked.none { it.first == "other" })
        assertFalse(file.exists())
    }

    @Test fun aListWithoutEndIsNotRead() {
        from.files["updates.json"] = ByteArray(UpdateList.MOST + 1) { ' '.code.toByte() }
        assertThrows(Refused::class.java) { fetch.list(Stop()) }
        from.files["updates.json"] = ByteArray(UpdateList.MOST) { ' '.code.toByte() }
        assertEquals(UpdateList.MOST, fetch.list(Stop()).length)
    }

    @Test fun whatBrokeOffGoesOn() {
        from.breaksOff("a.apk", 200_000)
        assertThrows(Offline::class.java) { bring() }
        assertFalse("never under its name before it is whole", file.exists())
        val there = part.length()
        assertTrue("$there", there in 1..200_000)
        from.answers.clear()
        bring()
        isThere()
        assertEquals(listOf(null, "bytes=$there-"), ranges())
    }

    @Test fun aServerWithoutRangesSendsItAllAgain() {
        part.writeBytes(bytes.copyOf(1000))
        from.answers["a.apk"] = { from.serve(it, bytes, knowsRanges = false) }
        bring()
        isThere()
    }

    @Test fun anotherPartThanAskedForIsNotTaken() {
        part.writeBytes(bytes.copyOf(1000))
        from.answers["a.apk"] = {
            it.responseHeaders.add("Content-Range", "bytes 5-9/300000")
            it.sendResponseHeaders(206, 5)
            it.responseBody.write(bytes, 5, 5)
        }
        assertThrows(Offline::class.java) { bring() }
        assertEquals(1000, part.length())
    }

    @Test fun aWrongBeginningIsFetchedAgainFromTheStart() {
        part.writeBytes(ByteArray(1000))
        bring()
        isThere()
        assertEquals(listOf("bytes=1000-", null), ranges())
    }

    @Test fun whatIsThereAndCannotGoOnIsDropped() {
        part.writeBytes(bytes.copyOf(1000))
        from.answers["a.apk"] = { it.sendResponseHeaders(416, -1) }
        assertThrows(Offline::class.java) { bring() }
        assertFalse(part.exists())
        part.writeBytes(ByteArray(bytes.size + 1))
        from.answers.clear()
        bring()
        isThere()
    }

    @Test fun aLargerPackageIsRefusedAndDeleted() {
        from.files["a.apk"] = bytes + 1
        assertThrows(Refused::class.java) { bring() }
        assertFalse(part.exists() || file.exists())
    }

    @Test fun aShorterOrAnotherPackageIsNeverThere() {
        from.files["a.apk"] = bytes.copyOf(bytes.size - 1)
        assertThrows(Offline::class.java) { bring() }
        assertFalse(file.exists())
        part.delete()
        from.files["a.apk"] = bytes.copyOf().also { it[77]++ }
        assertThrows(Refused::class.java) { bring() }
        assertFalse(part.exists() || file.exists())
    }

    @Test fun aFileThatWasChangedMeanwhileIsNotTakenForWhole() {
        file.writeBytes(bytes.copyOf().also { it[77]++ })
        bring()
        isThere()
    }

    @Test fun aFullDiskIsSaidAndNothingIsAsked() {
        // What comes, and the copy that Android makes.
        room = want.size * 2 - 1
        assertTrue(UpdateFetch.isFull(assertThrows(IOException::class.java) { bring() }))
        assertTrue(from.asked.isEmpty())
        room++
        bring()
        isThere()
    }

    @Test fun aDiskThatFillsUpMeanwhileIsNotTheNetworksFault() {
        // Linux: whatever is written there finds no room.
        Files.createSymbolicLink(part.toPath(), File("/dev/full").toPath())
        assertTrue(UpdateFetch.isFull(assertThrows(IOException::class.java) { bring() }))
        assertFalse(file.exists())
    }

    @Test fun itEndsWhenItIsStopped() {
        val stop = Stop()
        assertThrows(Offline::class.java) { fetch.bring(want, file, stop) { stop.stop() } }
        assertTrue(part.length() in 1 until want.size)
        assertFalse(file.exists())
    }
}
