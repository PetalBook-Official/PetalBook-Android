package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MenuTest {
    private val ids = setOf("home", "search", "new", "notifications", "me")
    private fun one(id: String, vararg more: Pair<String, Any?>) =
        mapOf("id" to id, "label" to "A $id", "detail" to "into it", "icon" to mapOf("ios" to "doc", "android" to "note_add"), "disabled" to false) + more
    private fun read(choices: Any?, entry: Any? = "new") = (Call.read("menu.choose", mapOf("entry" to entry, "choices" to choices), ids) as Call.Choose).choices
    private fun isRefused(choices: Any?, entry: Any? = "new") = (runCatching { read(choices, entry) }.exceptionOrNull() as? Refusal)?.code == "denied"

    @Test fun theChoicesAreReadInTheirOrder() {
        assertEquals(
            Call.Choose("new", listOf(MenuChoice("z", "A z", "into it", "note_add", true), MenuChoice("a", "A a", "into it", "note_add", false))),
            Call.read("menu.choose", mapOf("entry" to "new", "choices" to listOf(one("z"), one("a", "disabled" to true))), ids),
        )
    }

    @Test fun whatIsNotNeededMayBeMissing() {
        assertEquals(listOf(MenuChoice("a", "A", null, null, true)), read(listOf(mapOf("id" to "a", "label" to "A"))))
        assertEquals(listOf(MenuChoice("a", "A", null, null, true)), read(listOf(mapOf("id" to "a", "label" to "A", "detail" to " ", "icon" to null, "disabled" to null))))
    }

    @Test fun anIconThatIsNoneIsLeftOut() {
        for (icon in listOf(null, "note_add", 1, emptyMap<String, Any>(), mapOf("ios" to "doc"), mapOf("android" to 3)))
            assertEquals(null, read(listOf(one("a", "icon" to icon))).single().icon)
        // The name is of a picture that a later app may have.
        assertEquals("rocket", read(listOf(one("a", "icon" to mapOf("android" to "rocket")))).single().icon)
    }

    @Test fun whatIsNotRightIsRefused() {
        for (wrong in listOf(null, "page", emptyList<Any>(), listOf("page"), listOf(null), listOf(one("a"), one("a")), List(MenuChoice.MOST + 1) { one("$it") })) assertTrue("$wrong", isRefused(wrong))
        for (wrong in listOf("id" to null, "id" to "", "id" to 1, "id" to "x".repeat(201), "label" to null, "label" to 1, "label" to " \n", "detail" to 1, "disabled" to "true", "disabled" to 1))
            assertTrue("$wrong", isRefused(listOf(one("a", wrong))))
        for (entry in listOf(null, 1, "", "calendar")) assertTrue("$entry", isRefused(listOf(one("a")), entry))
    }

    @Test fun longWordsAreCutAndStayOnTheirLine() {
        val choice = read(listOf(one("a", "label" to "new\n\tpage\u2028now", "detail" to "x".repeat(5000)))).single()
        assertEquals("new page now", choice.label)
        assertEquals(MenuChoice.LONGEST, choice.detail!!.length)
        // Not in the middle of a character that takes two.
        assertEquals("x".repeat(MenuChoice.LONGEST - 1), read(listOf(one("a", "label" to "x".repeat(MenuChoice.LONGEST - 1) + "\uD83C\uDF38"))).single().label)
    }

    private val answers = mutableListOf<String>()
    private fun MenuTurn.asks(name: String) = begins { answers += "$name:$it" }

    @Test fun everyCallGetsOneAnswer() {
        val turn = MenuTurn()
        turn.ends("nobody asked")
        turn.asks("a")
        assertTrue(turn.isOpen)
        turn.ends("page")
        assertFalse(turn.isOpen)
        // The menu that goes says so as well.
        turn.ends(null)
        turn.asks("b")
        turn.ends(null)
        turn.ends("page")
        assertEquals(listOf("a:page", "b:null"), answers)
    }

    @Test fun askedAgainWhileItIsOpenTheFirstIsAnsweredNull() {
        val turn = MenuTurn()
        turn.asks("a")
        turn.asks("b")
        assertEquals(listOf("a:null"), answers)
        turn.ends("page")
        assertEquals(listOf("a:null", "b:page"), answers)
    }

    @Test fun anAnswerThatLeadsToTheNextMenuDoesNotEndThat() {
        val turn = MenuTurn()
        turn.begins { turn.asks("b") }
        turn.ends("more")
        assertTrue(turn.isOpen)
        assertEquals(emptyList<String>(), answers)
    }

    @Test fun aSecondPressWaitsForTheMenuOfTheFirst() {
        val turn = MenuTurn()
        assertTrue(turn.presses(true, 1000))
        // To the page it would be the one that closes what is not there yet.
        assertFalse(turn.presses(true, 1100))
        assertFalse(turn.presses(true, 1000 + MenuTurn.WAITS - 1))
        assertTrue(turn.presses(true, 1000 + MenuTurn.WAITS))
        turn.asks("a")
        turn.ends(null)
        // It came: the next press is a new one.
        assertTrue(turn.presses(true, 1000 + MenuTurn.WAITS + 10))
    }

    @Test fun otherPressesDoNotWait() {
        val turn = MenuTurn()
        assertTrue(turn.presses(true, 1000))
        assertTrue(turn.presses(false, 1100))
        assertTrue(turn.presses(false, 1110))
        assertTrue(turn.presses(true, 1200))
        turn.forget()
        assertTrue(turn.presses(true, 1210))
    }

    @Test fun aMenuThatThePageHasGoneOnFromIsNotShown() {
        val turn = MenuTurn()
        assertTrue(turn.isWanted(900))
        turn.presses(true, 1000)
        turn.presses(false, 1100)
        assertFalse(turn.isWanted(1200))
        // Once: what is asked for after that has a press of its own.
        assertTrue(turn.isWanted(1300))
        turn.presses(true, 2000)
        turn.presses(false, 2100)
        turn.presses(true, 2200)
        assertTrue(turn.isWanted(2300))
        // It never asked, and this is another time.
        turn.presses(false, 2400)
        assertTrue(turn.isWanted(2400 + MenuTurn.WAITS))
        // Without a press on New before it, nothing was taken back.
        turn.asks("a")
        turn.presses(false, 9000)
        assertTrue(turn.isWanted(9100))
    }

    @Test fun whereThePageDrawsItsOwnEveryPressIsSent() {
        val turn = MenuTurn()
        turn.failed()
        assertTrue(turn.presses(true, 1000))
        assertTrue(turn.presses(true, 1100))
        // It asks again, and that works.
        turn.asks("a")
        turn.ends(null)
        assertTrue(turn.presses(true, 1110))
        assertFalse(turn.presses(true, 1120))
        // Another document asks for the app's again.
        turn.forget()
        assertTrue(turn.presses(true, 1200))
        assertFalse(turn.presses(true, 1300))
    }

    @Test fun theKeyboardComesOnceForAFieldSoonAfterAChoice() {
        val wait = FieldWait()
        assertFalse(wait.entered(1000))
        wait.chosen(1000)
        assertTrue(wait.entered(1200))
        assertFalse(wait.entered(1300))
        wait.chosen(2000)
        assertFalse(wait.entered(2000 + FieldWait.LONGEST + 1))
        assertFalse(wait.entered(2100))
        wait.chosen(9000)
        wait.forget()
        assertFalse(wait.entered(9100))
    }

    @Test fun theKeyboardIsAskedForUntilItStays() {
        val wait = FieldWait()
        assertEquals(FieldWait.Step.END, wait.step(1000, isUp = false, isInField = true))
        wait.chosen(1000)
        wait.entered(1100)
        assertEquals(FieldWait.Step.LOOK_AGAIN, wait.step(1100, isUp = false, isInField = false))
        assertEquals(FieldWait.Step.ASK, wait.step(1200, isUp = false, isInField = true))
        assertEquals(FieldWait.Step.LOOK_AGAIN, wait.step(1300, isUp = true, isInField = true))
        // The web view took it away again.
        assertEquals(FieldWait.Step.ASK, wait.step(1400, isUp = false, isInField = true))
        assertEquals(FieldWait.Step.LOOK_AGAIN, wait.step(1500, isUp = true, isInField = true))
        assertEquals(FieldWait.Step.END, wait.step(1600, isUp = true, isInField = true))
        // Put away by the person after that, it stays away.
        assertEquals(FieldWait.Step.END, wait.step(1700, isUp = false, isInField = true))
    }

    @Test fun theKeyboardIsNotAskedForWithoutEnd() {
        val wait = FieldWait()
        wait.chosen(1000)
        wait.entered(1000)
        assertEquals(FieldWait.Step.END, wait.step(1001 + FieldWait.ASKS, isUp = false, isInField = true))
        wait.chosen(5000)
        wait.entered(5000)
        wait.forget()
        assertEquals(FieldWait.Step.END, wait.step(5100, isUp = false, isInField = true))
    }

    /** A phone of 411 × 914 at three pixels to the dp; New is in the middle of its bar. */
    private fun place(wide: Int = 720, tall: Int = 400, from: Int = 540, to: Int = 700, top: Int = 2480) = MenuPlace.over(from, to, top, Box(0, 72, 1233, 2742), wide, tall, 24, 36)

    @Test fun anIconGrowsWithTheWordsButNotWithoutEnd() {
        assertEquals(1f, MenuPlace.growth(48f, 48f), 0f)
        assertEquals(1.3f, MenuPlace.growth(62.4f, 48f), 0.001f)
        assertEquals(1.5f, MenuPlace.growth(96f, 48f), 0f)
        // Smaller text leaves it as it is.
        assertEquals(1f, MenuPlace.growth(40.8f, 48f), 0f)
    }

    @Test fun itStandsOverTheMiddleOfItsEntry() = assertEquals(Box(260, 2056, 980, 2456), place())

    @Test fun itKeepsClearOfTheEdges() {
        assertEquals(36, place(from = 0, to = 200).left)
        assertEquals(1233 - 36, place(from = 1033, to = 1233).right)
        // Too tall, it ends under the status bar, and scrolls.
        assertEquals(72 + 24, place(tall = 9000).top)
        assertEquals(2456, place(tall = 9000).bottom)
        // Too wide for the window: from edge to edge.
        assertEquals(Box(36, 2056, 1197, 2456), place(wide = 3000))
    }

    @Test fun withoutRoomThereIsNone() = assertEquals(0, place(top = 90).run { bottom - top })
}
