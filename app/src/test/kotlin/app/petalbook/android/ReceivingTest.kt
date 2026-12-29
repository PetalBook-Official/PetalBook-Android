package app.petalbook.android

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What an intent of another app's may say. */
class ReceivingTest {
    private val send = "android.intent.action.SEND"
    private val history = 0x00100000

    @Test fun itIsTakenOnceAndNeverAgain() {
        assertTrue(Receiving.isNew(send, 0, isRestored = false))
        assertTrue(Receiving.isNew("android.intent.action.SEND_MULTIPLE", 0, isRestored = false))
        assertFalse("a window made anew: turned, or after the app was ended", Receiving.isNew(send, 0, isRestored = true))
        assertFalse("from the recent apps", Receiving.isNew(send, history, isRestored = false))
        assertFalse(Receiving.isNew("android.intent.action.MAIN", 0, isRestored = false))
        assertFalse(Receiving.isNew(null, 0, isRestored = false))
    }

    @Test fun onlyAnotherAppsContentIsRead() {
        val own = "app.petalbook.android"
        fun allowed(scheme: String?, authority: String?, owner: String? = null) = Receiving.isAllowed(scheme, authority, own, owner)
        assertTrue(allowed("content", "media", "com.android.providers.media"))
        assertTrue(allowed("content", "com.other.files", null))
        assertFalse(allowed("file", "", null))
        assertFalse(allowed("file", "media", null))
        assertFalse(allowed("android.resource", own, null))
        assertFalse(allowed("content", "$own.files", null))
        assertFalse(allowed("content", "0@$own.files", null))
        assertFalse("by what the system says whose it is, however it is named", allowed("content", "another.name", own))
        assertFalse(allowed(null, null, null))
    }

    @Test fun theWordsAreTakenAsTheyCome() {
        val words = Receiving.words(StringBuilder("line\nline "), "<b>x</b>", "A  title\nof two", null)
        assertEquals("line\nline ", words.text)
        assertNull("html only where there is no text", words.html)
        assertEquals("A title of two", words.title)
        assertEquals("<b>x</b>", Receiving.words(null, "<b>x</b>", null, "T").html)
        assertEquals("T", Receiving.words(null, "<b>x</b>", " ", "T").title)
        assertEquals("a\nb", Receiving.words(listOf("a", 1, "b"), null, null, null).text)
        assertEquals(300, Receiving.words("x", null, "长".repeat(400), null).title!!.length)
    }

    @Test fun whatIsOfAnotherKindIsNothing() {
        for (wrong in listOf(1, listOf(1), Any(), "  ", null)) {
            val words = Receiving.words(wrong, wrong, wrong, wrong)
            if (wrong !is String) assertNull("$wrong", words.title)
            assertNull("$wrong", words.text)
            assertFalse(words.isTooLong)
        }
    }

    @Test fun aTextThatIsTooLongIsNotCutSilently() {
        assertEquals(200_000, Receiving.words("a".repeat(200_000), null, null, null).text!!.length)
        val long = Receiving.words("a".repeat(200_001), null, null, null)
        assertNull(long.text)
        assertTrue(long.isTooLong)
        assertTrue(Receiving.words(null, "a".repeat(200_001), null, null).isTooLong)
    }

    // ---- As the package says it

    private fun main(path: String) = File("src/main/$path").readText()

    @Test fun theSheetOffersTheAppOnlyUnderItsOwnNameAndOneConstantTakesItAway() {
        val manifest = main("AndroidManifest.xml")
        val alias = Regex("<activity-alias[\\s\\S]*?</activity-alias>").find(manifest)!!.value
        for (needed in listOf("android:name=\".Receive\"", "android:targetActivity=\".MainActivity\"", "android:enabled=\"\${takesShared}\"", send, "android.intent.action.SEND_MULTIPLE", "android:mimeType=\"*/*\""))
            assertTrue(needed, needed in alias)
        assertEquals("the window itself takes no share by a filter", 1, Regex("action.SEND\"").findAll(manifest).count())
        assertTrue(Regex("val takesShared = true").containsMatchIn(File("build.gradle.kts").readText()))
    }

    /** What waits is content of the person's: in no backup, of no kind. */
    @Test fun whatIsSharedIsInNoBackup() {
        for (rules in listOf("res/xml/backup_rules.xml", "res/xml/data_extraction_rules.xml")) {
            val included = Regex("<include [^>]*>").findAll(main(rules)).map { it.value }.toList()
            assertTrue(included.isNotEmpty())
            for (one in included) assertTrue("$rules: $one", "domain=\"file\"" in one && "path=\"pages/" in one)
        }
        val source = File("src/main/kotlin/app/petalbook/android/Arrivals.kt").readText()
        assertTrue("File(context.noBackupFilesDir, \"shared\")" in source)
    }

    @Test fun thePictureOfALinkIsNoFile() {
        fun files(type: String?, text: Any?, stream: List<String> = emptyList()) = Receiving.addresses(stream, listOf("clip", "clip"), type, text)
        assertEquals(emptyList<String>(), files("text/plain", "https://a.test"))
        assertEquals(emptyList<String>(), files("Text/HTML", StringBuilder("x")))
        assertEquals("too long is a text all the same", emptyList<String>(), files("text/plain", "a".repeat(200_001)))
        assertEquals(listOf("clip"), files("text/plain", null))
        assertEquals(listOf("clip"), files("text/plain", " "))
        assertEquals(listOf("clip"), files("image/png", "a caption"))
        assertEquals(listOf("clip"), files(null, "a caption"))
        assertEquals("what is named as a file is one", listOf("a"), files("text/plain", "x", listOf("a", "a")))
    }

    @Test fun onlyTheLengthOfTheOpenedFileIsHeldAgainstIt() {
        assertEquals(5L, Receiving.length(5))
        assertEquals(0L, Receiving.length(0))
        assertNull("it says none", Receiving.length(-1))
        assertFalse("a column that is often wrong", "OpenableColumns.SIZE" in main("kotlin/app/petalbook/android/Receiving.kt"))
    }
}
