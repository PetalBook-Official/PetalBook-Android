package app.petalbook.android

import android.content.res.Configuration.HARDKEYBOARDHIDDEN_NO
import android.content.res.Configuration.HARDKEYBOARDHIDDEN_YES
import android.content.res.Configuration.KEYBOARD_12KEY
import android.content.res.Configuration.KEYBOARD_NOKEYS
import android.content.res.Configuration.KEYBOARD_QWERTY
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** `keyboard.hardware`: Core's `apps.md` §7.8. */
class DeskKeyboardTest {
    private val told = mutableListOf<Boolean>()
    private val desk = DeskKeyboard(told::add)
    private fun connected() = desk.look(KEYBOARD_QWERTY, HARDKEYBOARDHIDDEN_NO)
    private fun none() = desk.look(KEYBOARD_NOKEYS, HARDKEYBOARDHIDDEN_YES)

    @Test fun theEventIsDeclared() {
        for (place in Place.entries) assertTrue("keyboard.hardware" in Call.listedEvents(place, hasEngine = false, hasPlaces = false))
    }

    @Test fun onlyAKeyboardWithLettersThatCanBeTypedOnCounts() {
        for ((keyboard, hidden, present) in listOf(
            Triple(KEYBOARD_QWERTY, HARDKEYBOARDHIDDEN_NO, true),
            // Folded away, or slid shut.
            Triple(KEYBOARD_QWERTY, HARDKEYBOARDHIDDEN_YES, false),
            // Volume keys, a remote and a headset leave it at this.
            Triple(KEYBOARD_NOKEYS, HARDKEYBOARDHIDDEN_NO, false),
            Triple(KEYBOARD_12KEY, HARDKEYBOARDHIDDEN_NO, false),
        )) {
            desk.documentStarts()
            told.clear()
            desk.look(keyboard, hidden)
            assertEquals("$keyboard $hidden", listOf(present), told)
        }
    }

    @Test fun aDocumentHearsItOnceAndThenEachChange() {
        desk.documentStarts()
        none()
        none()
        connected()
        connected()
        none()
        assertEquals(listOf(false, true, false), told)
    }

    @Test fun aNewDocumentHearsItAgain() {
        desk.documentStarts()
        connected()
        desk.documentStarts()
        connected()
        connected()
        assertEquals(listOf(true, true), told)
    }
}
