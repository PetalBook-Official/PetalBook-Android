package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReopeningTest {
    private val origin = "https://app.example"
    private fun at(path: String) = Reopening(origin).apply { visited(origin + path, path) }

    @Test fun onlyAPageOfTheInterfaceIsKept() {
        assertEquals("$origin/s/default/p/a.b", at("/s/default/p/a.b").address)
        for (path in listOf("/x.txt", "/device/x", "/api/meta", "/third-party-licenses.json")) assertEquals("$origin/", at(path).address)
    }

    @Test fun aPageLostOnceIsOpenedAgainWhereItWas() {
        val page = at("/me")
        assertTrue(page.lost(1_000))
        assertEquals("$origin/me", page.address)
    }

    @Test fun twiceInTenSecondsIsTheEndOfIt() {
        val page = at("/me")
        assertTrue(page.lost(1_000))
        assertFalse(page.lost(10_999))
        assertEquals("$origin/", page.address)
    }

    @Test fun slowlyAgainAndAgainIsTheEndOfItToo() {
        val page = at("/me")
        assertTrue(page.lost(0))
        assertTrue(page.lost(60_000))
        assertFalse(page.lost(120_000))
        assertEquals("$origin/", page.address)
    }

    @Test fun nowAndThenIsNot() {
        val page = at("/me")
        for (time in 0L..10L) assertTrue(page.lost(time * 400_000))
        assertEquals("$origin/me", page.address)
    }

    @Test fun whatIsRefusedIsNoLossOfThePage() {
        val page = at("/me")
        for (time in 0L..2L) assertTrue(page.refused(time))
        assertTrue(page.lost(3))
        assertEquals("$origin/me", page.address)
    }

    @Test fun aPageThatIsRefusedEachTimeItOpensEnds() {
        val page = at("/me")
        for (time in 0L..2L) assertTrue(page.refused(time * 1_000))
        assertFalse(page.refused(3_000))
        for (time in 1L..9L) assertTrue(page.refused(time * 100_000))
    }

    @Test fun retryOpensTheStartPageAndCountsAnew() {
        val page = at("/me")
        page.lost(0)
        page.lost(1_000)
        assertEquals("$origin/", page.retry())
        assertTrue(page.lost(2_000))
    }
}
