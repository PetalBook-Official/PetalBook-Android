package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Test

class OwnedDownloadsTest {
    /** What was saved from the pages of this device is of no account: none sees it, and none takes it away. */
    @Test fun nothingOfAnAccountReachesWhatIsOfThisDevice() {
        val owned = OwnedDownloads()
        owned.isThere(Who(Who.LOCAL))
        owned.add(Download(1, "export.zip"))
        owned.isThere(null, isHidden = true)
        owned.isThere(Who("d1", "u1", isAlone = true))
        owned.add(Download(2, "of ann"))
        assertEquals(listOf(2), owned.shown.map { it.id })
        assertEquals(listOf(2), owned.dropOthers(Who("d2", "u2")).map { it.id })
        owned.isThere(Who("d2", "u2"))
        owned.add(Download(3, "of bob"))
        assertEquals(listOf(3), owned.clear().map { it.id })
        owned.isThere(Who(Who.LOCAL))
        assertEquals(listOf(1), owned.shown.map { it.id })
    }

    private val ann = Who("d1", "u1", isAlone = true)
    private val bob = Who("d2")
    private val list = OwnedDownloads()
    private var last = 0
    private fun save(name: String) { list.add(Download(++last, name)) }
    private val shown get() = list.shown.map { it.name }

    @Test fun nothingIsShownWhereNobodyIsKnown() {
        list.isThere(ann)
        save("ann.txt")
        assertEquals(listOf("ann.txt"), shown)
        list.isThere(null)
        assertEquals(emptyList<String>(), shown)
        list.isThere(Who(Who.NOBODY))
        assertEquals(emptyList<String>(), shown)
        list.isThere(ann)
        assertEquals(listOf("ann.txt"), shown)
    }

    @Test fun whatTheNextPersonSavesBeforeTheyAreKnownStaysTheirs() {
        list.isThere(ann)
        save("ann.txt")
        list.isThere(bob)
        assertEquals(emptyList<String>(), shown)
        save("bob.txt")
        assertEquals(listOf("bob.txt"), shown)
        list.isThere(bob.copy(user = "u2"))
        assertEquals(listOf("bob.txt"), shown)
        assertEquals(listOf("ann.txt"), list.dropOthers(Who("d2", "u2")).map { it.name })
        assertEquals(listOf("bob.txt"), list.all.map { it.name })
    }

    @Test fun theSamePersonOnAnotherDeviceFindsItAgain() {
        list.isThere(ann)
        save("ann.txt")
        list.isThere(Who("d3"))
        save("new.txt")
        assertEquals(listOf("new.txt"), shown)
        list.isThere(Who("d3", "u1"))
        assertEquals(listOf("new.txt", "ann.txt"), shown)
        assertEquals(emptyList<Download>(), list.dropOthers(Who("d3", "u1")))
    }

    @Test fun twoWhoWereNeverKnownDoNotGetEachOthers() {
        list.isThere(ann)
        save("ann.txt")
        list.isThere(bob)
        save("bob.txt")
        list.isThere(Who("d3"))
        save("eve.txt")
        assertEquals(listOf("eve.txt"), shown)
        list.isThere(Who("d3", "u1"))
        assertEquals(listOf("eve.txt", "ann.txt"), shown)
        assertEquals(listOf("bob.txt"), list.dropOthers(Who("d3", "u1")).map { it.name })
    }

    @Test fun aListFromBeforeTheAppNotedWhoseIsOnlyOfWhoeverIsAlone() {
        list.all = listOf(Download(1, "old.txt"))
        list.isThere(Who("d1", "u1"))
        assertEquals(emptyList<String>(), shown)
        list.isThere(ann)
        assertEquals(listOf("old.txt"), shown)
        list.isThere(Who("d1"))
        assertEquals(listOf("old.txt"), shown)
    }

    @Test fun thePagesOwnSession() {
        list.isThere(Who(Who.NOBODY))
        save("open.txt")
        list.isThere(Who(Who.OWN))
        save("own.txt")
        assertEquals(listOf("own.txt"), shown)
        list.isThere(bob)
        assertEquals(emptyList<String>(), shown)
        list.isThere(Who(Who.OWN))
        assertEquals(listOf("own.txt"), shown)
    }

    @Test fun whatAGuestSavedIsNotGivenToWhoeverSignsIn() {
        list.isThere(Who(Who.NOBODY))
        save("guest.txt")
        assertEquals(listOf("guest.txt"), shown)
        list.isThere(ann)
        assertEquals(emptyList<String>(), shown)
    }

    @Test fun whatIsHiddenIsStillWhoeversItIs() {
        list.isThere(bob, isHidden = true)
        save("bob.txt")
        assertEquals(emptyList<String>(), shown)
        assertEquals(emptyList<Download>(), list.dropOthers(Who("d2", "u2")))
        list.isThere(bob)
        assertEquals(listOf("bob.txt"), shown)
    }

    @Test fun ofEachOnlySoManyAreKept() {
        list.isThere(ann)
        repeat(60) { list.add(Download(++last, "ann", state = Download.State.DONE)) }
        assertEquals(OwnedDownloads.MOST, shown.size)
        list.isThere(bob)
        save("bob.txt")
        assertEquals(OwnedDownloads.MOST + 1, list.all.size)
    }

    @Test fun whoseItIsIsWrittenDown() {
        list.isThere(ann)
        save("ann.txt")
        assertEquals(list.all.single(), Download.of(list.all.single().toMap()))
    }
}
