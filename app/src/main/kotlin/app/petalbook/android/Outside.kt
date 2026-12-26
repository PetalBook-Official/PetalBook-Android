package app.petalbook.android

/**
 * A sign-in at a provider, in the browser over the app: from the page's call to its answer. There is one for the whole app and not for
 * each window: Android may take the window away while the person is in the browser, and what comes back is then kept for the next one.
 * All of it on the main thread; [work] is where the server is asked.
 */
class Outside(private val app: AppSignIn, private val work: (() -> Unit) -> Unit, private val main: (() -> Unit) -> Unit, private val now: () -> Long) {
    /** The app's window that is there now. */
    interface Window {
        /** False: there is no browser. */
        fun open(url: String): Boolean
        /** Away with the browser. */
        fun close()
        /** Does [work] after that time; what it gives stops it. */
        fun after(milliseconds: Long, work: () -> Unit): () -> Unit
        /** The page that asked is gone, and somebody is signed in: the one that is there has to look anew. */
        fun looksAgain()
        /** The server has no sign-in for apps, and so no way back from a provider either. */
        fun saysUnsupported()
    }

    /** [answer] is false where the page that asked is not there any more. */
    private class Trip(val way: AppSignIn.Way, val answer: (Map<String, Any?>) -> Boolean, var until: Long) {
        var asked: AppSignIn.Asked? = null
        var isLeft = false
        var isBack = false
        @Volatile var isOver = false
    }

    private var trip: Trip? = null
    val isOpen get() = trip != null
    private var limit: (() -> Unit)? = null
    /** Somebody was signed in while no window was there. */
    private var isNews = false

    var window: Window? = null
        set(value) {
            limit?.invoke()
            limit = null
            field = value
            if (value == null) return
            trip?.let(::watch)
            if (isNews) value.looksAgain()
            isNews = false
        }

    /** A new one ends the one before. */
    fun begin(way: AppSignIn.Way, answer: (Map<String, Any?>) -> Boolean) {
        cancel()
        val trip = Trip(way, answer, now() + TO_OPEN).also { this.trip = it }
        watch(trip)
        work {
            if (trip.isOver) return@work
            val (asked, why) = app.ask(way)
            main {
                if (trip.isOver) return@main
                if (asked != null) return@main open(trip, asked)
                // The page would say that something was not found. Of an organization that is so: the person is in it no more.
                val isUnsupported = why == "not_found" && way.tenant == null
                if (isUnsupported) window?.saysUnsupported()
                end(trip, if (isUnsupported) AppSignIn.result("canceled") else AppSignIn.failed(why))
            }
        }
    }

    private fun open(trip: Trip, asked: AppSignIn.Asked) {
        trip.asked = asked
        if (window?.open(asked.request.url) != true) end(trip, AppSignIn.failed(null))
    }

    private fun watch(trip: Trip) {
        limit?.invoke()
        if (trip.isBack) return
        limit = window?.after((trip.until - now()).coerceAtLeast(0)) {
            if (trip.isLeft) givesUp(trip, AppSignIn.failed("expired")) else end(trip, AppSignIn.failed(null))
        }
    }

    /** The browser is over the app. */
    fun left() {
        val trip = trip?.takeIf { it.asked != null && !it.isLeft } ?: return
        trip.isLeft = true
        trip.until = now() + TO_RETURN
        watch(trip)
    }

    /** The app is in front again. If nothing came back before that, the person has closed the browser. */
    fun returned() { trip?.takeIf { it.isLeft && !it.isBack }?.let { givesUp(it, AppSignIn.result("canceled")) } }

    /** What the browser itself says: an address that is none of ours is an error of it. */
    fun answered(address: String?) {
        if (address == null) returned() else if (!takes(address)) trip?.takeIf { !it.isBack }?.let { end(it, AppSignIn.failed(null)) }
    }

    /** Whether this is what was asked for. Once: an address that comes again is of nothing that is open. */
    fun takes(address: String): Boolean {
        val trip = trip ?: return false
        val asked = trip.asked ?: return false
        if (trip.isBack) return false
        when (val answer = asked.request.read(address)) {
            ProviderRequest.Answer.Foreign -> return false
            is ProviderRequest.Answer.Refused -> {
                if (answer.code == "expired") work { app.givesUp(asked, evenEntered = true) }
                end(trip, AppSignIn.failed(answer.code))
            }
            is ProviderRequest.Answer.Code -> {
                trip.isBack = true
                limit?.invoke()
                window?.close()
                work {
                    val result = app.back(asked, answer.code) { trip.isOver }
                    main { end(trip, result) }
                }
            }
        }
        return true
    }

    /** The person signs out, or has closed the window for good. */
    fun cancel() { trip?.let { end(it, AppSignIn.result("canceled")) } }

    private fun givesUp(trip: Trip, answer: Map<String, Any?>) {
        trip.asked?.let { work { app.givesUp(it) } }
        end(trip, answer)
    }

    private fun end(trip: Trip, answer: Map<String, Any?>) {
        if (trip.isOver) return
        trip.isOver = true
        if (this.trip === trip) {
            this.trip = null
            limit?.invoke()
            if (trip.asked != null) window?.close()
        }
        // A page that has just opened goes on by itself with a sign-in it finds, but it may have looked before that was there.
        if (!trip.answer(answer) && answer["result"] == "signedIn" && !trip.way.isOfDevice) window?.looksAgain() ?: run { isNews = true }
    }

    companion object {
        /** The browser has to be there by then, and what is done in it. */
        const val TO_OPEN = 5_000L
        const val TO_RETURN = 600_000L
    }
}
