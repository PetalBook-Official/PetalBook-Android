package app.petalbook.android

import app.petalbook.android.BackGesture.Edge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The orders in which things can come. */
class BackGestureTest {
    private var time = 1_000_000L
    private var state = BackState(BackState.Does.SHELL, false)
    private var animates = true
    private var frees = 0
    private val log = mutableListOf<String>()
    private val timers = mutableListOf<Pair<Long, () -> Unit>>()
    private fun drain() = log.toList().also { log.clear() }

    private val stage = object : BackGesture.Stage {
        override fun begin(edge: Edge, asks: Boolean): Boolean { if (animates) log += "begin $edge${if (asks) " asks" else ""}"; return animates }
        override fun move(progress: Float) { log += "move $progress" }
        override fun giveUp() { log += "give up" }
        override fun leave() { log += "leave" }
        override fun lift() { log += "lift" }
        override fun putBack() { log += "put back" }
        override fun clear() { log += "clear"; gesture.uncovered() }
    }
    private val page = object : BackGesture.Page {
        override fun backing(phase: String, progress: Float, edge: Edge) { log += "backing $phase $progress $edge" }
        override fun back(began: Long?) { log += "back ${began?.minus(1_000_000)}" }
        override fun gone() { log += "gone" }
        override fun leaveApp() { log += "leave app" }
        override fun isFree() { frees++ }
    }
    private val clock = object : BackGesture.Clock {
        override fun now() = time
        override fun after(milliseconds: Long, act: () -> Unit): () -> Unit {
            val timer = time + milliseconds to act
            timers += timer
            return { timers.remove(timer) }
        }
    }
    private val gesture: BackGesture = BackGesture(stage, page, clock) { state }

    private fun pass(milliseconds: Long) {
        val end = time + milliseconds
        while (true) {
            val next = timers.filter { it.first <= end }.minByOrNull { it.first } ?: break
            timers.remove(next)
            time = next.first
            next.second()
        }
        time = end
    }
    private fun does(does: BackState.Does, asks: Boolean = false) { state = BackState(does, asks) }
    private fun swipe(edge: Edge = Edge.LEFT, vararg to: Float = floatArrayOf(0.5f)) {
        gesture.down()
        gesture.taken()
        gesture.started(edge)
        to.forEach(gesture::progressed)
    }

    @Test fun aPageGoesWithTheFingerAndThePictureIsLiftedWhenItIsThere() {
        swipe(Edge.RIGHT, 0f, 0.2f, 0.6f)
        pass(700)
        gesture.invoked()
        assertEquals(listOf("begin RIGHT", "move 0.2", "move 0.6", "leave", "back 0"), drain())
        assertTrue(gesture.isWaiting)
        gesture.answered(true)
        assertEquals(listOf("lift"), drain())
        pass(10_000)
        assertEquals(emptyList<String>(), drain())
    }

    @Test fun aPageThatStaysIsPutBack() {
        swipe()
        gesture.invoked()
        drain()
        gesture.answered(false)
        gesture.answered(true)
        assertEquals(listOf("put back"), drain())
    }

    @Test fun aPageThatNeverAnswersIsSeenAfterFourSeconds() {
        swipe()
        gesture.invoked()
        drain()
        pass(3_999)
        assertEquals(emptyList<String>(), drain())
        pass(1)
        assertEquals(listOf("lift"), drain())
        gesture.answered(true)
        assertEquals(emptyList<String>(), drain())
    }

    @Test fun givenUpNothingIsSent() {
        swipe()
        gesture.cancelled()
        assertEquals(listOf("begin LEFT", "move 0.5", "give up"), drain())
    }

    @Test fun aButtonMovesNothingAndSaysNoTime() {
        // Android 14 and 15 say that a gesture starts, also for a button; a key says nothing before.
        gesture.started(Edge.LEFT)
        gesture.progressed(0f)
        gesture.invoked()
        gesture.invoked()
        assertEquals(listOf("back null", "back null"), drain())
        assertFalse(gesture.isWaiting)
    }

    @Test fun aLayerIsToldOfTheFinger() {
        does(BackState.Does.WEB)
        swipe(Edge.LEFT, 0f, 0.1f, 0.3f)
        gesture.invoked()
        assertEquals(listOf("backing begin 0.1 LEFT", "backing move 0.3 LEFT", "back 0"), drain())
        assertFalse(gesture.isWaiting)
        pass(5_000)
        assertEquals(emptyList<String>(), drain())
    }

    @Test fun aFingerThatRestsIsRepeated() {
        does(BackState.Does.WEB)
        swipe(Edge.LEFT, 0.3f)
        drain()
        pass(950)
        assertEquals(List(3) { "backing move 0.3 LEFT" }, drain())
        gesture.progressed(0.4f)
        pass(299)
        assertEquals(listOf("backing move 0.4 LEFT"), drain())
        gesture.cancelled()
        pass(5_000)
        assertEquals(listOf("backing cancel 0.4 LEFT"), drain())
    }

