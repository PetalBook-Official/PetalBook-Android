package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
}
