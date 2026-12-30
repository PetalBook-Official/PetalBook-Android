package app.petalbook.android

import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** What another app shared, from its stream to the folder that the page is given it from. */
class SharedBoxTest {
    @get:Rule val temporary = TemporaryFolder()
    private lateinit var folder: File
    /** In place of JSON, which only Android has: each text stands for one map. */
    private val written = mutableListOf<Map<String, Any?>>()
    private val codec = object : SharedBox.Codec {
        override fun text(map: Map<String, Any?>) = synchronized(written) { written += map; (written.size - 1).toString() }
        override fun map(text: String) = synchronized(written) { text.toIntOrNull()?.let(written::getOrNull) }
    }
    private var free = 1_000_000_000L
    private var time = 1000L
    private val small = SharedBox.Limits(files = 3, file = 1000, item = 2000, all = 3000, items = 3, freeAfter = 500, stall = 200, whole = 2000)
    private val stuck = CountDownLatch(1)

    private val ann = Who("d1", "u1")
    private val bob = Who("d2", "u2")
    private val nobody = Who(Who.NOBODY)

    @Before fun make() { folder = temporary.newFolder("shared") }
    @After fun release() = stuck.countDown()

    private fun box() = SharedBox(folder, { free }, codec, small) { time++ }

    private fun file(bytes: Int = 10, name: String? = "a.bin", length: Long? = null, stream: (() -> InputStream)? = null, check: () -> Unit = {}) = object : SharedBox.Source {
        override val fallback = name
        override fun open() = SharedBox.Given(name, "application/pdf", length, stream?.invoke() ?: ByteArrayInputStream(ByteArray(bytes) { 7 }), check)
    }

    private fun shared(vararg files: SharedBox.Source, text: String? = null) = SharedBox.Shared(text = text, files = files.toList())
    private fun put(shared: SharedBox.Shared, who: Who? = ann, box: SharedBox = box(), isCanceled: () -> Boolean = { false }) = box.put(shared, box.comes { who }, isCanceled)
    private fun kept(outcome: SharedBox.Outcome) = outcome as SharedBox.Outcome.Kept
    private fun nothing(outcome: SharedBox.Outcome) = (outcome as SharedBox.Outcome.Nothing).why
    private fun items(who: Who? = ann) = box().list(who, claims = false)
    @Suppress("UNCHECKED_CAST")
    private fun files(item: Map<String, Any?>) = item["files"] as List<Map<String, Any?>>
    @Suppress("UNCHECKED_CAST")
    private fun refused(item: Map<String, Any?>) = (item["refused"] as? List<Map<String, Any?>>).orEmpty().map { it["why"] }

    @Test fun whatIsKeptIsAFolderThatIsThereWhole() {
        val outcome = kept(put(shared(file(10, "a.bin"), file(20, "b.bin"), text = "hello")))
        val item = items().single()
        assertEquals(outcome.id, item["id"])
        assertEquals(false, item["checked"])
        assertEquals("hello", item["text"])
        assertEquals(listOf(0, 1), files(item).map { it["n"] })
        assertEquals(listOf("a.bin", "b.bin"), files(item).map { it["name"] })
        assertEquals(listOf(10L, 20L), files(item).map { it["size"] })
        assertNull("whose it is stays with the app", item["by"])
        assertNull(item["to"])
        assertEquals(setOf("0", "1", "item.json"), File(folder, outcome.id).list()!!.toSet())
        assertEquals(listOf(outcome.id), folder.list()!!.toList())
        assertEquals(20L, box().file(outcome.id, 1, ann)!!.length())
        assertNull(box().file(outcome.id, 2, ann))
        assertTrue(Regex("[a-z0-9-]{1,64}").matches(outcome.id))
    }

    @Test fun aNameOfTheirsIsOnlyShownAndCleaned() {
        put(shared(file(name = "../../shared_prefs/sign-in.xml"), file(name = "photo\u202egpj.exe"), file(name = null)))
        assertEquals(listOf("sign-in.xml", "photogpj.exe", "file"), files(items().single()).map { it["name"] })
        assertEquals(setOf("0", "1", "2", "item.json"), File(folder, items().single()["id"] as String).list()!!.toSet())
    }

    @Test fun aFileThatIsTooLargeIsSaidAndTheRestKept() {
        put(shared(file(1001, "big", length = 5), file(1000, "fits")))
        val item = items().single()
        assertEquals(listOf("fits"), files(item).map { it["name"] })
        assertEquals(listOf("too_large"), refused(item))
    }

    @Test fun theItemAsAWholeHasALimit() {
        put(shared(file(900, "a"), file(900, "b"), file(900, "c")))
        assertEquals(listOf("a", "b"), files(items().single()).map { it["name"] })
        assertEquals(listOf("too_large"), refused(items().single()))
    }

