package app.petalbook.android

/**
 * Whether the page wants the bar at the bottom. It takes the bar away while one types and wants it back once it has heard
 * that the keyboard goes. That answer may come when the keyboard is gone already, and the place of the bar would lie open
 * until then. So the bar is taken to be wanted from the moment the keyboard begins to go, if it was before the keyboard came
 * and nothing else has happened that takes it away: another page, a dialog.
 */
class BarWish(private val after: (Long, () -> Unit) -> () -> Unit, private val changed: () -> Unit) {
    private var said = false
    /** Taken to be wanted: the page has not answered yet. */
    private var isTrusted = false
    /** What the page wanted without a keyboard, on the page it is on. */
    private var before = false
    private var isTyping = false
    private var hasLayer = false
    private var page: String? = null
    private var stopWaiting: (() -> Unit)? = null

    val isWanted get() = said || isTrusted

    /** The page has said it. A "no" may still be the one for the keyboard, sent before the page heard that it goes. */
    fun says(wanted: Boolean) {
        said = wanted
        if (wanted) trust(false)
        if (!isTyping && !isTrusted) before = wanted
    }

    fun keyboardComes() {
        isTyping = true
        trust(false)
    }

    /** [moves]: it goes for good. Without a movement it may be back in a moment, while a phone turns. */
    fun keyboardGoes(moves: Boolean) {
        isTyping = false
        if (moves && before && !hasLayer) trust(true)
    }

    /** It has gone, and the page has some time left to answer. */
    fun keyboardIsGone() {
        if (isTrusted && stopWaiting == null) stopWaiting = after(ANSWER) { doubt() }
    }

    fun layer(open: Boolean) {
        hasLayer = open
        if (open) doubt()
    }

    fun isOn(page: String) {
        if (page == this.page) return
        // The first page that is named is the one that was there.
        val another = this.page != null
        this.page = page
        if (another) before = said && !isTyping
        if (another) doubt()
    }

    /** The page is loaded again. */
    fun forget() {
        trust(false)
        said = false
        before = false
        hasLayer = false
        page = null
    }

    private fun doubt() {
        if (!isTrusted) return
        trust(false)
        before = said
        if (!said) changed()
    }

    private fun trust(yes: Boolean) {
        isTrusted = yes
        stopWaiting?.invoke()
        stopWaiting = null
    }

    companion object {
        const val ANSWER = 2000L
    }
}
