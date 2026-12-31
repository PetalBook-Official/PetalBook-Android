package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Test

class FirstAskTest {
    private var now = 0L
    private val later = mutableListOf<Pair<Long, () -> Unit>>()
    private var isDue = true
    private var isClear = true
    private var asked = 0
    private val first = FirstAsk({ isDue }, { isClear }, { wait, then ->
        val one = now + wait to then
        later += one
        ({ later.remove(one) })
    }) {
        asked++
        isDue = false
    }

    private fun pass(time: Long = FirstAsk.SETTLES) {
        now += time
        for (one in later.filter { it.first <= now }) if (later.remove(one)) one.second()
    }

    @Test fun nothingIsAskedBeforeThePageOfSomebodySignedInIsThere() {
        first.changed()
        pass()
        assertEquals(0, asked)
    }

    @Test fun itComesOnceAMomentAfterThatPageSaidItIsThere() {
        first.signedIn()
        assertEquals(0, asked)
        pass()
        assertEquals(1, asked)
        first.signedIn()
        first.changed()
        pass()
        assertEquals(1, asked)
    }

    @Test fun whileSomethingLiesOverThePageItWaits() {
        isClear = false
        first.signedIn()
        pass()
        assertEquals(0, asked)
        isClear = true
        first.changed()
        pass()
        assertEquals(1, asked)
    }

    @Test fun whatComesOverThePageInThatMomentIsNotAskedOver() {
        first.signedIn()
        isClear = false
        pass()
        assertEquals(0, asked)
    }

    @Test fun aDialogThatOpensAndGoesStartsTheMomentAnew() {
        first.signedIn()
        pass(FirstAsk.SETTLES - 1)
        first.changed()
        pass(FirstAsk.SETTLES - 1)
        assertEquals(0, asked)
        pass(1)
        assertEquals(1, asked)
    }

    @Test fun nothingIsAskedOfSomebodyWhoHasLeft() {
        first.signedIn()
        first.left()
        pass()
        first.changed()
        pass()
        assertEquals(0, asked)
    }

    @Test fun whereNoQuestionIsDueNoneComes() {
        isDue = false
        first.signedIn()
        pass()
        assertEquals(0, asked)
    }
}