    @Test fun aStreamThatNeverEndsStops() {
        val endless = object : InputStream() {
            override fun read() = 1
            override fun read(b: ByteArray, off: Int, len: Int) = len
        }
        assertEquals(SharedBox.Why.TOO_LARGE, nothing(put(shared(file(stream = { endless })))))
        assertEquals(emptyList<String>(), folder.list()!!.toList())
    }

    @Test fun aStreamThatStandsStillIsGivenUpAndTheNextOneRead() {
        val still = object : InputStream() {
            override fun read(): Int { stuck.await(); return -1 }
        }
        put(shared(file(name = "still", stream = { still }), file(name = "after")))
        assertEquals(listOf("after"), files(items().single()).map { it["name"] })
        assertEquals(listOf("unreadable"), refused(items().single()))
    }

    @Test fun anAppThatNeverAnswersIsGivenUp() {
        val never = object : SharedBox.Source {
            override val fallback = "never"
            override fun open(): SharedBox.Given { stuck.await(); throw IOException("late") }
        }
        assertEquals(SharedBox.Why.UNREADABLE, nothing(put(shared(never))))
        assertEquals(emptyList<String>(), folder.list()!!.toList())
    }

    @Test fun aStreamThatBreaksOffGivesNoHalfFile() {
        val broken = object : InputStream() {
            var given = false
            override fun read(): Int = throw IOException("lost")
            override fun read(b: ByteArray, off: Int, len: Int): Int = if (given) throw IOException("lost") else 5.also { given = true }
        }
        assertEquals(SharedBox.Why.UNREADABLE, nothing(put(shared(file(name = "said", check = { throw IOException("closed with an error") })))))
        put(shared(file(name = "broken", stream = { broken }), file(name = "short", bytes = 5, length = 10), file(name = "good")))
        assertEquals(listOf("good"), files(items().single()).map { it["name"] })
        assertEquals(listOf("unreadable", "unreadable"), refused(items().single()))
        assertEquals(setOf("0", "item.json"), File(folder, items().single()["id"] as String).list()!!.toSet())
    }

    @Test fun moreFilesThanAnItemHasAreSaid() {
        put(shared(file(name = "1"), file(name = "2"), file(name = "3"), file(name = "4"), file(name = "5")))
        assertEquals(3, files(items().single()).size)
        assertEquals(listOf("too_many", "too_many"), refused(items().single()))
    }

    @Test fun aDeviceWithoutRoomKeepsNothing() {
        free = 505
        assertEquals(SharedBox.Why.DEVICE_FULL, nothing(put(shared(file(10)))))
        assertEquals(emptyList<String>(), folder.list()!!.toList())
        free = 505
        assertEquals("words need room too", SharedBox.Why.DEVICE_FULL, nothing(put(shared(text = "a".repeat(10)).also { free = 400 })))
    }

    @Test fun whatWaitsHasALimit() {
        repeat(3) { kept(put(shared(text = "$it"))) }
        assertEquals(SharedBox.Why.OUTBOX_FULL, nothing(put(shared(text = "one more"))))
        items().drop(1).forEach { box().done(it["id"] as String, ann) }
        kept(put(shared(file(1000), file(1000))))
        assertEquals("by its size", SharedBox.Why.OUTBOX_FULL, nothing(put(shared(file(900), file(900)))))
        assertEquals(2, items().size)
    }

    @Test fun cancellingLeavesNothing() {
        val cancel = AtomicBoolean()
        val still = object : InputStream() {
            override fun read(): Int { cancel.set(true); stuck.await(); return -1 }
        }
        assertTrue(put(shared(file(name = "a"), file(stream = { still })), isCanceled = cancel::get) is SharedBox.Outcome.Canceled)
        assertEquals(emptyList<String>(), folder.list()!!.toList())
    }

    /** As the app is when it is ended while it copies. */
    @Test fun whatWasNotPutInPlaceIsNeverListedAndGoesAtTheNextStart() {
        val arrived = CountDownLatch(1)
        val still = object : InputStream() {
            override fun read(): Int { arrived.countDown(); stuck.await(); throw IOException("ended") }
        }
        val copying = thread { SharedBox(folder, { free }, codec, small.copy(stall = 60_000, whole = 60_000)) { time++ }.run { put(shared(file(name = "a"), file(stream = { still })), comes { ann }) { false } } }
        arrived.await()
        assertTrue(folder.list()!!.single().startsWith("tmp-"))
        assertEquals(emptyList<Any>(), items())
        box().clean()
        assertEquals(emptyList<String>(), folder.list()!!.toList())
        stuck.countDown()
        copying.join()
    }

