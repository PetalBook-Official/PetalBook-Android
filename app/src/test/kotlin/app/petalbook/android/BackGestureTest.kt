package app.petalbook.android

import app.petalbook.android.BackGesture.Edge
import app.petalbook.android.BackGesture.Hold
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The orders in which things can come. */
class BackGestureTest {
    private var time = 1_000_000L
    private var state = BackState(BackState.Does.SHELL, false)
    private var hold = Hold.YES
    private var frees = 0
    /** The number of the last back that was sent. */
    private var last = 0
    private val log = mutableListOf<String>()
    private val timers = mutableListOf<Pair<Long, () -> Unit>>()
    private fun drain() = log.toList().also { log.clear() }

    private val stage = object : BackGesture.Stage {
        override fun begin(edge: Edge, asks: Boolean): Hold { if (hold == Hold.YES) log += "begin $edge${if (asks) " asks" else ""}"; return hold }
        override fun move(progress: Float) { log += "move $progress" }
        override fun giveUp() { log += "give up" }
        override fun leave() { log += "leave" }
        override fun lift() { log += "lift" }
        override fun putBack() { log += "put back" }
        override fun clear() { log += "clear"; gesture.uncovered() }
    }
    private val page = object : BackGesture.Page {
        override fun backing(phase: String, progress: Float, edge: Edge) { log += "backing $phase $progress $edge" }
        override fun back(began: Long?): Int { log += "back ${began?.minus(1_000_000)}"; return ++last }
        override fun gone(number: Int) { log += "gone $number" }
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
        assertEquals(listOf("begin RIGHT", "move 0.2", "move 0.6", "back 0", "leave"), drain())
        assertTrue(gesture.isWaiting)
        gesture.answered(last, true)
        assertEquals(listOf("lift"), drain())
        pass(10_000)
        assertEquals(emptyList<String>(), drain())
    }

    @Test fun aPageThatStaysIsPutBack() {
        swipe()
        gesture.invoked()
        drain()
        gesture.answered(last, false)
        gesture.answered(last, true)
        assertEquals(listOf("put back"), drain())
    }

    @Test fun aBackThatNothingWasDrawnForSaysAtOnceThatNoPictureLiesThere() {
        // The page had come to another state than the app knew of: for it, this one is for a page.
        does(BackState.Does.WEB)
        gesture.down()
        gesture.taken()
        gesture.invoked()
        assertEquals(listOf("back 0", "gone 1"), drain())
        // A key moves nothing in the page's eyes either.
        gesture.invoked()
        assertEquals(listOf("back null"), drain())
    }

    @Test fun aPageThatNeverAnswersIsSeenAfterFourSeconds() {
        swipe()
        gesture.invoked()
        drain()
        pass(3_999)
        assertEquals(emptyList<String>(), drain())
        assertEquals(0, frees)
        pass(1)
        assertEquals(listOf("lift"), drain())
        assertEquals(1, frees)
        gesture.answered(last, true)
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
        assertEquals(listOf("backing begin 0.1 LEFT", "backing move 0.3 LEFT", "back 0", "gone 1"), drain())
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
        assertEquals(listOf("backing begin 0.2 LEFT", "back 0", "gone 1"), drain())
    }

    @Test fun withoutProgressAFingerThatClosedAMenuIsStillTold() {
        // Android 11 to 13.
        does(BackState.Does.WEB)
        gesture.down()
        gesture.taken()
        does(BackState.Does.SHELL)
        pass(400)
        gesture.invoked()
        assertEquals(listOf("back 0", "gone 1"), drain())
        // And the next one, by a key, is for the page.
        gesture.invoked()
        assertEquals(listOf("back null"), drain())
    }

    @Test fun aTouchThatIsOverHasNoPartInAKey() {
        does(BackState.Does.WEB)
        gesture.down()
        gesture.up(false)
        does(BackState.Does.SHELL)
        gesture.invoked()
        gesture.down()
        gesture.taken()
        pass(BackGesture.HELD)
        gesture.invoked()
        assertEquals(listOf("back null", "back null"), drain())
    }

    @Test fun thePictureWaitsForTheLastOfTwo() {
        swipe()
        gesture.invoked()
        drain()
        pass(1_000)
        swipe()
        gesture.invoked()
        // The second is not drawn over the first, and counts.
        assertEquals(listOf("back null"), drain())
        gesture.answered(1, true)
        assertEquals(emptyList<String>(), drain())
        assertTrue(gesture.isWaiting)
        gesture.answered(2, true)
        gesture.answered(2, true)
        assertEquals(listOf("lift"), drain())
        gesture.uncovered()
        assertEquals(listOf("gone 1"), drain())
    }

