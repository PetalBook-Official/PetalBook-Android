package app.petalbook.android

/**
 * A newer version of the app made what is on this device, and this one leaves it as it is: Core's docs/design/apps.md, "Files of another
 * version of the app". It waits here until the person was told, whatever window is there by then. On any thread.
 */
class Newer {
    /** There is something to [take]. */
    @Volatile var hearer: (() -> Unit)? = null
    private var isUntold = false

    fun found() {
        // Nobody hears it twice while the first time is still to come.
        if (synchronized(this) { isUntold.also { isUntold = true } }) return
        hearer?.invoke()
    }

    /** Whether the person is to be told, by whoever asks. */
    @Synchronized fun take() = isUntold.also { isUntold = false }

    companion object {
        /** The engine's word for it. */
        const val WORD = "newer"
    }
}
