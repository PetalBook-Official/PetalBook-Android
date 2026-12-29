package app.petalbook.android

import app.petalbook.android.GoingOn.Does
import org.junit.Assert.assertEquals
import org.junit.Test

class GoingOnTest {
    private val said = mutableListOf<String>()
    private val on = GoingOn()
    private fun opens(name: String, isWanted: Boolean = true, isAsking: Boolean = false) = on.opens(isWanted, isAsking, GoingOn.Page({ said += "$name clears" }, { said += "$name opens" }))

    @Test fun aPageIsOpenedWhereNothingWasCutOff() {
        assertEquals(Does.OPENS, opens("a", isWanted = false))
        assertEquals("a sign-out of this process, as while the person looks for a place for files", Does.OPENS, opens("a", isAsking = true))
        on.ends(isOut = false)
        assertEquals(emptyList<String>(), said)
    }

    @Test fun thePageIsHeldUntilItIsKnown() {
        assertEquals(Does.ASKS, opens("a"))
        assertEquals(emptyList<String>(), said)
        on.ends(isOut = false)
        assertEquals(listOf("a opens"), said)
        assertEquals("and then it is over", Does.OPENS, opens("b", isWanted = false))
    }

    /** A notice that is tapped, or a new window: what is typed in it would go with the rest, and nobody was shown it. */
    @Test fun aSecondOneIsHeldTooAndTakesThePlaceOfTheFirst() {
        for (isOut in listOf(true, false)) {
            said.clear()
            assertEquals(Does.ASKS, opens("a"))
            assertEquals(Does.WAITS, opens("b", isAsking = true))
            assertEquals("also where it is on the disk no more", Does.WAITS, opens("c", isWanted = false))
            on.ends(isOut)
            assertEquals(listOf(if (isOut) "c clears" else "c opens"), said)
        }
    }
}
