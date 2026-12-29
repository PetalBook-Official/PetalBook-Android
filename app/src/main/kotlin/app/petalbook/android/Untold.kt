package app.petalbook.android

/** What became of what was shared, for the window. Without one a failure waits for the next: nobody would hear of it otherwise. On the main thread. */
class Untold {
    private var last: SharedBox.Outcome? = null
    var window: Arrivals.Window? = null
        set(value) {
            field = value
            val outcome = last ?: return
            if (value == null) return
            last = null
            value.read(outcome)
        }

    fun say(outcome: SharedBox.Outcome) {
        val window = window
        if (window != null) return window.read(outcome)
        val isFailure = outcome is SharedBox.Outcome.Nothing || outcome is SharedBox.Outcome.Kept && outcome.isTooLong
        if (isFailure) last = outcome
    }
}