    @Test fun whatWasSaidWhenTheFingerCameDownCounts() {
        does(BackState.Does.WEB)
        gesture.down()
        // The press beside a menu closed it.
        does(BackState.Does.SHELL)
        gesture.taken()
        gesture.started(Edge.LEFT)
        gesture.progressed(0.2f)
        does(BackState.Does.NONE)
        gesture.invoked()
        assertEquals(listOf("backing begin 0.2 LEFT", "back 0"), drain())
    }

    @Test fun withoutProgressAFingerThatClosedAMenuIsStillTold() {
        // Android 11 to 13.
        does(BackState.Does.WEB)
        gesture.down()
        gesture.taken()
        does(BackState.Does.SHELL)
        pass(400)
        gesture.invoked()
        assertEquals(listOf("back 0"), drain())
        // And the next one, by a key, is for the page.
        gesture.invoked()
        assertEquals(listOf("back null"), drain())
    }

    @Test fun aTouchThatIsOverHasNoPartInAKey() {
        does(BackState.Does.WEB)
        gesture.down()
        gesture.up()
        does(BackState.Does.SHELL)
        gesture.invoked()
        gesture.down()
        gesture.taken()
        pass(BackGesture.HELD)
        gesture.invoked()
        assertEquals(listOf("back null", "back null"), drain())
    }

    @Test fun twoBacksShareOneAnswer() {
        swipe()
        gesture.invoked()
        drain()
        pass(3_000)
        swipe()
        gesture.invoked()
        // The second is not drawn over the first, and counts.
        assertEquals(listOf("back null"), drain())
        pass(3_000)
        assertTrue(gesture.isWaiting)
        gesture.answered(true)
        gesture.answered(true)
        assertEquals(listOf("lift"), drain())
    }

    @Test fun everyBackStartsTheTimeAgain() {
        swipe()
        gesture.invoked()
        // A layer opened over the page meanwhile, and this one is for it.
        does(BackState.Does.WEB)
        pass(3_000)
        gesture.invoked()
        drain()
        pass(3_999)
        assertEquals(emptyList<String>(), drain())
        pass(1)
        assertEquals(listOf("lift"), drain())
    }

    @Test fun thePageHearsOnceThatThePictureIsGone() {
        swipe()
        gesture.invoked()
        // A second one without a picture of its own.
        gesture.invoked()
        gesture.answered(true)
        assertEquals(listOf("begin LEFT", "move 0.5", "leave", "back 0", "back null", "lift"), drain())
        // It has faded.
        gesture.uncovered()
        gesture.uncovered()
        assertEquals(listOf("gone"), drain())
    }

    @Test fun aPictureWhoseTimeIsUpIsGoneToo() {
        swipe()
        gesture.invoked()
        pass(BackGesture.LONGEST)
        drain()
        gesture.uncovered()
        // The answer may still come.
        gesture.answered(true)
        assertEquals(listOf("gone"), drain())
    }

    @Test fun ofAPageThatWasNotLeftNothingIsSaidToBeGone() {
        swipe()
        gesture.cancelled()
        gesture.uncovered()
        swipe()
        gesture.invoked()
        gesture.answered(false)
        drain()
        gesture.uncovered()
        assertEquals(emptyList<String>(), drain())
    }

    @Test fun whatIsGoneWhileNobodySeesTheAppIsSaidWhenItComesBack() {
        swipe()
        gesture.invoked()
        drain()
        gesture.left()
        gesture.uncovered()
        assertEquals(listOf("clear"), drain())
        gesture.cameBack()
        gesture.cameBack()
        assertEquals(listOf("gone"), drain())
    }

    @Test fun aNewDocumentKnowsOfNoPicture() {
        swipe()
        gesture.invoked()
        gesture.left()
        gesture.documentStarts()
        drain()
        gesture.uncovered()
        gesture.cameBack()
        assertEquals(emptyList<String>(), drain())
    }

    @Test fun aFingerThatIsDownAsTheAnswerComesTakesThePage() {
        swipe()
        gesture.invoked()
        swipe()
        drain()
        gesture.answered(true)
        gesture.progressed(0.6f)
        assertEquals(listOf("lift", "begin LEFT", "move 0.6"), drain())
    }

    @Test fun aFingerUnderThePictureGoesByWhereThePageCameTo() {
        swipe()
        gesture.invoked()
        swipe()
        drain()
        does(BackState.Does.NONE)
        gesture.answered(true)
        gesture.progressed(0.6f)
        gesture.invoked()
        assertEquals(listOf("lift"), drain())
    }

    @Test fun aSecondBackWhileThePictureWaitsDoesNotLeaveTheApp() {
        swipe()
        gesture.invoked()
        // The page went at once, and nothing is before it.
        does(BackState.Does.NONE)
        drain()
        assertEquals(0, frees)
        swipe()
        gesture.invoked()
        assertEquals(emptyList<String>(), drain())
        gesture.answered(true)
        assertEquals(1, frees)
        drain()
        swipe()
        gesture.invoked()
        assertEquals(listOf("leave app"), drain())
    }

