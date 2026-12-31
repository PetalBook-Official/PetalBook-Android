package app.petalbook.android

import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OfPersonTest {
    /** What the app is and looks like whoever is signed in, and what the page itself says anew. */
    private val ofNobody = setOf(
        "activity", "root", "start", "backChanged", "leave", "hides", "origin", "entries", "bridge", "signIn", "page", "forgetting", "pageClears", "listener", "kept", "slop",
        "holder", "scale", "notices", "retry", "unsupported", "fade", "fades", "system", "keyboard", "corners", "overPage", "motion", "isSeen", "isTap", "downAt",
        "isInFront", "left", "saidNewer", "heardNewer", "arrivals", "outgoing", "arrived", "isPrinting", "place", "goes", "local", "behind", "isClosed", "isGoing", "bottomBar", "reminders", "asks", "pushes", "firstAsk", "hearsNotices", "isThere", "update", "bar", "barWasShown", "barWish", "step", "back", "hasLayer", "waitMark", "desk",
    )
    private val fields = Shell::class.java.declaredFields.filter { !it.isSynthetic && !Modifier.isStatic(it.modifiers) }.map { it.name }.toSet()
    private val ofPerson = OfPerson.entries.flatMap { it.fields.toList() }

    private val gone = mutableListOf<OfPerson>()
    private val shown = mutableListOf<Who?>()
    private val forgetting = Forgetting({ who, isHidden -> shown += who.takeIf { !isHidden } }) { gone += it }
    private val ann = Who("d1", "u1", isAlone = true)

    @Test fun somebodyElseOnThePageThatStaysSeesNothingOfTheOneBefore() {
        forgetting.somebodyElse()
        assertEquals(OfPerson.entries - OfPerson.CHOICE, gone)
    }

    @Test fun withASignOutAllGoes() {
        forgetting.signedOut()
        assertEquals(OfPerson.entries, gone)
    }

    private val passing = OfPerson.entries - OfPerson.CHOICE - OfPerson.DOWNLOADS

    @Test fun atTheSignInNothingOfTheOneBeforeIsShown() {
        forgetting.isAt("/s/default")
        forgetting.isThere(ann)
        gone.clear()
        forgetting.isAt("/login")
        assertEquals(passing, gone)
        assertNull(shown.last())
        // Their sign-in may still be there, and what is open to all says nothing.
        forgetting.isThere(ann)
        forgetting.isAt("/rules")
        forgetting.isAt("/register/confirm")
        assertNull(shown.last())
        // The same person is back.
        forgetting.isAt("/s/default")
        assertEquals(ann, shown.last())
    }

    @Test fun whoeverSignsInIsShownTheirsOnceTheSignInIsGone() {
        forgetting.isThere(ann)
        forgetting.isAt("/login")
        val bob = Who("d2", turn = 1)
        forgetting.isThere(null)
        forgetting.isThere(bob)
        assertNull(shown.last())
        forgetting.isAt("/l/x")
        assertEquals(bob, shown.last())
        // Who that is may be heard late: by then the message and the open list are theirs.
        gone.clear()
        forgetting.isThere(bob.copy(user = "u2"))
        assertEquals("u2", shown.last()?.user)
        assertEquals(emptyList<OfPerson>(), gone)
    }

    /** Back from the sign-in leads to the page before, which has nobody to show it to. */
    @Test fun whereTheServerRefusedTheOneBeforeNoPageBringsThemBack() {
        val refused = ann.copy(isRefused = true)
        forgetting.isAt("/s/default")
        forgetting.isThere(refused)
        // As long as the page still works for them they lose nothing.
        assertEquals(refused, shown.last())
        forgetting.isAt("/login")
        forgetting.isAt("/s/default")
        assertNull(shown.last())
        // Asked once more, the server takes it.
        forgetting.isThere(ann)
        assertEquals(ann, shown.last())
    }

    @Test fun aSignInThatIsGivenUpOnAnotherPageBringsNobodyBack() {
        forgetting.isAt("/s/default")
        forgetting.isThere(ann)
        forgetting.isAt("/login")
        // Half signed in, somebody reads the rules, and leaves it at that.
        forgetting.isThere(null)
        forgetting.isAt("/rules")
        forgetting.isThere(ann)
        assertNull(shown.last())
    }

    @Test fun whoIsHeardOfOnlyAtTheSignInIsNotShownOnAnOpenPage() {
        forgetting.isAt("/login")
        forgetting.isThere(ann)
        forgetting.isAt("/rules")
        assertNull(shown.last())
        forgetting.isAt("/s/default")
        assertEquals(ann, shown.last())
    }

    @Test fun aGuestSeesTheirsOnAnOpenPage() {
        forgetting.isThere(Who(Who.NOBODY))
        forgetting.isAt("/login")
        assertNull(shown.last())
        forgetting.isAt("/l/x")
        assertEquals(Who.NOBODY, shown.last()?.key)
    }

    @Test fun whereItCannotBeSaidWhoIsThereNothingIsShown() {
        forgetting.isAt("/s/default")
        forgetting.isThere(ann)
        gone.clear()
        forgetting.isThere(null)
        assertNull(shown.last())
        assertEquals(passing, gone)
        forgetting.isThere(ann)
        assertEquals(ann, shown.last())
    }

    @Test fun aNewFieldOfTheWindowIsEitherOfThePersonOrHoldsNothingOfThem() =
        assertEquals("name it in OfPerson, or here if it holds nothing of a person", emptySet<String>(), fields - ofPerson.toSet() - ofNobody)

    @Test fun eachNameIsAFieldAndIsNamedOnce() {
        assertEquals(emptySet<String>(), ofPerson.toSet() + ofNobody - fields)
        assertEquals((ofPerson + ofNobody).size, (ofPerson + ofNobody).toSet().size)
    }
}
