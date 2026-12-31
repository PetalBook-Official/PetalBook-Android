package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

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

    @Test fun theAppHasWordsInEnglishAndChineseAndLeavesTheRestToTheSystem() {
        assertEquals("zh-CN", Words.own("zh-CN")?.toLanguageTag())
        assertEquals("en-US", Words.own("en-US")?.toLanguageTag())
        assertEquals("zh-Hant-TW", Words.own("zh-Hant-TW")?.toLanguageTag())
        assertNull(Words.own("fr-FR"))
        assertNull(Words.own(null))
    }

    /** Android 7 and later never take `values-zh` for a reader of Traditional Chinese: script by script, zh-TW, zh-HK and zh-MO are `zh-Hant`. */
    @Test fun everyWordIsThereInAllThreeLanguagesWithItsPlaces() {
        val place = Regex("""%(\d+\$)?[sd]""")
        for (part in listOf("main", "site", "internal")) {
            fun read(folder: String): Map<String, List<String>> {
                val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/$part/res/$folder/strings.xml")).documentElement
                val all = (0 until root.childNodes.length).map(root.childNodes::item).filterIsInstance<Element>().filter { it.getAttribute("translatable") != "false" }
                // Of a plural its last form: Chinese has that one alone.
                return all.associate { word ->
                    val text = (word.getElementsByTagName("item").let { if (it.length > 0) it.item(it.length - 1) else word }).textContent
                    assertTrue("$folder ${word.getAttribute("name")}", text.isNotBlank())
                    word.getAttribute("name") to place.findAll(text).map { it.value }.sorted().toList()
                }
            }
            val own = read("values")
            for (folder in listOf("values-zh", "values-b+zh+Hant")) assertEquals("$part $folder", own, read(folder))
        }
    }

    @Test fun theTraditionalWordsAreNotSimplifiedOnes() {
        val simplified = Regex("[这个为开关闭页载网络设备储录图标签账号显请选择删应读写无们说话时间级统试误]")
        for (part in listOf("main", "site", "internal")) {
            val text = File("src/$part/res/values-b+zh+Hant/strings.xml").readText()
            assertEquals(part, emptyList<String>(), simplified.findAll(text).map { it.value }.toList())
        }
    }

    /** There is no Android here to read a resource with, so this reads the code: a word of the activity's own is in the system's language. */
    @Test fun everyWordIsReadInThatLanguage() {
        val past = Regex("""\b(activity|context)\.(getString|getText)\(|(?<![.\w])(resources\.getQuantityString|getString\(R\.)|\bsetText\((words|action|R\.)|Toast\.makeText\(\w+, (if |R\.|words\b)""")
        val found = File("src/main/kotlin/app/petalbook/android").listFiles()!!.filter { it.name != "Words.kt" }
            .flatMap { file -> file.readLines().filter(past::containsMatchIn).map { "${file.name}: ${it.trim()}" } }
        assertEquals(emptyList<String>(), found)
    }
}
