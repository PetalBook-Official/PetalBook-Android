package app.petalbook.android

import app.petalbook.android.Download.State.DONE
import app.petalbook.android.Download.State.FAILED
import app.petalbook.android.Download.State.RUNNING
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DownloadTest {
    private fun one(state: Download.State, size: Long = 100, got: Long = 0, seen: Boolean = false) = Download(1, "a.pdf", state = state, size = size, got = got, isSeen = seen)
    private fun state(vararg all: Download) = DownloadsState.of(all.toList()).run { state to progress }

    @Test fun oneStateForTheWholeList() {
        assertEquals("none" to null, state())
        assertEquals("active" to 0.25, state(one(RUNNING, got = 50), one(RUNNING), one(FAILED), one(DONE)))
        assertEquals("attention" to null, state(one(FAILED), one(DONE)))
        assertEquals("done" to 1.0, state(one(DONE), one(FAILED, seen = true)))
        assertEquals("idle" to null, state(one(DONE, seen = true), one(FAILED, seen = true)))
    }

    @Test fun aSizeThatIsNotKnownHasNoProgress() {
        assertEquals("active" to null, state(one(RUNNING, size = -1, got = 50), one(RUNNING)))
        assertEquals("active" to null, state(one(RUNNING, size = 0)))
        assertEquals("active" to 1.0, state(one(RUNNING, size = 10, got = 50)))
    }

    @Test fun itIsReadAsItWasWritten() {
        val all = one(FAILED, seen = true).copy(url = "https://a.test/api/x", why = Download.Why.SPACE, file = "content://x/1", size = 5_000_000_000)
        assertEquals(all, Download.of(all.toMap()))
        assertNull(Download.of(all.toMap() + ("state" to "LOST")))
        assertNull(Download.of(all.toMap() - "name"))
    }

    @Test fun onlyAFileIsSaved() {
        assertNull(Answer.why(200, "application/pdf", null))
        assertNull(Answer.why(200, "application/json", "attachment; filename=\"a.json\""))
        assertEquals(Download.Why.REFUSED, Answer.why(200, "application/json; charset=utf-8", null))
        assertEquals(Download.Why.REFUSED, Answer.why(200, "Text/HTML", null))
        // Also a part of one, and above all what leads elsewhere.
        for (status in listOf(204, 206, 301, 302, 303, 307, 308, 403, 429, 500)) assertEquals(Download.Why.REFUSED, Answer.why(status, "application/zip", "attachment"))
        assertEquals(Download.Why.SIGNED_OUT, Answer.why(401, "application/json", null))
        assertEquals(Download.Why.GONE, Answer.why(404, "application/json", null))
    }

    @Test fun theTypeFitsTheEnding() {
        val known = mapOf("pdf" to "application/pdf")::get
        assertEquals("application/pdf", Answer.type("a.PDF", "application/octet-stream", known))
        assertEquals(Answer.UNKNOWN, Answer.type("a.md2", "text/plain", known))
        assertEquals("text/csv", Answer.type("list", "text/csv; charset=utf-8", known))
        assertEquals(Answer.UNKNOWN, Answer.type("list", "nonsense", known))
    }
}
