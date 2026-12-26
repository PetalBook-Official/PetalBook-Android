package app.petalbook.android

import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Test

class OfPersonTest {
    /** What the app is and looks like whoever is signed in, and what the page itself says anew. */
    private val ofNobody = setOf(
        "activity", "root", "start", "backChanged", "leave", "hides", "origin", "entries", "bridge", "signIn", "page", "forgetting", "pageClears", "listener", "kept", "slop",
        "holder", "scale", "notices", "retry", "unsupported", "fade", "fades", "system", "keyboard", "corners", "overPage", "motion", "isSeen", "isTap", "downAt",
        "bottomBar", "bar", "barWasShown", "barWish", "step", "back", "hasLayer",
    )
    private val fields = Shell::class.java.declaredFields.filter { !it.isSynthetic && !Modifier.isStatic(it.modifiers) }.map { it.name }.toSet()
    private val ofPerson = OfPerson.entries.flatMap { it.fields.toList() }

    private val gone = mutableListOf<OfPerson>()
    private val forgetting = Forgetting { gone += it }

    @Test fun somebodyElseOnThePageThatStaysSeesNothingOfTheOneBefore() {
        forgetting.somebodyElse()
        assertEquals(OfPerson.entries - OfPerson.CHOICE, gone)
    }

    @Test fun withASignOutAllGoes() {
        forgetting.signedOut()
        assertEquals(OfPerson.entries, gone)
    }

    @Test fun aNewFieldOfTheWindowIsEitherOfThePersonOrHoldsNothingOfThem() =
        assertEquals("name it in OfPerson, or here if it holds nothing of a person", emptySet<String>(), fields - ofPerson.toSet() - ofNobody)

    @Test fun eachNameIsAFieldAndIsNamedOnce() {
        assertEquals(emptySet<String>(), ofPerson.toSet() + ofNobody - fields)
        assertEquals((ofPerson + ofNobody).size, (ofPerson + ofNobody).toSet().size)
    }
}
