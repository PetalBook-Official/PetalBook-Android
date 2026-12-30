package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Test

class PageEndTest {
    private var now = 0L
    private val due = mutableListOf<Pair<Long, () -> Unit>>()
    private var isCovered = false
    private val did = mutableListOf<String>()
    private val end = PageEnd({ time, act -> due += now + time to act }, { isCovered }) { did += "closed" }

    private fun passes(time: Long) {
        val until = now + time
        while (true) {
            val next = due.filter { it.first <= until }.minByOrNull { it.first } ?: break
            due -= next
            now = next.first
            next.second()
        }
        now = until
    }
    private fun asks() = end.asks(true) { did += "goes on" }
    private fun back() {
        isCovered = false
        end.cancel()
    }

    @Test fun thePageGoesOnceItIsCovered() {
        asks()
        isCovered = true
        passes(700)
        assertEquals(emptyList<String>(), did)
        end.covered()
        passes(PageEnd.HEARD)
        assertEquals(listOf("closed"), did)
        passes(10_000)
        assertEquals("each once", listOf("closed", "goes on"), did)
    }

    @Test fun alsoWhereAndroidNeverSaysIt() {
        asks()
        isCovered = true
        passes(10_000)
        assertEquals(listOf("closed", "goes on"), did)
    }

    @Test fun whoIsBackKeepsThePage() {
        // Before it was covered, right after, and once it had closed.
        asks()
        isCovered = true
        passes(1_000)
        back()
        passes(10_000)
        asks()
        isCovered = true
        end.covered()
        passes(100)
        back()
        passes(10_000)
        assertEquals(emptyList<String>(), did)
        asks()
        isCovered = true
        end.covered()
        passes(500)
        back()
        passes(10_000)
        assertEquals("and the app is not ended", listOf("closed"), did)
    }

    @Test fun aPageThatIsSeenIsNeverClosed() {
        asks()
        passes(10_000)
        assertEquals(emptyList<String>(), did)
    }

    @Test fun theNextTimeIsNotHurriedByTheOneBefore() {
        asks()
        passes(4_000)
        back()
        asks()
        isCovered = true
        passes(2_000)
        assertEquals(emptyList<String>(), did)
        passes(4_300)
        assertEquals(listOf("closed", "goes on"), did)
    }
}
