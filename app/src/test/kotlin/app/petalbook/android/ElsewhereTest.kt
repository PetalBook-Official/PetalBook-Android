package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ElsewhereTest {
    private val elsewhere = Elsewhere()

    @Test fun waysOverAnotherSiteAreKnown() {
        for (path in listOf("/api/auth/oidc/company/start", "/api/auth/github/x/start", "/api/auth/oidc/start", "/api/account/links/github/start", "/api/session/handoff")) assertTrue(path, Elsewhere.isWay(path))
        for (path in listOf("/api/auth/email/begin", "/api/auth/providers", "/api/spaces/start", "/api/spaces/a/pages/start", "/auth/oidc/x/start", "/s/a/start", "/api/start")) assertFalse(path, Elsewhere.isWay(path))
    }

    @Test fun aStepToOneIsStopped() {
        assertTrue(elsewhere.isNext("/api/auth/oidc/company/start", 0))
        assertFalse(elsewhere.isNext("/me", 0))
        assertFalse(elsewhere.isNext(null, 0))
    }

    @Test fun theAddressThatTheServerAnsweredIsStoppedOnce() {
        elsewhere.sends("POST", "/api/account/links/github/start", 100)
        assertTrue(elsewhere.isNext(null, 900))
        assertFalse(elsewhere.isNext(null, 1000))
    }

    @Test fun linksToOtherSitesStayWhatTheyAre() {
        elsewhere.sends("GET", "/api/account/links/github/start", 0)
        elsewhere.sends("POST", "/api/login", 0)
        assertFalse(elsewhere.isNext(null, 1))
        elsewhere.sends("POST", "/api/session/handoff", 0)
        assertFalse("long after", elsewhere.isNext(null, Elsewhere.LONGEST + 1))
        elsewhere.sends("POST", "/api/session/handoff", 0)
        elsewhere.visited()
        assertEquals(false, elsewhere.isNext(null, 1))
    }
}
