package app.petalbook.android

import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** `share.open`: what the system's sheet is given. */
class SendingTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun onlyAnAddressOfAFileOfThisPlaceIsFetched() {
        for (path in listOf("/api/spaces/s/files/assets/a/x.pdf", "/api/shared/s/p/files/x.png", "/device/api/spaces/s/files/assets/%E4%B8%AD%20%231.png", "/api/spaces/s/export?page=01FX00000Z&format=md", "/device/api/spaces/s/export?page=p-1&format=html"))
            assertTrue(path, Sending.isFile(path))
        for (path in listOf("https://a.test/api/spaces/s/files/x", "//a.test/api/spaces/s/files/x", "/api/spaces/s/files", "/api/spaces/s/pages/x", "/api/session", "/device/local/api/spaces/s/files/x",
            "/api/spaces/s/files/../x", "/api/spaces/s/files/%2e%2e/x", "/api/spaces/s/files/a%2F..%2F..%2Fsession", "/api/spaces/s/files/a%5Cb", "/api/spaces/s/files//x", "/api/spaces/s/files/x#y",
            "/api/spaces/s/files/a b", "/api/spaces/s/files/a\\b", "/API/spaces/s/files/x", "/api/spaces/s/files/%zz", "file:///data/x", "content://x/y", "",
            // A file has no query, and an export is of one page and nothing else.
            "/api/spaces/s/files/x?download=1", "/api/spaces/s/export", "/api/spaces/s/export?page=p", "/api/spaces/s/export?page=&format=md", "/api/spaces/s/export?format=md", "/api/spaces/s/export?page=p&format=site",
            "/api/spaces/s/export?page=p&format=md&top=0", "/api/spaces/s/export?folder=f&format=md", "/api/spaces/s/export?page=p&page=q&format=md", "/api/spaces/s/export?page=a%26format%3Dsite&format=md",
            "/api/shared/s/p/export?page=p&format=md", "/device/local/api/spaces/s/export?page=p&format=md", "/api/spaces/../export?page=p&format=md"))
            assertFalse(path, Sending.isFile(path))
    }

    @Test fun theAddressIsOnALineOfItsOwn() {
        assertEquals("note\nhttps://a.test", Sending.words("note", "https://a.test"))
        assertEquals("https://a.test", Sending.words(null, "https://a.test"))
        assertEquals("see https://a.test here", Sending.words("see https://a.test here", "https://a.test"))
        assertEquals("https://a.test/x\nhttps://a.test", Sending.words("https://a.test/x", "https://a.test"))
    }

    @Test fun theTypeSaysWhatTheyAllAre() {
        val types = mapOf("png" to "image/png", "jpg" to "image/jpeg", "pdf" to "application/pdf")
        assertEquals("image/png", Sending.type(listOf("a.PNG"), types::get))
        assertEquals("image/*", Sending.type(listOf("a.png", "b.jpg"), types::get))
        assertEquals("*/*", Sending.type(listOf("a.png", "b.pdf"), types::get))
        assertEquals("application/octet-stream", Sending.type(listOf("a"), types::get))
    }

    @Test fun aPdfIsOnPaperOfTheRegionAndWholeOrNotAtAll() {
        for (country in listOf("US", "CA", "MX", "us")) assertTrue(country, Pdf.isLetter(country))
        for (country in listOf("CN", "DE", "GB", "JP", "")) assertFalse(country, Pdf.isLetter(country))
        val file = temporary.newFile()
        for ((text, whole) in listOf("%PDF-1.4\n" + "x".repeat(2000) + "\n%%EOF\n" to true, "%PDF-1.4\n" + "x".repeat(2000) to false, "" to false, "<html>" + "x".repeat(100) + "%%EOF" to false)) {
            file.writeText(text)
            assertEquals(text.take(9), whole, Pdf.isWhole(file))
        }
        assertFalse(Pdf.isWhole(File(temporary.root, "none")))
    }

    private fun answer(bytes: Int, status: Int = 200) = Sending.Fetched(status, "application/pdf", "attachment", ByteArrayInputStream(ByteArray(bytes)))
    private var free = 1_000_000_000L
    private fun fetch(vararg names: String, get: (String) -> Sending.Fetched) =
        Sending.fetch(temporary.root, names.map { SharedOut("/api/spaces/s/files/$it", it) }, most = 100, { free }, get)
    private fun refused(work: () -> Unit) = (runCatching(work).exceptionOrNull() as? Refusal)?.code
    private fun left() = temporary.root.walk().filter { it.isFile }.count()

    @Test fun theFilesAreFetchedUnderTheirNames() {
        val files = fetch("a.pdf", "../b.pdf", "a.pdf") { answer(10) }
        assertEquals(listOf("a.pdf", "b.pdf", "a.pdf"), files.map { it.name })
        assertEquals(3, files.toSet().size)
        assertTrue(files.all { it.length() == 10L && it.canonicalPath.startsWith(temporary.root.canonicalPath) })
    }

    @Test fun oneThatFailsLeavesNoneBehind() {
        assertEquals("gone", refused { fetch("a", "b") { if (it.endsWith("b")) answer(0, 404) else answer(10) } })
        assertEquals("failed", refused { fetch("a") { answer(0, 302) } })
        assertEquals("failed", refused { fetch("a") { answer(0, 401) } })
        assertEquals("offline", refused { fetch("a", "b") { if (it.endsWith("b")) throw IOException("no network") else answer(10) } })
        assertEquals("too_large", refused { fetch("a", "b") { answer(60) } })
        assertEquals("failed", refused { fetch("a") { Sending.Fetched(200, "text/html", null, ByteArrayInputStream(ByteArray(3))) } })
        free = 64L * 1024 * 1024
        assertEquals("disk_full", refused { fetch("a") { answer(10) } })
        assertEquals(0, left())
    }

    @Test fun aBreakInTheMiddleIsOffline() {
        val broken = object : InputStream() { override fun read(): Int = throw IOException("lost") }
        assertEquals("offline", refused { fetch("a") { Sending.Fetched(200, null, "attachment", broken) } })
        assertEquals(0, left())
    }

    @Test fun whatWasFetchedGoesAfterADayAndAllOfItAtAStart() {
        val old = fetch("a") { answer(1) }.single()
        val new = fetch("b") { answer(1) }.single()
        old.parentFile!!.setLastModified(1_000_000)
        Sending.sweep(temporary.root, before = 2_000_000)
        assertFalse(old.exists())
        assertTrue(new.exists())
        Sending.sweep(temporary.root, before = Long.MAX_VALUE)
        assertFalse(new.exists())
        assertTrue(File(temporary.root, "").list()!!.isEmpty())
    }
}