    @Test fun afterTheRenameItIsThereAfterEveryStart() {
        val id = kept(put(shared(file(), text = "t"))).id
        box().clean()
        assertEquals(listOf(id), items().map { it["id"] })
    }

    @Test fun wordsAloneAreAnItemAndNothingIsNone() {
        kept(put(shared(text = "https://a.test")))
        assertEquals(SharedBox.Why.EMPTY, nothing(put(shared())))
        assertEquals(SharedBox.Why.TEXT_TOO_LONG, nothing(put(SharedBox.Shared(isTooLong = true))))
        assertEquals("an empty file is one: the page says what it can do with it", 1, files(items(ann).last().also { put(shared(file(0))) }.let { items().last() }).size)
    }

    @Test fun whatWasSharedIsListedInTheOrderItCame() {
        val first = kept(put(shared(text = "1"))).id
        val second = kept(put(shared(text = "2"))).id
        assertEquals(listOf(first, second), items().map { it["id"] })
        box().done(first, ann)
        box().done(first, ann)
        box().done("../$second", ann)
        assertEquals(listOf(second), items().map { it["id"] })
        assertEquals(listOf(second), folder.list()!!.toList())
    }

    @Test fun anotherPersonSeesNothingOfTheOneBefore() {
        val id = kept(put(shared(file(), text = "ann's"), ann)).id
        for (other in listOf(bob, nobody, null, Who("d1", "u1", isRefused = true))) {
            assertEquals("$other", emptyList<Any>(), items(other))
            assertNull("$other", box().file(id, 0, other))
            box().done(id, other)
        }
        assertEquals(1, items(ann).size)
        assertEquals("the same person as another device", 1, items(Who("d9", "u1")).size)
    }

    @Test fun whatCameWhileNobodyWasIsOfWhoeverSignsInNext() {
        kept(put(shared(text = "early"), nobody))
        assertEquals(1, box().list(nobody, claims = true).size)
        assertEquals(1, box().list(null, claims = true).size)
        assertEquals("a look that claims nothing", 1, box().list(ann, claims = false).size)
        assertEquals(1, box().list(bob, claims = false).size)
        assertEquals(1, box().list(ann, claims = true).size)
        assertEquals(emptyList<Any>(), box().list(bob, claims = true))
        assertEquals(emptyList<Any>(), box().list(nobody, claims = true))
        assertEquals(1, box().count(ann))
        assertEquals(0, box().count(bob))
    }

    @Test fun aSignOutThatKeepsNothingTakesThatPersonsItemsOnly() {
        put(shared(text = "ann"), ann)
        put(shared(text = "nobody"), nobody)
        put(shared(text = "bob"), bob)
        box().forget(ann)
        assertEquals(listOf("nobody", "bob"), items(bob).map { it["text"] })
        box().forget(nobody)
        assertEquals(2, items(bob).size)
    }

    @Test fun whatCameAfterTheSignOutWasAskedForStays() {
        kept(put(shared(text = "before"), ann))
        val until = items(ann).maxOf { (it["at"] as Number).toLong() }
        var now = until
        val box = SharedBox(folder, { Long.MAX_VALUE }, codec, now = { now })
        val early = box.comes { ann }
        now++
        kept(box.put(shared(text = "copied by then, and there before"), early) { false })
        kept(box.put(shared(text = "by a session alone"), box.comes { Who(Who.ofSession("s"), session = "s") }) { false })
        kept(box.put(shared(text = "by her device alone"), box.comes { Who("d1") }) { false })
        val coming = box.comes { ann }
        kept(box.put(shared(text = "after"), box.comes { ann }) { false })
        box.forget(ann.copy(session = "s"), until)
        assertEquals(2, folder.list()!!.size)
        assertEquals(setOf<Any?>("by her device alone", "after"), items(ann).map { it["text"] }.toSet())
        kept(box.put(shared(text = "still being copied"), coming) { false })
        assertEquals(3, items(ann).size)
    }

    // ---- Whose it is

    @Test fun twoSessionsOfThePagesOwnAreTwoPersons() {
        val annsOwn = Who(Who.ownOf("a"))
        val bobsOwn = Who(Who.ownOf("b"), "u2")
        val id = kept(put(shared(text = "ann's"), annsOwn)).id
        assertEquals(emptyList<Any>(), box().list(bobsOwn, claims = true))
        box().forget(bobsOwn)
        // The server has said who she is, so another session of hers finds it too.
        assertEquals(1, items(annsOwn.copy(user = "u1")).size)
        assertEquals(listOf(id), items(Who(Who.ownOf("c"), "u1")).map { it["id"] })
        assertEquals("and that one alone, before anybody has asked", 1, items(Who(Who.ownOf("c"))).size)
    }

