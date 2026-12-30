package app.petalbook.android

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PushedTest {
    /** Core's `client/push/testdata/vectors.json`, unchanged. */
    @Suppress("UNCHECKED_CAST")
    private val vectors = Json.list(PushedTest::class.java.getResource("/push/vectors.json")!!.readText())!! as List<Map<String, Any?>>
    private fun Map<String, Any?>.bytes(name: String) = PushKeys.bytes(this[name] as String)!!

    @Test fun theVectorsOpenAsTheContractSays() {
        assertTrue(vectors.size >= 20)
        for (one in vectors) {
            val name = one["name"] as String
            val keys = PushKeys.of(one.bytes("private") + one.bytes("public") + one.bytes("auth"))!!
            assertEquals(name, one["plain"], keys.open(one.bytes("sealed"))?.decodeToString())
            val notice = Pushed.of(mapOf("n" to (one["notice"] as? String).orEmpty(), "g" to "shares", "s" to "New share or invitation", "e" to one["sealed"] as String)) as Pushed.Notice
            val shown = (one["shown"] as? Map<*, *>)?.let { Pushed.Details(it["title"] as String, it["body"] as String) }
            assertEquals(name, shown, notice.details(keys))
        }
    }

    @Test fun keysThatWereMadeAreThereAgainAndNoTwoAreAlike() {
        val keys = PushKeys.make()
        assertEquals(65, keys.public.size)
        assertEquals(16, keys.auth.size)
        val again = PushKeys.of(keys.bytes())!!
        assertArrayEquals(keys.public, again.public)
        assertArrayEquals(keys.bytes(), again.bytes())
        assertNotEquals(PushKeys.text(keys.bytes()), PushKeys.text(PushKeys.make().bytes()))
        assertNull(PushKeys.of(ByteArray(112)))
    }

    /** HMAC-SHA256 with the key 16 × 0x33, computed outside the app. */
    @Test fun aMarkIsWhatTheServerMakes() {
        val keys = PushKeys.of(ByteArray(97) { 1 } + ByteArray(16) { 0x33 })!!
        assertEquals("fafe7d0809b0ae7f", keys.mark("todo:0193"))
    }

    @Test fun whateverIsWrongLeavesTheSentence() {
        val good = vectors.first { it["name"] == "a title" }
        val keys = PushKeys.of(good.bytes("private") + good.bytes("public") + good.bytes("auth"))!!
        fun of(vararg more: Pair<String, String?>) = Pushed.of((mapOf("n" to good["notice"] as String, "g" to "shares", "s" to "x", "e" to good["sealed"] as String) + more).filterValues { it != null }.mapValues { it.value!! }) as Pushed.Notice
        assertTrue(of().details(keys) != null)
        for (one in listOf(of("e" to null), of("e" to "%"), of("e" to ""), of("n" to ""), of("n" to null), of("n" to "../../s/x"))) {
            assertNull(one.details(keys))
            assertEquals("x", one.sentence)
        }
        assertNull(of().details(null))
        assertNull(of().details(PushKeys.make()))
    }

    @Test fun aMessageIsReadAndNothingOfItIsTrusted() {
        val all = Pushed.of(mapOf("n" to "announcement:7", "g" to "announcements", "s" to "Urgent announcement", "c" to "00112233445566aa", "t" to "ffeeddccbbaa9988")) as Pushed.Notice
        assertEquals(listOf("announcement:7", PushGroup.ANNOUNCEMENTS, "Urgent announcement", "00112233445566aa", "ffeeddccbbaa9988"), listOf(all.id, all.group, all.sentence, all.replaces, all.belongs))
        val odd = Pushed.of(mapOf("n" to "a/b", "g" to "later", "c" to "x", "s" to " ")) as Pushed.Notice
        assertEquals(listOf(null, PushGroup.RESULTS, null, "n.", "results"), listOf(odd.id, odd.group, odd.sentence, odd.replaces, odd.belongs))
        assertEquals(PushGroup.RESULTS, (Pushed.of(emptyMap()) as Pushed.Notice).group)
        assertEquals(setOf("a1", "announcement:7"), (Pushed.of(mapOf("read" to "a1,,announcement:7,a/b")) as Pushed.Read).ids)
    }

    @Test fun aTapLeadsToTheNoticeOrToAll() {
        assertEquals("/notifications/announcement:7", Pushed.path("announcement:7"))
        for (id in listOf(null, "", "a/b", "../x", "a b", "a.b", "a?x", "x".repeat(201))) assertEquals("/notifications", Pushed.path(id))
        assertTrue(Call.isAddress(Pushed.path("announcement:7")))
    }
}
