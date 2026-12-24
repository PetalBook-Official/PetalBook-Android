package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuestionTest {
    private val said = mutableListOf<String>()
    private val reply = Reply({ said += "yes $it" }, { said += "no" })

    @Test fun thePageGetsOneAnswer() {
        // The button answers, and the dialog that goes because of it would say no.
        reply.yes("a name")
        reply.no()
        assertEquals(listOf("yes a name"), said)
    }

    @Test fun whatGoesWithoutAnAnswerSaysNo() {
        reply.no()
        reply.no()
        reply.yes("too late")
        assertEquals(listOf("no"), said)
    }

    @Test fun whatEachKindHas() {
        assertFalse(Question(Question.Kind.ALERT, "").canRefuse)
        assertTrue(Question(Question.Kind.CONFIRM, "").canRefuse)
        assertFalse(Question(Question.Kind.CONFIRM, "").hasField)
        assertTrue(Question(Question.Kind.PROMPT, "").run { canRefuse && hasField })
    }
}