    @Test fun quickPressesInARowHaveANumberEach() {
        repeat(3) { gesture.invoked() }
        assertEquals(List(3) { "back null" }, drain())
        assertEquals(3, last)
        for (n in 1..3) gesture.answered(n, true)
        assertEquals(emptyList<String>(), drain())
    }

    @Test fun ofThreeOnlyTheLastAnswerCounts() {
        swipe()
        repeat(3) { gesture.invoked() }
        drain()
        gesture.answered(1, true)
        gesture.answered(2, true)
        assertEquals(emptyList<String>(), drain())
        gesture.answered(3, true)
        assertEquals(listOf("lift"), drain())
    }

    @Test fun anAnswerThatIsMissingIsNotWaitedForOnceALaterOneIsThere() {
        swipe()
        repeat(2) { gesture.invoked() }
        drain()
        gesture.answered(2, true)
        assertEquals(listOf("lift"), drain())
        gesture.answered(1, false)
        assertEquals(emptyList<String>(), drain())
    }

    @Test fun anAnswerToAnotherBackChangesNothing() {
        // One of the document before, one with a picture.
        gesture.invoked()
        gesture.documentStarts()
        swipe()
        gesture.invoked()
        drain()
        gesture.answered(1, false)
        gesture.answered(7, true)
        assertTrue(gesture.isWaiting)
        assertEquals(emptyList<String>(), drain())
        gesture.answered(2, true)
        assertEquals(listOf("lift"), drain())
    }

    @Test fun aLateAnswerDoesNotTouchTheNextPicture() {
        swipe()
        gesture.invoked()
        pass(BackGesture.LONGEST)
        gesture.uncovered()
        swipe()
        gesture.invoked()
        drain()
        gesture.answered(1, false)
        assertEquals(emptyList<String>(), drain())
        gesture.answered(2, false)
        assertEquals(listOf("put back"), drain())
    }

    @Test fun thePageThatWasLeftDoesNotComeInAgainForALaterBackThatLedNowhere() {
        // The first led to the app's first page, and there was nothing before that; or a question came there.
        swipe()
        repeat(2) { gesture.invoked() }
        drain()
        gesture.answered(1, true)
        gesture.answered(2, false)
        gesture.uncovered()
        assertEquals(listOf("lift", "gone 1"), drain())
    }

    @Test fun ofTwoThatLedNowhereThePageComesInAgain() {
        swipe()
        repeat(2) { gesture.invoked() }
        drain()
        gesture.answered(1, false)
        gesture.answered(2, false)
        gesture.uncovered()
        assertEquals(listOf("put back"), drain())
    }

    @Test fun aBackThatThePageDidNotGetIsNotWaitedFor() {
        swipe()
        repeat(2) { gesture.invoked() }
        drain()
        gesture.answered(1, true)
        gesture.lost(2)
        assertEquals(listOf("lift"), drain())
        // Or the other way round.
        gesture.uncovered()
        swipe()
        repeat(2) { gesture.invoked() }
        drain()
        gesture.lost(4)
        assertEquals(emptyList<String>(), drain())
        gesture.answered(3, false)
        assertEquals(listOf("put back"), drain())
    }

    @Test fun aPageThatGotNoneIsThereAgain() {
        swipe()
        gesture.invoked()
        drain()
        gesture.lost(1)
        gesture.lost(1)
        gesture.uncovered()
        assertEquals(listOf("put back"), drain())
        assertFalse(gesture.isWaiting)
    }

    @Test fun aWebThatKnowsNoNumbersHasOneAnswerForAll() {
        swipe()
        repeat(2) { gesture.invoked() }
        drain()
        gesture.answered(null, true)
        gesture.answered(null, false)
        assertEquals(listOf("lift"), drain())
    }

    @Test fun aLaterBackGivesThePictureNoMoreTime() {
        swipe()
        gesture.invoked()
        // A layer opened over the page meanwhile, and this one is for it.
        does(BackState.Does.WEB)
        pass(3_000)
        gesture.invoked()
        drain()
        pass(999)
        assertEquals(emptyList<String>(), drain())
        pass(1)
        assertEquals(listOf("lift"), drain())
        pass(10_000)
        assertEquals(emptyList<String>(), drain())
    }

