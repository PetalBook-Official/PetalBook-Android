package app.petalbook.android

import app.petalbook.android.SigningOut.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SigningOutTest {
    private class Disk(override var step: Step = Step.NONE) : SigningOut.Kept
    private val disk = Disk()
    private val out = SigningOut(disk)

    @Test fun clearsOnceTheSessionIsGone() {
        out.asked("a", 0)
        assertEquals(Step.ASKED, disk.step)
        assertFalse(out.sees("a", 100))
        assertTrue(out.sees(null, 200))
        assertEquals(Step.CLEARING, disk.step)
        assertFalse("once only", out.sees(null, 300))
        out.cleared()
        assertEquals(Step.WRITING, disk.step)
        out.written()
        assertEquals(Step.NONE, disk.step)
    }

    @Test fun anotherSessionMeansThatTheFirstHasEnded() {
        out.asked("a", 0)
        assertTrue(out.sees("b", 100))
    }

    @Test fun nothingIsClearedWhereThePageHasNotAskedTheServer() {
        // The person has cancelled, or the session ended on the server.
        assertFalse(out.sees("a", 0))
        assertFalse(out.sees(null, 100_000))
        assertEquals(Step.NONE, disk.step)
        assertNull(out.script)
    }

    @Test fun aSignOutThatFailedIsForgotten() {
        out.asked("a", 0)
        assertFalse(out.sees("a", SigningOut.LONGEST))
        assertFalse(out.sees("a", SigningOut.LONGEST + 1))
        assertEquals(Step.NONE, disk.step)
        assertFalse("ended by the server later on", out.sees(null, 60_000))
    }

    @Test fun anAppEndedMeanwhileAsksTheServer() {
        val again = SigningOut(Disk(Step.ASKED))
        assertTrue(again.isInDoubt)
        assertEquals("ask", again.script)
        assertFalse("however long ago", again.sees("a", 1_000_000))
        assertTrue(again.heard(out = true))
        assertEquals("clear", again.script)
        val signedIn = SigningOut(Disk(Step.ASKED))
        assertFalse(signedIn.heard(out = false))
        assertEquals(Step.NONE, signedIn.step)
        assertTrue("the session is not on the disk any more", SigningOut(Disk(Step.ASKED)).sees(null, 0))
    }

    @Test fun theServersWordCountsOnlyWhereItWasAskedFor() {
        assertFalse(out.heard(out = true))
        out.asked("a", 0)
        assertFalse(out.heard(out = true))
        assertEquals(Step.ASKED, disk.step)
    }

    @Test fun clearingGoesOnAfterAStart() {
        for (step in listOf(Step.CLEARING, Step.WRITING)) assertEquals("clear", SigningOut(Disk(step)).script)
        val cut = Disk(Step.CLEARING)
        SigningOut(cut).asked("b", 0)
        assertEquals("is not begun anew", Step.CLEARING, cut.step)
    }
}
