package app.petalbook.android

import app.petalbook.android.SigningOut.State
import app.petalbook.android.SigningOut.Step
import app.petalbook.android.SigningOut.Todo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SigningOutTest {
    private class Disk(override var state: State = State()) : SigningOut.Kept
    private val disk = Disk()
    private val out = SigningOut(disk)
    private val late = SigningOut.LONGEST

    @Test fun clearsOnceTheSessionIsGone() {
        out.asked("a", 0)
        assertEquals(Step.ASKED, disk.state.step)
        assertEquals(Todo.NOTHING, out.sees("a", 100))
        assertEquals(Todo.CLEAR, out.sees(null, 200))
        assertEquals(Step.CLEARING, disk.state.step)
        assertEquals("once only", Todo.NOTHING, out.sees(null, 300))
        out.cleared()
        assertEquals(Step.WRITING, disk.state.step)
        out.written()
        assertEquals(Step.NONE, disk.state.step)
    }

    @Test fun theAppItselfSignsOut() {
        out.begins("a", SigningOut.Takes.ALL)
        assertEquals(Step.CLEARING, disk.state.step)
        assertEquals(1, out.count)
        assertTrue(SigningOut(disk).clearsPage)
        out.givesUp()
        assertEquals(State(count = 2 - 1), disk.state)
        // Texts that stay: the page still loses the word of who was signed in, until that is on the disk.
        out.begins("a", SigningOut.Takes.NOTHING)
        SigningOut(disk).run {
            assertTrue(clearsPage)
            cleared()
            assertTrue(clearsPage)
            assertEquals(Step.WRITING, step)
        }
        out.written()
        // The next one has a word of its own.
        out.asked("b", 0)
        assertEquals(SigningOut.Takes.ALL_BUT_TEXTS, out.takes)
    }

    /** Before the spaces on the device are gone, which may take seconds, and may be refused. */
    @Test fun aSignOutThatWasOnlyAskedForIsAskedForAnewAtTheNextStart() {
        out.wants(SigningOut.Takes.ALL, discards = true)
        // Nothing of it yet for the page that is open.
        assertEquals(listOf(Step.NONE, 0, false), listOf(out.step, out.count, out.clearsPage))
        assertEquals(Todo.NOTHING, out.sees(null, 100_000))
        SigningOut(Disk(disk.state)).run {
            // What they gave up is what they were shown: whether that is all there is the engine says, and until then nothing goes.
            assertEquals(listOf(Step.NONE, 0, false), listOf(step, count, clearsPage))
            assertEquals(listOf(SigningOut.Takes.ALL, true), listOf(unanswered, discards))
            isRefused()
            assertEquals(listOf(null, false), listOf(unanswered, discards))
        }
        // It went on, and there is nothing more to do for the engine.
        out.begins("a", SigningOut.Takes.ALL)
        assertFalse(out.discards)
        out.givesUp()
        assertEquals(listOf(Step.NONE, null), listOf(out.step, out.unanswered))
    }

    /** Something may be on this device alone, and the engine had not said so yet. */
    @Test fun oneThatGaveNothingUpIsAskedForAnewAndNotFinished() {
        out.wants(SigningOut.Takes.NOTHING, discards = false)
        SigningOut(Disk(disk.state)).run {
            assertEquals(listOf(Step.NONE, 0, false, SigningOut.Takes.NOTHING, false), listOf(step, count, clearsPage, unanswered, discards))
            isRefused()
            assertEquals(null, unanswered)
        }
    }

    /** What another app shares after the person said "delete" was not among what they gave up. */
    @Test fun whatIsSharedLaterIsNotForgotten() {
        val ann = Who("ann")
        out.wants(SigningOut.Takes.ALL, discards = true, ann, at = 5)
        SigningOut(Disk(disk.state)).run {
            wants(SigningOut.Takes.ALL, discards = true, ann, at = 9)
            begins("a", SigningOut.Takes.ALL, ann, at = 10)
            assertEquals("as they asked first", listOf(ann, 5L), listOf(forgets, forgetsUntil))
        }
        out.isRefused()
        assertNull(out.forgetsUntil)
        out.begins("a", SigningOut.Takes.ALL, ann, at = 20)
        assertEquals(20L, out.forgetsUntil)
        // With the account all of it goes.
        out.givesUp()
        out.asked("a", 0, deletes = true, who = ann)
        out.sees(null, 1)
        assertEquals(listOf(ann, null), listOf(out.forgets, out.forgetsUntil))
    }

    /** The page's own sign-out came first: the one that was asked for is not for whoever signs in next. */
    @Test fun oneThatWasOnlyAskedForEndsWithTheSession() {
        out.asked("a", 0)
        out.wants(SigningOut.Takes.ALL, discards = true, Who("ann"), at = 5)
        assertEquals(Todo.CLEAR, out.sees(null, 1))
        SigningOut(Disk(disk.state)).run { assertEquals(listOf(null, false, null, SigningOut.Takes.ALL_BUT_TEXTS), listOf(unanswered, discards, forgets, takes)) }
    }

    @Test fun aSignOutThatWasRefusedLeavesAllAsItWas() {
        out.begins("a", SigningOut.Takes.ALL)
        out.cleared()
        val before = disk.state
        out.wants(SigningOut.Takes.NOTHING, discards = false)
        assertTrue("the one before is not written yet", out.clearsPage)
        out.isRefused()
        assertEquals(before, disk.state)
    }

    @Test fun whatIsTypedAfterwardsWasNotGivenUp() {
        out.begins("a", SigningOut.Takes.ALL)
        out.isFollowed()
        assertEquals(SigningOut.Takes.ALL, out.takes)
        out.cleared()
        out.isFollowed()
        // The app is ended before the web view has written it all: the next start clears once more, but no text.
        SigningOut(disk).run {
            assertTrue(clearsPage)
            assertEquals(SigningOut.Takes.ALL_BUT_TEXTS, takes)
        }
    }

    @Test fun whatThePageKeepsIsSweptUntilItIsGone() {
        for (takes in SigningOut.Takes.entries) {
            out.begins("a", takes)
            assertTrue(out.sweeps)
            out.cleared()
            out.written()
            // It could not be done, and the app is started anew, however late.
            SigningOut(Disk(disk.state)).run {
                assertTrue(sweeps)
                assertTrue(isOpen)
                swept()
                assertFalse(sweeps)
                assertFalse(isOpen)
            }
        }
        // Also in a sign-out of the page's own.
        out.swept()
        out.asked("a", 0)
        assertFalse(out.sweeps)
        out.sees(null, 1)
        assertTrue(out.sweeps)
    }

    @Test fun nothingIsSweptOnceSomebodyHasSignedInSince() {
        out.begins("a", SigningOut.Takes.NOTHING)
        out.cleared()
        out.isFollowed()
        assertFalse(out.sweeps)
        assertFalse("what says who is signed in is theirs", out.clearsPage)
        // They were there before anything was cleared.
        out.begins("a", SigningOut.Takes.NOTHING)
        out.isAnothers()
        assertEquals(listOf(Step.NONE, false, false), listOf(out.step, out.sweeps, out.clearsPage))
        out.begins("a", SigningOut.Takes.ALL_BUT_TEXTS)
        out.isAnothers()
        assertEquals("the page still takes away what the one before has stored", listOf(Step.CLEARING, false, true), listOf(out.step, out.sweeps, out.clearsPage))
        // After the word was on the disk, too.
        out.begins("a", SigningOut.Takes.ALL)
        out.cleared()
        out.written()
        out.isFollowed()
        assertFalse(out.isOpen)
    }

    /** Each start in `WRITING` clears once more, and may be one without a network, which knows by this word alone whose pages to open. */
    @Test fun theWordOfWhoeverIsThereStaysOnceItIsCleared() {
        out.begins("a", SigningOut.Takes.ALL)
        assertNull("it may still be the one who has signed out", out.stays("u1"))
        out.cleared()
        assertNull(out.stays(null))
        out.isFollowed()
        assertEquals("u2", SigningOut(disk).stays("u2"))
        out.asked("b", 0)
        assertNull(out.stays("u2"))
    }

    @Test fun aSessionTheAppRenewedIsNobodyElses() {
        out.asked("a", 0, deletes = true)
        out.renewed("x", "y")
        assertEquals(Todo.CLEAR, SigningOut(Disk(disk.state)).sees("y", 1))
        out.renewed("a", "b")
        assertEquals(Todo.NOTHING, out.sees("b", 1))
        assertEquals(Todo.CLEAR, out.sees("c", 1))
    }

    @Test fun nothingIsClearedWhereThePageHasNotAskedTheServer() {
        // The person has cancelled, or the session ended on the server.
        assertEquals(Todo.NOTHING, out.sees("a", 0))
        assertEquals(Todo.NOTHING, out.sees(null, 100_000))
        assertFalse(out.heard(isOver = true, why = false))
        assertEquals(State(), disk.state)
        assertFalse(out.clearsPage)
    }

    @Test fun somebodyWhoSignsInMeanwhileIsNotSignedOut() {
        out.asked("a", 0)
        assertEquals("what the first left is cleared", Todo.CLEAR, out.sees("b", 100))
        assertTrue(out.isAnother("b"))
        assertFalse(out.isAnother("a"))
    }

    @Test fun withoutAnAnswerTheServerIsAskedUntilItSaysSomething() {
        out.asked("a", 0)
        assertEquals(Todo.NOTHING, out.sees("a", late - 1))
        assertFalse("not asked for", out.heard(isOver = true, why = false))
        assertEquals(Todo.ASK_SERVER, out.sees("a", late))
        assertEquals("not all the time", Todo.NOTHING, out.sees("a", late + 200))
        assertEquals(Todo.ASK_SERVER, out.sees("a", late + SigningOut.AGAIN))
        assertEquals("however long it takes", Todo.ASK_SERVER, out.sees("a", 10_000_000))
        assertTrue(out.heard(isOver = true, why = false))
        assertEquals(Step.CLEARING, disk.state.step)
    }

    @Test fun aSignOutThatTheServerDidNotDoIsForgotten() {
        out.asked("a", 0)
        out.sees("a", late)
        assertFalse(out.heard(isOver = false, why = false))
        assertEquals(State(), disk.state)
        assertEquals("ended by the server later on", Todo.NOTHING, out.sees(null, 60_000))
    }

    @Test fun anAppStartedAnewGoesOn() {
        out.asked("a", 0)
        fun again() = SigningOut(Disk(disk.state))
        assertEquals(Todo.CLEAR, again().sees(null, 5))
        assertEquals("somebody else, while nobody could ask", Todo.CLEAR, again().sees("b", 5))
        val same = again()
        assertEquals(Todo.NOTHING, same.sees("a", 5))
        assertEquals(Todo.ASK_SERVER, same.sees("a", 5 + SigningOut.SOON))
        for (step in listOf(Step.CLEARING, Step.WRITING)) assertTrue(SigningOut(Disk(State(step))).clearsPage)
    }

    @Test fun clearingIsNotBegunAnew() {
        out.asked("a", 0)
        out.sees(null, 1)
        val before = disk.state
        out.asked("b", 2)
        assertEquals(before, disk.state)
    }

    @Test fun whatWasSavedBeforeIsKnownByItsNumber() {
        val before = out.count
        out.asked("a", 0)
        assertEquals("may still fail", before, out.count)
        out.sees(null, 1)
        assertNotEquals(before, out.count)
        val after = out.count
        out.cleared()
        out.written()
        assertEquals(after, SigningOut(Disk(disk.state)).count)
    }

    @Test fun theSessionItselfIsNotWrittenDown() {
        out.asked("secret", 0)
        assertFalse(disk.state.toString().contains("secret"))
    }

    @Test fun aSessionThatEndedForAnotherReasonClearsNothing() {
        out.asked("a", 0)
        out.sees("a", late)
        assertFalse(out.heard(isOver = true, why = true))
        assertEquals(Step.NONE, disk.state.step)
    }

    @Test fun deletingTheAccountMayTakeLongerAndEndsTheSessionWithAReason() {
        out.asked("a", 0, deletes = true)
        assertEquals("not done yet", Todo.NOTHING, out.sees("a", 60_000))
        assertEquals(Todo.ASK_SERVER, out.sees("a", SigningOut.LONGEST_DELETION))
        assertTrue(out.heard(isOver = true, why = true))
        out.cleared()
        out.asked("b", 100_000)
        assertFalse("is not carried over", disk.state.deletes)
    }

    private val ann = Who("d1", "u1")

    @Test fun whoseItemsGoIsKnownUntilTheyAreGone() {
        out.begins("a", SigningOut.Takes.ALL, ann)
        // The app is ended here.
        SigningOut(disk).run {
            assertEquals(ann, forgets)
            cleared()
            assertEquals(ann, forgets)
            forgotten()
            assertNull(forgets)
        }
        out.begins("a", SigningOut.Takes.ALL, ann)
        out.givesUp()
        assertNull("they are still signed in", out.forgets)
    }

    @Test fun aSignOutThatKeepsNamesNobody() {
        for (takes in listOf(SigningOut.Takes.NOTHING, SigningOut.Takes.ALL_BUT_TEXTS)) {
            out.wants(takes, discards = true, who = ann)
            assertNull(out.forgets)
            out.begins("a", takes, ann)
            assertNull(out.forgets)
        }
        out.asked("a", 0, deletes = false, who = ann)
        out.sees(null, 1)
        assertNull(out.forgets)
    }

    @Test fun oneThatWasOnlyAskedForNamesThemOnceItGoesOn() {
        out.wants(SigningOut.Takes.ALL, discards = true, who = ann)
        assertNull("it may be refused", out.forgets)
        SigningOut(Disk(disk.state)).run {
            assertNull("nor is it known at the next start", forgets)
            begins("a", unanswered!!, ann)
            assertEquals(ann, forgets)
        }
        out.isRefused()
        assertNull(out.forgets)
    }

    @Test fun theItemsOfADeletedAccountGo() {
        out.asked("a", 0, deletes = true, who = ann)
        assertNull("the server has not said so yet", out.forgets)
        out.sees(null, 1)
        assertEquals(ann, out.forgets)
        out.forgotten()
        out.asked("a", 0, deletes = true, who = ann)
        out.sees("a", SigningOut.LONGEST_DELETION)
        assertFalse(out.heard(isOver = false, why = false))
        assertNull("it was refused", out.forgets)
    }
}
