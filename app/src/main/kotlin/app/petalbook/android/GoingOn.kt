package app.petalbook.android

/**
 * A sign-out goes on that the app was ended in the middle of, and no page is open until it is known whether the person is out: what is typed in one would go
 * with the rest, and nobody was shown it. One for the whole app, as another window may come meanwhile. On the main thread.
 */
class GoingOn {
    /** What becomes of a page that is held. */
    class Page(val clears: () -> Unit, val opens: () -> Unit)
    enum class Does { OPENS, ASKS, WAITS }

    private var held: Page? = null

    /** A page is to be opened. [isWanted]: such a sign-out is on the disk. [isAsking]: this process is at one already. The last page is the one that counts. */
    fun opens(isWanted: Boolean, isAsking: Boolean, page: Page): Does {
        val does = when {
            held != null -> Does.WAITS
            isWanted && !isAsking -> Does.ASKS
            else -> return Does.OPENS
        }
        held = page
        return does
    }

    fun ends(isOut: Boolean) {
        val page = held ?: return
        held = null
        if (isOut) page.clears() else page.opens()
    }
}