    @Test fun anAnswerToTheDocumentBeforeIsNotOneToThePictureOfTheNext() {
        for (end in listOf<() -> Unit>(gesture::documentStarts, gesture::left)) {
            swipe()
            gesture.invoked()
            val before = last
            end()
            gesture.cameBack()
            swipe()
            gesture.invoked()
            drain()
            assertEquals(before + 1, last)
            gesture.answered(before, true)
            assertEquals(emptyList<String>(), drain())
            gesture.answered(last, true)
            gesture.uncovered()
            assertEquals(listOf("lift", "gone $last"), drain())
        }
    }

    @Test fun thePageHearsOnceThatThePictureIsGone() {
        swipe()
        gesture.invoked()
        // A second one without a picture of its own.
        gesture.invoked()
        gesture.answered(last, true)
        assertEquals(listOf("begin LEFT", "move 0.5", "back 0", "leave", "back null", "lift"), drain())
        // It has faded.
        gesture.uncovered()
        gesture.uncovered()
        assertEquals(listOf("gone 1"), drain())
    }

    @Test fun aPictureWhoseTimeIsUpIsGoneToo() {
        swipe()
        gesture.invoked()
        pass(BackGesture.LONGEST)
        drain()
        gesture.uncovered()
        // The answer may still come.
        gesture.answered(last, true)
        assertEquals(listOf("gone 1"), drain())
    }

    @Test fun ofAPageThatWasNotLeftNothingIsSaidToBeGone() {
        swipe()
        gesture.cancelled()
        gesture.uncovered()
        swipe()
        gesture.invoked()
        gesture.answered(last, false)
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
        assertEquals(listOf("gone 1"), drain())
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
        gesture.answered(last, true)
        gesture.progressed(0.6f)
        assertEquals(listOf("lift", "begin LEFT", "move 0.6"), drain())
    }

