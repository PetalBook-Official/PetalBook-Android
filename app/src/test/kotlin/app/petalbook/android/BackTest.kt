package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackTest {
    @Test fun anInterfaceThatSaysNothingIsAsked() {
        val back = Back()
        assertTrue(back.isOurs)
        assertEquals(Back.Answer.ASK, back.answer)
        back.documentStarts()
        assertEquals(Back.Answer.ASK, back.answer)
    }

    @Test fun oneThatSaysItIsToldOnlyAfterYes() {
        val back = Back()
        back.said(false)
        assertFalse(back.isOurs)
        assertEquals(Back.Answer.SYSTEM, back.answer)
        back.said(true)
        assertTrue(back.isOurs)
        assertEquals(Back.Answer.TELL, back.answer)
    }

    @Test fun aNewDocumentHasToSayItAnew() {
        val back = Back()
        back.said(true)
        back.documentStarts()
        assertFalse(back.isOurs)
        assertEquals(Back.Answer.SYSTEM, back.answer)
        back.said(true)
        assertEquals(Back.Answer.TELL, back.answer)
    }

    @Test fun aPressIsSettledOnce() {
        val back = Back()
        val first = back.press()!!
        assertNull(back.press())
        assertTrue(back.settle(first))
        assertFalse(back.settle(first))
        val second = back.press()!!
        assertFalse(back.settle(first))
        assertTrue(back.settle(second))
    }

    @Test fun afterTheAppWasLeftNoPressIsOpen() {
        val back = Back()
        val press = back.press()!!
        back.forget()
        assertFalse(back.settle(press))
    }

    @Test fun aNewDocumentOwesNoAnswer() {
        val back = Back()
        val press = back.press()!!
        back.documentStarts()
        assertFalse(back.settle(press))
        assertTrue(back.press() != null)
    }

    @Test fun thePageStopsBeforeTheAppLeaves() {
        assertTrue(Back.PAGE < Back.APP)
        assertTrue("Date.now() < 5 " in Back.script(5))
    }
}
