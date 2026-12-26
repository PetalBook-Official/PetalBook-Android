package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PicturesTest {
    private val size = Pictures.Size(1080, 2400)
    private val pictures = Pictures<String>()
    private fun at(index: Int?, key: String = "k$index", scroll: Int = 0, scope: String = "a", isPrivate: Boolean = false, isRoot: Boolean = false) =
        pictures.page(PageEntry(key, scroll, scope, isPrivate, index, isRoot))
    private fun ask(scroll: Int = 0) = pictures.ask(scroll, size, false)
    private fun shoot(image: String, scroll: Int = 0) = pictures.take(ask(scroll)!!, image)
    private fun before(size: Pictures.Size = this.size) = when (val before = pictures.before(size)) {
        is Pictures.Before.Picture -> before.shot.image
        Pictures.Before.Private -> "private"
        Pictures.Before.Unknown -> null
    }

    @Test fun nothingIsKeptBeforeThePageSaysWhereItIs() {
        assertNull(ask())
        assertNull(before())
    }

    @Test fun backLeadsToThePictureOfThePageBefore() {
        at(0); shoot("zero")
        at(1)
        assertEquals("zero", before())
        shoot("one")
        at(2)
        assertEquals("one", before())
        at(1)
        assertEquals("zero", before())
    }

    @Test fun nothingIsBeforeTheFirst() {
        assertFalse(pictures.isFirst)
        at(0)
        assertTrue(pictures.isFirst)
        at(1)
        assertFalse(pictures.isFirst)
    }

    @Test fun fromAPlaceOfTheBarTheFingerGoesToNoPageBefore() {
        assertTrue(pictures.leadsBack)
        at(0, isRoot = true); shoot("home")
        at(1); shoot("note")
        assertTrue(pictures.leadsBack)
        at(2, isRoot = true)
        assertFalse(pictures.leadsBack)
        // The settings, which are opened from there, lead back to it.
        shoot("me")
        at(3)
        assertTrue(pictures.leadsBack)
        assertEquals("me", before())
        at(2, isRoot = true)
        assertFalse(pictures.leadsBack)
        // Said anew for the same entry, as in a window that has become wide.
        at(2)
        assertTrue(pictures.leadsBack)
    }

    @Test fun anEntryThatTookAnothersPlaceIsNotAStep() {
        at(0); shoot("zero")
        at(1); shoot("one")
        at(1, "other")
        assertEquals("zero", before())
        assertNull(pictures.ofCurrent(size, 0))
        at(2)
        assertNull(before())
    }

    @Test fun withoutItsPlaceNothingIsKnown() {
        at(0); shoot("zero")
        at(null, "x")
        assertNull(before())
        assertNull(ask())
    }

    @Test fun aPictureIsOfThePlaceThePageWasLeftAt() {
        at(0); shoot("top")
        at(0, scroll = 500)
        // The page moves on while it is asked.
        at(1)
        assertNull(before())
        at(0, scroll = 500); shoot("further", 500)
        at(1)
        assertEquals("further", before())
    }

    @Test fun aTouchRightAfterScrollingIsBeforeThePageSaysWhereItStands() {
        at(0); shoot("top")
        shoot("further", 300)
        assertEquals("further", pictures.ofCurrent(size, 300)?.image)
        assertNull(pictures.ofCurrent(size, 0))
        at(0, scroll = 300)
        at(1)
        assertEquals("further", before())
    }

    @Test fun aPageThatScrollsInABoxOfItsOwnSaysItselfWhereItStands() {
        assertEquals(0, pictures.standsAt(null))
        at(0, scroll = 349)
        assertEquals(349, pictures.standsAt(null))
        assertEquals(0, pictures.standsAt(0))
        shoot("document", pictures.standsAt(null))
        at(1)
        assertEquals("document", before())
    }

    @Test fun aPictureThatComesLateIsNotKept() {
        at(0)
        val ticket = ask()!!
        at(1)
        assertFalse(pictures.take(ticket, "late"))
        at(0)
        // The same entry again, but it was away in between.
        assertFalse(pictures.take(ticket, "late"))
        assertEquals(0, pictures.count)
    }

    @Test fun notOneIsKeptAfterTheScopeChanged() {
        at(0); shoot("zero")
        at(1)
        val ticket = ask()!!
        at(1, scope = "gone")
        assertEquals(0, pictures.count)
        assertFalse(pictures.take(ticket, "late"))
        assertNull(before())
    }

    @Test fun ofAPrivatePageThereIsNone() {
        at(0); shoot("before it was private")
        val ticket = ask()!!
        at(0, isPrivate = true)
        assertEquals(0, pictures.count)
        assertFalse(pictures.take(ticket, "late"))
        assertNull(ask())
        assertNull(pictures.ofCurrent(size, 0))
        at(1)
        assertEquals("private", before())
        pictures.drop()
        assertEquals("private", before())
        // The dialog that showed it is closed.
        at(0); shoot("safe")
        at(1)
        assertEquals("safe", before())
    }

    @Test fun theTenClosestAreKept() {
        for (n in 0..11) { at(n); shoot("$n") }
        assertEquals(10, pictures.count)
        for (n in 11 downTo 3) { at(n); assertEquals("${n - 1}", before()) }
        at(2)
        assertNull(before())
    }

    @Test fun whatDoesNotFitTheWindowIsNotUsed() {
        at(0); shoot("zero")
        at(1)
        assertNull(before(Pictures.Size(2400, 1080)))
    }

    @Test fun inTheBackgroundAllGo() {
        at(0); shoot("zero")
        at(1)
        val ticket = ask()!!
        pictures.drop()
        assertFalse(pictures.take(ticket, "late"))
        assertNull(before())
        assertTrue(shoot("one"))
    }
}
