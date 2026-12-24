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
 */
class Back {
    var state = BackState.UNKNOWN
        private set
    private var press = 0
    private var isOpen = false

    /** Whether the callback for back is there now. Without it the system shows where back leads, and goes there. */
    var isOurs = false
        private set

    fun said(state: BackState) {
        this.state = state
    }

    /** A new document, or the end of the page's process: what the one before said no longer holds. */
    fun documentStarts() {
        state = BackState.UNKNOWN
        isOpen = false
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

    /** A back that the page has to take. Null: it has not taken the one before, and gets no second one. */
    fun press(): Int? {
        if (isOpen) return null
        isOpen = true
        return ++press
    }

    /** The app was left: what the page still owes is of no interest. */
    fun forget() {
        isOpen = false
    }

    /** The page took [press], or its time is over. True for the first of the two: what comes later changes nothing. */
    fun settle(press: Int): Boolean {
        if (!isOpen || press != this.press) return false
        isOpen = false
        return true
    }

    companion object {
        /** How long the page may take to take a back, in milliseconds. After that it is not told of it any more. */
        const val PAGE = 1000L

        /** How long the app waits: longer, so that what the page did just in time is heard before the app leaves. */
        const val APP = 1500L
    }
}
