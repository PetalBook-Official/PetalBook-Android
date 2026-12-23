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
    }

    companion object {
        // What Core keeps in each entry of its history: `idx`, how many pages are before it, and `layer`, how many menus and
        // dialogs are open on it.
        //
        // Not after [until], in milliseconds since 1970: a page that was too slow to answer must not go back later, when the
        // app has left already.
        fun script(until: Long) = "(s => Date.now() < $until && s && (s.idx > 0 || s.layer > 0) ? (history.back(), true) : false)(history.state)"
    }
}
