package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FileNameTest {
    @Test fun theServersNameComesFirst() {
        val header = "attachment; filename=\"____.pdf\"; filename*=UTF-8''%E4%BC%9A%E8%AE%AE%20%E8%AE%B0%E5%BD%95.pdf"
        assertEquals("会议 记录.pdf", FileName.of(header, "other.pdf", "/api/x/y.pdf"))
        assertEquals("a \"b\".txt".replace('"', '_'), FileName.of("attachment; filename=\"a \\\"b\\\".txt\"", null, null))
        assertEquals("plain.csv", FileName.of("attachment; filename=plain.csv", null, null))
        assertEquals("a;b.txt", FileName.of("attachment; filename=\"a;b.txt\"", null, null))
    }

    @Test fun thenTheLinksThenTheAddress() {
        assertEquals("统计.csv", FileName.of(null, "统计.csv", "/api/x"))
        assertEquals("我的 文件#1.pdf", FileName.of("inline", "", "/api/spaces/s/files/assets/我的 文件#1.pdf"))
        assertEquals("download", FileName.of(null, null, "/"))
        // What cannot be read is as if it were not there.
        assertEquals("x.zip", FileName.of("attachment; filename*=UTF-8''%E4%Z", "x.zip", null))
        assertEquals("x.zip", FileName.of("attachment; filename*=latin1''%E4", "x.zip", null))
    }

    @Test fun aNameIsNoPath() {
        assertEquals("passwd", FileName.clean("../../etc/passwd"))
        assertEquals("evil.sh", FileName.clean("..\\..\\evil.sh"))
        assertEquals("x", FileName.of("attachment; filename*=UTF-8''..%2F..%2Fx", null, null))
        assertEquals("nomedia", FileName.clean(".nomedia"))
        for (nothing in listOf("", ".", "..", "a/", " . ", "\u202e\u0000")) assertNull(nothing, FileName.clean(nothing))
    }

    @Test fun aNameSaysWhatItIs() {
        assertEquals("photogpj.exe", FileName.clean("photo\u202egpj.exe"))
        assertEquals("ab.txt", FileName.clean("a\u0000\n\u200bb.txt\u2028"))
        assertEquals("a_b_c.txt", FileName.clean("a:b?c.txt "))
    }

    @Test fun aNumberStandsBeforeTheEnding() {
        assertEquals("报告 7.pdf", FileName.numbered("报告.pdf", 7))
        assertEquals("x 7", FileName.numbered("x", 7))
        assertTrue(FileName.numbered("长".repeat(65) + ".docx", 1798758853123).let { it.endsWith("长 1798758853123.docx") && it.encodeToByteArray().size <= 200 })
    }

    @Test fun aLongNameKeepsItsEnding() {
        val long = FileName.clean("长".repeat(300) + ".docx")!!
        assertTrue(long.endsWith("长.docx") && long.encodeToByteArray().size in 196..200)
        val smile = FileName.clean("a" + "\uD83D\uDE00".repeat(100) + ".md")!!
        assertEquals(smile, smile.encodeToByteArray().decodeToString())
        assertTrue(smile.endsWith("\uD83D\uDE00.md"))
        assertEquals(200, FileName.clean("x".repeat(999))!!.length)
    }
}