    @Test fun theEndOfOneGestureLeavesTheNextFingerAlone() {
        for (end in listOf<() -> Unit>(gesture::invoked, gesture::cancelled)) {
            does(BackState.Does.SHELL)
            swipe()
            pass(100)
            does(BackState.Does.WEB)
            gesture.down()
            gesture.taken()
            // The system says only now how the first one ended.
            end()
            gesture.answered(true)
            does(BackState.Does.SHELL)
            val from = time - 1_000_000
            pass(50)
            drain()
            gesture.started(Edge.LEFT)
            gesture.progressed(0.2f)
            gesture.invoked()
            assertEquals(listOf("backing begin 0.2 LEFT", "back $from"), drain())
        }
    }

    @Test fun aFingerThatWasDownBeforeTheBackWasSentGoesByWhereThePageCameTo() {
        swipe()
        gesture.down()
        gesture.taken()
        gesture.invoked()
        does(BackState.Does.NONE)
        gesture.answered(true)
        drain()
        gesture.started(Edge.LEFT)
        gesture.progressed(0.5f)
        gesture.invoked()
        // Nothing is before the page any more: nothing is drawn that no answer would take away, and the app stays.
        assertEquals(emptyList<String>(), drain())
    }

    @Test fun aGestureWithoutAnEndIsGivenUpByTheNext() {
        swipe()
        drain()
        gesture.started(Edge.LEFT)
        assertEquals(listOf("give up"), drain())
    }

    @Test fun whatDoesNotChangeIsNotRepeatedAtOnce() {
        does(BackState.Does.WEB)
        swipe(Edge.LEFT, 0.2f, 0.2f, 0.2f)
        assertEquals(listOf("backing begin 0.2 LEFT"), drain())
        pass(300)
        assertEquals(listOf("backing move 0.2 LEFT"), drain())
    }

    @Test fun withLessMotionNothingIsDrawnAndNoTimeIsSaid() {
        animates = false
        swipe(Edge.LEFT, 0.2f, 0.4f)
        gesture.invoked()
        assertEquals(listOf("back null"), drain())
        assertFalse(gesture.isWaiting)
    }

    @Test fun aPageThatAsksIsToldSoAndMayComeBack() {
        does(BackState.Does.SHELL, asks = true)
        swipe()
        gesture.invoked()
        gesture.answered(false)
        assertEquals(listOf("begin LEFT asks", "move 0.5", "leave", "back 0", "put back"), drain())
    }

    @Test fun withNothingBeforeTheAppIsLeft() {
        does(BackState.Does.NONE)
        swipe()
        gesture.invoked()
        assertEquals(listOf("leave app"), drain())
    }

    @Test fun turningTheWindowTakesThePictureAwayAndBackStillCounts() {
        swipe()
        drain()
        gesture.resized()
        gesture.progressed(0.7f)
        gesture.invoked()
        assertEquals(listOf("clear", "back null"), drain())
    }

    @Test fun turningTheWindowWhileWaitingShowsThePage() {
        swipe()
        gesture.invoked()
        drain()
        gesture.resized()
        gesture.answered(true)
        pass(10_000)
        assertEquals(listOf("clear", "gone"), drain())
    }

    @Test fun aLayerStillGoesWithTheFingerAfterTheWindowTurned() {
        does(BackState.Does.WEB)
        swipe()
        gesture.resized()
        drain()
        gesture.progressed(0.7f)
        assertEquals(listOf("backing move 0.7 LEFT"), drain())
    }

    @Test fun aDocumentThatIsGoneLeavesNothing() {
        for (end in listOf<() -> Unit>(gesture::invoked, gesture::cancelled)) for (layer in listOf(true, false)) {
            does(if (layer) BackState.Does.WEB else BackState.Does.SHELL)
            swipe()
            drain()
            gesture.documentStarts()
            assertTrue(gesture.isRunning)
            does(BackState.Does.NONE)
            gesture.progressed(0.8f)
            pass(10_000)
            end()
            assertEquals(listOf("clear"), drain())
            assertFalse(gesture.isRunning)
        }
    }

    @Test fun aDocumentThatIsGoneWhileWaitingLeavesNothing() {
        swipe()
        gesture.invoked()
        drain()
        gesture.documentStarts()
        assertFalse(gesture.isWaiting)
        gesture.answered(true)
        pass(10_000)
        assertEquals(listOf("clear"), drain())
    }

    @Test fun aGestureWhoseEndNobodyHeardOfDoesNotSwallowABack() {
        swipe()
        gesture.left()
        drain()
        gesture.cameBack()
        gesture.invoked()
        assertEquals(listOf("back null"), drain())
    }
}
