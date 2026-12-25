package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EdgesTest {
    private val shown = NavBar(visible = true, room = true)
    private val document = NavBar(visible = false, room = false)

    // A phone of 411 x 914 dp: the clock takes 52 dp, the system's bar 24, the keyboard 300, the app's bar 64.
    private fun phone(keyboard: Int = 0, clears: Boolean = true, width: Int = 822, bars: Sides = Sides(0, 104, 0, 48)) = Window(width, 2f, bars, keyboard, clears)
    private fun edges(window: Window, bar: NavBar, was: Boolean = true) = Edges.of(window, bar, 128, was)

    @Test fun theBarCountsWithWhatIsUnderIt() {
        val edges = edges(phone(), shown)
        assertEquals(Edges(Sides.NONE, true, false, 48, Insets(52, 0, 88, 0), 0), edges)
    }

    @Test fun aDocumentKeepsOnlyTheSystemsBarClear() {
        val edges = edges(phone(), document)
        assertFalse(edges.showsBar)
        assertEquals(24, edges.insets.bottom)
        // Told to show it on a page without room for it, it stays away.
        assertFalse(edges(phone(), NavBar(visible = true, room = false)).showsBar)
    }

    @Test fun underADialogThePageHoldsStill() {
        val edges = edges(phone(), NavBar(visible = false, room = true))
        assertFalse(edges.showsBar)
        assertEquals(88, edges.insets.bottom)
    }

    @Test fun anInterfaceThatDoesNotSayItHasRoomOnceTheBarWasShown() {
        assertEquals(24, edges(phone(), NavBar(visible = false), was = false).insets.bottom)
        assertEquals(88, edges(phone(), NavBar(visible = false), was = true).insets.bottom)
    }

    @Test fun theKeyboardLiesOverTheBar() {
        val edges = edges(phone(keyboard = 600), shown)
        // It stays where it is, and is not pushed over the keyboard.
        assertTrue(edges.showsBar)
        assertTrue(edges.isBarCovered)
        assertEquals(edges(phone(), shown).underBar, edges.underBar)
        assertEquals(0, edges.insets.bottom)
        assertEquals(600, edges.keyboard)
        // Gone, the bar counts again.
        assertFalse(edges(phone(), shown).isBarCovered)
        assertEquals(88, edges(phone(), shown).insets.bottom)
        // With three buttons in place of the line, and before WebView 144.
        for (window in listOf(phone(keyboard = 600, bars = Sides(0, 104, 0, 96)), phone(keyboard = 600, clears = false)))
            assertEquals(listOf(true, true, 0), edges(window, shown).run { listOf(showsBar, isBarCovered, insets.bottom) })
    }

    @Test fun aPageThatTakesTheBarAwayWhileOneTypesHasNone() {
        assertFalse(edges(phone(keyboard = 600), NavBar(visible = false, room = true)).showsBar)
        assertFalse(edges(phone(keyboard = 600), document).showsBar)
    }

    @Test fun aKeyboardThatDoesNotCoverTheBarTakesIt() {
        // 130 dp of keyboard over a bar of 64 that stands 80 high.
        val edges = edges(phone(keyboard = 260, bars = Sides(0, 0, 0, 160)), shown)
        assertFalse(edges.showsBar)
        assertEquals(0, edges.insets.bottom)
    }

    @Test fun aKeyboardThatFloatsCoversNothing() {
        // Split, floating or on the desk: the system says 0.
        val edges = edges(phone(keyboard = 0), shown)
        assertEquals(Edges(Sides.NONE, true, false, 48, Insets(52, 0, 88, 0), 0), edges)
    }

    @Test fun thePageKeepsTheRoomOfTheFloatingBarFree() {
        val room = (BarPlace.ROOM * 2f).toInt()
        // What is under it, 8, the capsule of 64, and 8 again.
        assertEquals(24 + 80, Edges.of(phone(), shown, room, true).insets.bottom)
        assertEquals(24, Edges.of(phone(), document, room, true).insets.bottom)
        assertEquals(0, Edges.of(phone(keyboard = 600), shown, room, true).insets.bottom)
    }

    @Test fun windowsOfNoRealDevice() {
        // Nothing at the edges at all.
        assertEquals(Edges(Sides.NONE, true, false, 0, Insets(0, 0, 64, 0), 0), edges(phone(bars = Sides.NONE), shown))
        // A very tall status area and a high strip below.
        assertEquals(Insets(150, 0, 100 + 64, 0), edges(phone(bars = Sides(0, 300, 0, 200)), shown).insets)
        // Something at one side only: the page is told, and the other side stays free.
        assertEquals(Insets(0, 0, 64, 90), edges(phone(bars = Sides(180, 0, 0, 0)), shown).insets)
        assertEquals(Insets(0, 90, 64, 0), edges(phone(bars = Sides(0, 0, 180, 0)), shown).insets)
        // Where the app keeps clear itself, the page is told of nothing twice.
        for (bars in listOf(Sides.NONE, Sides(0, 300, 0, 200), Sides(180, 0, 0, 0), Sides(0, 0, 180, 0)))
            assertEquals(Insets(0, 0, 64, 0), edges(phone(bars = bars, clears = false), shown).insets)
    }

    @Test fun theStripOfAKeyboardOnTheDeskLiesUnderTheBar() {
        val edges = edges(phone(keyboard = 96), shown)
        assertTrue(edges.showsBar)
        assertEquals(96, edges.underBar)
        assertEquals(48 + 64, edges.insets.bottom)
    }

    @Test fun beforeWebView144TheAppKeepsClear() {
        val edges = edges(phone(clears = false), shown)
        assertEquals(Sides(0, 104, 0, 48), edges.padding)
        // The page ends above the system's bar already.
        assertEquals(Insets(0, 0, 64, 0), edges.insets)
        assertEquals(Insets(0, 0, 0, 0), edges(phone(clears = false), document).insets)
        // The page keeps its size when the keyboard comes, and ends above the lower end of that.
        val typing = edges(phone(keyboard = 600, clears = false), shown)
        assertEquals(edges.padding, typing.padding)
        assertEquals(0, typing.insets.bottom)
        assertEquals(552, typing.keyboard)
        // Of the strip of a keyboard on the desk, too, only what is over the page.
        val strip = edges(phone(keyboard = 96, clears = false), shown)
        assertFalse(strip.isBarCovered)
        assertEquals(24, strip.keyboard / 2)
        assertEquals(24 + 64, strip.insets.bottom)
    }

    @Test fun aWideWindowHasNoBar() {
        assertTrue(edges(phone(width = 1534), shown).showsBar)
        val wide = edges(phone(width = 1536), shown)
        assertFalse(wide.showsBar)
        assertEquals(24, wide.insets.bottom)
        // The camera beside the page takes from its width only where the app keeps clear of it.
        val turned = Sides(104, 0, 0, 48)
        assertFalse(edges(phone(width = 1600, bars = turned), shown).showsBar)
        assertTrue(edges(phone(width = 1600, bars = turned, clears = false), shown).showsBar)
    }
}
