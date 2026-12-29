package app.petalbook.android

import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.print.PdfFile
import android.print.PrintAttributes
import android.webkit.WebView
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/** The page shown, as its print layout has it, in a PDF file: `share.open` with `pdf`. */
object Pdf {
    /** Whether it can be made here, which is when `share.open.pdf` is listed. */
    val isHere get() = PdfFile.isHere()

    /** Letter where paper is that size, and A4 everywhere else. [country]: of the device's region. */
    fun isLetter(country: String) = country.uppercase() in setOf("US", "CA", "MX", "BZ", "CL", "CO", "CR", "DO", "GT", "NI", "PA", "PH", "PR", "SV", "VE")

    /** Whether it is a whole file: its beginning and its end are those of one. */
    fun isWhole(file: File): Boolean = try {
        RandomAccessFile(file, "r").use {
            val length = it.length()
            if (length < 32) return@use false
            val start = ByteArray(5).also(it::readFully)
            val end = ByteArray(minOf(length, 1024).toInt())
            it.seek(length - end.size)
            it.readFully(end)
            start.decodeToString() == "%PDF-" && "%%EOF" in end.decodeToString()
        }
    } catch (_: IOException) {
        false
    }

    /** On the main thread. [done], there: whether [into] is there, whole. Without it there is no file. */
    fun write(view: WebView, into: File, country: String, done: (Boolean) -> Unit) {
        val main = Handler(Looper.getMainLooper())
        val beside = File(into.parentFile, "${into.name}.part")
        val signal = CancellationSignal()
        var isOver = false
        var file: ParcelFileDescriptor? = null
        fun over(isWritten: Boolean) {
            if (isOver) return
            isOver = true
            try { file?.close() } catch (_: IOException) {}
            val isThere = isWritten && isWhole(beside) && beside.renameTo(into)
            if (!isThere) beside.delete()
            done(isThere)
        }
        val tooLong = Runnable {
            signal.cancel()
            over(false)
        }
        main.postDelayed(tooLong, LONGEST)
        try {
            file = ParcelFileDescriptor.open(beside, ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE or ParcelFileDescriptor.MODE_READ_WRITE)
            val paper = PrintAttributes.Builder()
                .setMediaSize(if (isLetter(country)) PrintAttributes.MediaSize.NA_LETTER else PrintAttributes.MediaSize.ISO_A4)
                .setResolution(PrintAttributes.Resolution("pdf", "pdf", 300, 300))
                // The page's own style has the margins.
                .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
                .build()
            PdfFile.write(view.createPrintDocumentAdapter(into.name), paper, file, signal) {
                main.removeCallbacks(tooLong)
                over(it)
            }
        } catch (_: IOException) {
            main.removeCallbacks(tooLong)
            over(false)
        } catch (_: RuntimeException) {
            main.removeCallbacks(tooLong)
            over(false)
        }
    }

    private const val LONGEST = 60_000L
}
