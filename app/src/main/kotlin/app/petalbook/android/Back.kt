package app.petalbook.android

/**
 * Who answers the system's back. Only the page knows whether there is something to go back to: `WebView.canGoBack` leaves
 * out steps of the history that were made without a touch, and `WebView.goBack` jumps over them.
 *
 * An interface that says `nav.back.state` gets the event `nav.back`, and only while its last word was yes. One that never
 * says it (Core does not yet) is asked at each back, and goes back in its own history.
 */
class Back {
    enum class Answer {
        /** Send `nav.back`. */
        TELL,
        /** Run [script]; where it does not say yes, back is the system's. */
        ASK,
        SYSTEM,
    }

    private var speaks = false
    private var canGoBack = false
    private var press = 0
    private var isOpen = false

    /** Whether the app answers back at all. False: the system does as if the app had no word in it. */
    val isOurs: Boolean get() = !speaks || canGoBack
    val answer: Answer get() = if (!speaks) Answer.ASK else if (canGoBack) Answer.TELL else Answer.SYSTEM

    fun said(canGoBack: Boolean) {
        speaks = true
        this.canGoBack = canGoBack
    }

    /** A new document, or the end of the page's process: what the one before said no longer holds. */
    fun documentStarts() {
        canGoBack = false
        isOpen = false
    }

    /** A press of back that the page has to answer. Null: it has not answered the one before, and gets no second one. */
    fun press(): Int? {
        if (isOpen) return null
        isOpen = true
        return ++press
    }

    /** The app was left: what the page still owes is of no interest. */
    fun forget() {
        isOpen = false
    }

    /** The page answered [press], or its time is over. True for the first of the two: what comes later changes nothing. */
    fun settle(press: Int): Boolean {
        if (!isOpen || press != this.press) return false
        isOpen = false
        return true
    }

    companion object {
        /** How long the page may take to go back, in milliseconds. After that it does not, not even when it comes to it. */
        const val PAGE = 1000L

        /** How long the app waits: longer, so that what the page did just in time is heard before the app leaves. */
        const val APP = 1500L

        // What Core keeps in each entry of its history: `idx`, how many pages are before it, and `layer`, how many menus and
        // dialogs are open on it.
        //
        // Not from [until] on, in milliseconds since 1970: the app has left by then.
        fun script(until: Long) = "(s => Date.now() < $until && s && (s.idx > 0 || s.layer > 0) ? (history.back(), true) : false)(history.state)"
    }
}
