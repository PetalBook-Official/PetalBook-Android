package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** `language.set`: the app's own words are in the language of the page's. */
class WordsTest {
    private fun read(vararg payload: Pair<String, Any?>) = Call.read("language.set", mapOf(*payload), emptySet())

    @Test fun theLanguageIsListedWhereverThePageIs() {
        for (place in Place.entries) assertTrue(place.name, "language.set" in Call.listed(place, hasBar = false, hasEngine = false, hasPlaces = true))
    }

    @Test fun aTagIsTaken() {
        for (tag in listOf("en-US", "zh-CN", "fr", "zh-Hant-TW")) assertEquals(Call.SetLanguage(tag), read("tag" to tag))
    }

    @Test fun whatIsNoTagIsRefused() {
        for (wrong in listOf(null, 1, "", "e", "en_US", "en-US\n", " en", "en-" + "abcdefgh-".repeat(4) + "a")) {
            assertEquals("$wrong", "denied", (runCatching { read("tag" to wrong) }.exceptionOrNull() as? Refusal)?.code)
        }
    }

    @Test fun theAppHasWordsInTwoLanguagesAndLeavesTheRestToTheSystem() {
        assertEquals("zh-CN", Words.own("zh-CN")?.toLanguageTag())
        assertEquals("en-US", Words.own("en-US")?.toLanguageTag())
        assertEquals("zh-Hant-TW", Words.own("zh-Hant-TW")?.toLanguageTag())
        assertNull(Words.own("fr-FR"))
        assertNull(Words.own(null))
    }

    /** There is no Android here to read a resource with, so this reads the code: a word of the activity's own is in the system's language. */
    @Test fun everyWordIsReadInThatLanguage() {
        val past = Regex("""\b(activity|context)\.(getString|getText)\(|(?<![.\w])(resources\.getQuantityString|getString\(R\.)|\bsetText\((words|action|R\.)|Toast\.makeText\(\w+, (if |R\.|words\b)""")
        val found = File("src/main/kotlin/app/petalbook/android").listFiles()!!.filter { it.name != "Words.kt" }
            .flatMap { file -> file.readLines().filter(past::containsMatchIn).map { "${file.name}: ${it.trim()}" } }
        assertEquals(emptyList<String>(), found)
    }
}