    @Test fun aFingerUnderThePictureGoesByWhereThePageCameTo() {
        swipe()
        gesture.invoked()
        swipe()
        drain()
        does(BackState.Does.NONE)
        gesture.answered(last, true)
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
        gesture.answered(last, true)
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
            gesture.answered(last, true)
            does(BackState.Does.SHELL)
            val from = time - 1_000_000
            pass(50)
            drain()
            gesture.started(Edge.LEFT)
            gesture.progressed(0.2f)
            gesture.invoked()
            assertEquals(listOf("backing begin 0.2 LEFT", "back $from", "gone $last"), drain())
        }
    }

    @Test fun aFingerThatWasDownBeforeTheBackWasSentGoesByWhereThePageCameTo() {
        swipe()
        gesture.down()
        gesture.taken()
        gesture.invoked()
        does(BackState.Does.NONE)
        gesture.answered(last, true)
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
        hold = Hold.NO
        swipe(Edge.LEFT, 0.2f, 0.4f)
        gesture.invoked()
        assertEquals(listOf("back null"), drain())
        assertFalse(gesture.isWaiting)
    }

    @Test fun aPageThatHasNoPictureYetIsTakenHoldOfOnceItIsThere() {
        hold = Hold.SOON
        swipe(Edge.LEFT, 0.1f, 0.2f)
        assertEquals(emptyList<String>(), drain())
        hold = Hold.YES
        gesture.progressed(0.3f)
        gesture.invoked()
        assertEquals(listOf("begin LEFT", "move 0.3", "back 0", "leave"), drain())
    }

    @Test fun aPageWhosePictureNeverCameGoesBackByItself() {
        hold = Hold.SOON
        swipe(Edge.LEFT, 0.1f, 0.2f)
        gesture.invoked()
        assertEquals(listOf("back null"), drain())
        assertFalse(gesture.isWaiting)
    }

    @Test fun aPageThatWasNotTakenHoldOfIsNotTakenInTheMiddle() {
        hold = Hold.NO
        swipe(Edge.LEFT, 0.1f)
        // Its picture is there by now: it would jump to the finger.
        hold = Hold.YES
        gesture.progressed(0.6f)
        gesture.cancelled()
        assertEquals(emptyList<String>(), drain())
        swipe()
        assertEquals(listOf("begin LEFT", "move 0.5"), drain())
    }

    @Test fun nothingIsTakenHoldOfRightAfterATap() {
        // It may have opened a page: what the finger would take hold of is still the one before it.
        fun taps(isTap: Boolean) { gesture.down(); gesture.up(isTap) }
        taps(true)
        pass(BackGesture.TAP - 1)
        swipe(Edge.LEFT, 0.2f)
        pass(500)
        gesture.progressed(0.4f)
        gesture.invoked()
        assertEquals(listOf("back null"), drain())
        gesture.answered(last, true)
        pass(BackGesture.SLIDES)
        // A page that was scrolled is the same page.
        taps(false)
        swipe()
        gesture.cancelled()
        assertEquals(listOf("begin LEFT", "move 0.5", "give up"), drain())
        taps(true)
        pass(BackGesture.TAP)
        swipe()
        gesture.cancelled()
        assertEquals(listOf("begin LEFT", "move 0.5", "give up"), drain())
    }

    @Test fun aLaterBackDoesNotEndTheWayOfTheOneBefore() {
        fun leaves() { hold = Hold.NO; swipe(); gesture.invoked(); hold = Hold.YES }
        fun holds(): Boolean { drain(); swipe(); gesture.cancelled(); return drain().isNotEmpty() }
        for (later in listOf({ gesture.lost(last) }, { gesture.answered(last, false) })) {
            leaves()
            leaves()
            gesture.answered(last - 1, true)
            later()
            assertFalse(holds())
            pass(BackGesture.SLIDES)
            assertTrue(holds())
        }
        // Missed before the one ahead of it has its answer.
        leaves()
        leaves()
        gesture.lost(last)
        assertFalse(holds())
        gesture.answered(last - 1, true)
        assertFalse(holds())
        pass(BackGesture.SLIDES)
        assertTrue(holds())
    }

    @Test fun aPageThatTakesLongerIsWaitedForLonger() {
        fun leaves() { hold = Hold.NO; swipe(); gesture.invoked(); hold = Hold.YES }
        fun holds(): Boolean { drain(); swipe(); gesture.cancelled(); return drain().isNotEmpty() }
        // The page is named before the answer to the back, or after it.
        for (before in listOf(true, false)) {
            leaves()
            if (before) gesture.slides(800)
            gesture.answered(last, true)
            if (!before) gesture.slides(800)
            pass(805)
            assertFalse(holds())
            pass(5)
            assertTrue(holds())
            gesture.documentStarts()
        }
    }

    @Test fun aBackSentUnderAPictureIsStillOnItsWayOnceThatIsGone() {
        swipe()
        gesture.invoked()
        pass(BackGesture.LONGEST - 500)
        swipe()
        gesture.invoked()
        pass(500)
        assertFalse(gesture.isWaiting)
        drain()
        swipe()
        gesture.cancelled()
        assertEquals(emptyList<String>(), drain())
        // Answered under a picture there is no way of the page's own.
        gesture.answered(last, false)
        swipe()
        gesture.invoked()
        gesture.invoked()
        gesture.answered(last, true)
        drain()
        swipe()
        gesture.cancelled()
        assertEquals(listOf("begin LEFT", "move 0.5", "give up"), drain())
    }

    @Test fun nothingIsTakenHoldOfWhileThePageDrawsItsOwnWay() {
        fun leaves() { hold = Hold.NO; swipe(); gesture.invoked(); hold = Hold.YES; assertEquals(listOf("back null"), drain()) }
        // A finger while the page before is not there yet, and while that slides in. It counts all the same.
        leaves()
        pass(400)
        swipe()
        gesture.invoked()
        assertEquals(listOf("back null"), drain())
        gesture.answered(last - 1, true)
        pass(BackGesture.SLIDES)
        swipe()
        gesture.cancelled()
        assertEquals(emptyList<String>(), drain())
        gesture.answered(last, true)
        pass(BackGesture.SLIDES - 1)
        swipe(Edge.LEFT, 0.2f)
        pass(500)
        gesture.progressed(0.4f)
        gesture.cancelled()
        assertEquals(emptyList<String>(), drain())
        swipe()
        gesture.cancelled()
        assertEquals(listOf("begin LEFT", "move 0.5", "give up"), drain())
        // Not left after all, missed, another document, or no answer at all.
        for (end in listOf({ gesture.answered(last, false) }, { gesture.lost(last) }, { gesture.documentStarts() }, { pass(BackGesture.LONGEST) }, { gesture.answered(null, false) })) {
            leaves()
            end()
            drain()
            swipe()
            gesture.cancelled()
            assertEquals(listOf("begin LEFT", "move 0.5", "give up"), drain())
        }
    }

    @Test fun aPageThatAsksIsToldSoAndMayComeBack() {
        does(BackState.Does.SHELL, asks = true)
        swipe()
        gesture.invoked()
        gesture.answered(last, false)
        assertEquals(listOf("begin LEFT asks", "move 0.5", "back 0", "leave", "put back"), drain())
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
        gesture.answered(last, true)
        pass(10_000)
        assertEquals(listOf("clear", "gone 1"), drain())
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
        gesture.answered(last, true)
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
