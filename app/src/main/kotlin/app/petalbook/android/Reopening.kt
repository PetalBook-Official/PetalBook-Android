package app.petalbook.android

/** Which address to open when the page was lost, and when it is no use to go on by itself. */
class Reopening(private val origin: String) {
    /** The page the person was on: always one that the interface draws, never a file of it or an answer of the server. */
    var address = "$origin/"
        private set
    private val losses = ArrayDeque<Long>()
    private val refusals = ArrayDeque<Long>()

    /** [path]: of [url], decoded. */
    fun visited(url: String, path: String) {
        if (Route.isInterface(path)) address = url
    }

    /**
     * The page was lost at [now], in milliseconds. False: it is not to be opened again without the person, as it was lost
     * twice within ten seconds or three times within ten minutes; and then the start page is what opens next, as it may be
     * this one page that cannot be kept open.
     */
    fun lost(now: Long): Boolean {
        losses.removeAll { now - it >= LONG }
        val again = losses.isNotEmpty() && now - losses.last() < SHORT || losses.size >= 2
        losses.addLast(now)
        if (again) address = "$origin/"
        return !again
    }

    /**
     * The page led to something at [now] that is not shown, and gives way to [address]. That is no loss of the page; only one
     * that does it by itself each time it opens has to end: false for the fourth within ten seconds.
     */
    fun refused(now: Long): Boolean {
        refusals.removeAll { now - it >= SHORT }
        refusals.addLast(now)
        return refusals.size <= 3
    }

    /** The person asks for it. */
    fun retry(): String {
        losses.clear()
        refusals.clear()
        address = "$origin/"
        return address
    }

    companion object {
        const val SHORT = 10_000L
        const val LONG = 600_000L
    }
}
