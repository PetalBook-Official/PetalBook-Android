package app.petalbook.android

/** What back would do now, as the page says it: `nav.back.state`, Core's docs/design/apps.md §7.6. */
data class BackState(val does: Does, val asks: Boolean) {
    enum class Does {
        /** Nothing in the app is before this: back is the system's. */
        NONE,
        /** It closes a layer or is a step inside the page. The page draws it. */
        WEB,
        /** It leads to another page. The app draws it, with its pictures. */
        SHELL,
    }

    companion object {
        /** A document that has said nothing yet. */
        val UNKNOWN = BackState(Does.NONE, false)
    }
}

/**
 * Whether the app has a word in the system's back at all. Only the page knows whether there is something to go back to:
 * `WebView.canGoBack` leaves out steps of the history that were made without a touch, and `WebView.goBack` jumps over them.
 *
 * It also numbers what is sent: one more each time, for as long as the app runs, whatever document is there. [sent]: the
 * last number that was given.
 */
class Back(private var sent: Int = 0) {
    var state = BackState.UNKNOWN
        private set
    /** [moves]: how often the page had taken one when this was made. */
    data class Press(val number: Int, val until: Long, val moves: Int)
    private var settled = sent
    private var moves = 0
    private var until = 0L
    /** [moves] when [until] was set. */
    private var movesThen = 0

    /** Whether the callback for back is there now. Without it the system shows where back leads, and goes there. */
    var isOurs = false
        private set

    fun said(state: BackState) {
        this.state = state
    }

    /** A new document, or the end of the page's process: what the one before said no longer holds. */
    fun documentStarts() {
        state = BackState.UNKNOWN
        forget()
    }

    /**
     * What [isOurs] is to be now. While the keyboard is up nothing is registered: what comes last is asked first, and the
     * keyboard would no longer be put away by the first back. In the middle of a gesture nothing changes, as the system has
     * decided whose it is.
     */
    fun decide(keyboardUp: Boolean, gestureRuns: Boolean): Boolean {
        val wanted = state.does != BackState.Does.NONE
        if (wanted != isOurs && !gestureRuns && !(wanted && keyboardUp)) isOurs = wanted
        return isOurs
    }

    /**
     * A back that the page has to take in time. While it takes nothing, those that follow have no longer than the first:
     * the app is left for that one, and no other may be taken after it.
     */
    fun press(now: Long): Press {
        if (settled == sent || moves != movesThen) {
            until = now + PAGE
            movesThen = moves
        }
        return Press(++sent, until, moves)
    }

    /** The app was left: what the page still owes is of no interest. */
    fun forget() {
        settled = sent
    }

    /** The page took the press of this number, and with it all before. What comes late changes nothing. */
    fun took(number: Int) {
        if (number !in settled + 1..sent) return
        settled = number
        moves++
    }

    /** The page was too busy to get the press of this number in time. It is alive again: the app is not left for it. */
    fun missed(number: Int) {
        if (number !in settled + 1..sent) return
        settled = number
        moves++
    }

    /** The time of [press] is over. True: the page has taken nothing since, and the app does not wait for it any longer. */
    fun isStuck(press: Press): Boolean {
        if (press.number <= settled || press.moves != moves) return false
        forget()
        return true
    }

    companion object {
        /** How long the page may take to take a back, in milliseconds. After that it is not told of it any more. */
        const val PAGE = 1000L

        /** How long the app waits: longer, so that what the page did just in time is heard before the app leaves. */
        const val APP = 1500L
    }
}
