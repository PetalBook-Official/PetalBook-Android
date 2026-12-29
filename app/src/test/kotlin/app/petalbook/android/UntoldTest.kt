package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Test

class UntoldTest {
    private class Window : Arrivals.Window {
        val said = mutableListOf<SharedBox.Outcome>()
        override fun reading(cancel: () -> Unit) = {}
        override fun read(outcome: SharedBox.Outcome) { said += outcome }
    }
    private val untold = Untold()
    private val full = SharedBox.Outcome.Nothing(SharedBox.Why.DEVICE_FULL)
    private val broken = SharedBox.Outcome.Nothing(SharedBox.Why.UNREADABLE, "a")

    @Test fun aFailureWithoutAWindowWaitsForTheNextOne() {
        untold.say(full)
        untold.say(broken)
        // Neither has anything to say.
        untold.say(SharedBox.Outcome.Kept("x"))
        untold.say(SharedBox.Outcome.Canceled)
        val first = Window().also { untold.window = it }
        assertEquals("the last one", listOf(broken), first.said)
        untold.window = null
        assertEquals("once", emptyList<Any>(), Window().also { untold.window = it }.said)
    }

    @Test fun aTextThatWasLeftOutWaitsToo() {
        val without = SharedBox.Outcome.Kept("x", isTooLong = true)
        untold.say(without)
        assertEquals(listOf(without), Window().also { untold.window = it }.said)
    }

    @Test fun aWindowThatIsThereHearsAllAtOnce() {
        val window = Window().also { untold.window = it }
        untold.say(full)
        untold.say(SharedBox.Outcome.Kept("x"))
        assertEquals(listOf(full, SharedBox.Outcome.Kept("x")), window.said)
    }
}
