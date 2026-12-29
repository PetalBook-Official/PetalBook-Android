package app.petalbook.android

import android.content.res.Configuration

/** `keyboard.hardware`: to each document once, and then only what has changed. */
class DeskKeyboard(private val tell: (present: Boolean) -> Unit) {
    private var told: Boolean? = null

    fun documentStarts() {
        told = null
    }

    /** With `Configuration.keyboard` and `.hardKeyboardHidden`. */
    fun look(keyboard: Int, hidden: Int) {
        // The system's own word: it says QWERTY only for a real device with letters, not for volume keys, a remote or a headset, and
        // "hidden" for one that is folded or slid away.
        val present = keyboard == Configuration.KEYBOARD_QWERTY && hidden != Configuration.HARDKEYBOARDHIDDEN_YES
        if (present != told) {
            told = present
            tell(present)
        }
    }
}