    @Test fun onlyWhatThePersonCanSeeCounts() {
        repeat(3) { kept(put(shared(text = "$it"), ann)) }
        kept(put(shared(file(900), file(900)), bob))
        assertEquals("by its size", SharedBox.Why.OUTBOX_FULL, nothing(put(shared(file(900), file(900)), bob)))
        kept(put(shared(text = "early"), nobody))
        kept(put(shared(text = "2"), bob))
        assertEquals("what is nobody's they can clear", SharedBox.Why.OUTBOX_FULL, nothing(put(shared(text = "3"), bob)))
    }

    @Test fun whoeverTheServerRefusedStillOwnsWhatTheyShare() {
        val refused = ann.copy(isRefused = true)
        kept(put(shared(text = "ann's"), refused))
        assertEquals(emptyList<Any>(), items(refused))
        assertEquals(emptyList<Any>(), box().list(bob, claims = true))
        assertEquals(1, items(ann).size)
        box().forget(refused)
        assertEquals("their sign-out that deletes holds too", emptyList<Any>(), items(ann))
    }

    @Test fun whatIsOfSomebodyUnknownIsNobodys() {
        put(shared(text = "1"), null)
        put(shared(text = "2"), Who(Who.UNKNOWN))
        for (one in listOf(ann, bob, nobody, null, Who(Who.UNKNOWN))) {
            assertEquals("$one", emptyList<Any>(), box().list(one, claims = true))
            one?.let(box()::forget)
        }
        assertEquals(2, folder.list()!!.size)
    }

    @Test fun whoeverHasTheSameSessionLaterIsTheOneWhoCouldNotBeNamed() {
        val unnamed = Who(Who.ofSession("s"), session = "s")
        put(shared(text = "ann's"), unnamed)
        put(shared(text = "early"), nobody)
        assertEquals("one without a name claims nothing", 2, box().list(unnamed, claims = true).size)
        assertEquals(listOf("early"), items(bob.copy(session = "t")).map { it["text"] })
        assertEquals(2, items(ann.copy(session = "s")).size)
        assertEquals("from then on by their device", 2, items(ann.copy(session = "s2")).size)
    }

    // ---- A sign-out while it is copied

    /** What becomes of a copy of Ann's during which [work] is done. */
    private fun during(owner: Who?, work: (SharedBox) -> Unit): SharedBox.Outcome {
        val box = box()
        val slow = object : InputStream() {
            var given = false
            override fun read(): Int {
                if (!given) work(box)
                return if (given) -1 else 1.also { given = true }
            }
            override fun read(b: ByteArray, off: Int, len: Int) = read().let { if (it < 0) it else 1 }
        }
        return put(shared(file(stream = { slow })), owner, box)
    }

    @Test fun aCopyIsNotPutInPlaceAfterItsPersonSignedOutAndGaveUpAll() {
        assertEquals(SharedBox.Why.INTERRUPTED, nothing(during(ann) { it.forget(ann) }))
        assertEquals(emptyList<String>(), folder.list()!!.toList())
        kept(during(ann) { it.forget(bob) })
        assertEquals(1, items(ann).size)
        kept(during(nobody) { it.forget(ann) })
        assertEquals("what is nobody's stays", 1, items(ann).size)
    }

    @Test fun oneThatWaitsForItsTurnIsOfWhoWasThereAsItCame() {
        val box = box()
        val coming = box.comes { ann }
        box.forget(ann)
        assertEquals(SharedBox.Why.INTERRUPTED, nothing(box.put(shared(text = "a"), coming) { false }))
        assertEquals(emptyList<String>(), folder.list()!!.toList())
    }

    // ---- Cut short by the end of the app

    @Test fun aCopyThatWasCutShortIsToldOnceAndADeletionNever() {
        assertEquals(false, box().clean())
        File(folder, "tmp-1").mkdir()
        assertEquals(true, box().clean())
        assertEquals(false, box().clean())
        File(folder, "gone-1").mkdir()
        assertEquals(emptyList<Any>(), items())
        assertEquals(false, box().clean())
        assertEquals(emptyList<String>(), folder.list()!!.toList())
    }

    @Test fun whatIsBeingDeletedHasANameOfItsOwn() {
        val id = kept(put(shared(text = "a"))).id
        // So that nothing in it can be deleted, as if the app were ended in the middle.
        File(folder, id).setWritable(false)
        box().done(id, ann)
        assertEquals(listOf("gone-$id"), folder.list()!!.toList())
        assertEquals("no copy was cut short", false, box().clean())
        File(folder, "gone-$id").setWritable(true)
    }
}
