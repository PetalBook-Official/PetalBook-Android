package app.petalbook.android

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.CompletableFuture

/**
 * Saves a file where the person says, in the system's own window, which needs no permission. What was written is read again and
 * compared: what is here may be deleted next. One for the whole app, as Android may take the window away under the system's.
 */
class SystemSaver(private val resolver: ContentResolver) : FileSaver {
    /** What opens the system's window, from one of the app's. It throws where there is none to open. */
    fun interface Window { fun open(wish: Intent, request: Int) }

    /** On the main thread, like all below but [save]. */
    var window: Window? = null
    private val main = Handler(Looper.getMainLooper())
    private var asked: Asked? = null
    private var numbers = 0

    private class Asked(val number: Int) { val answer = CompletableFuture<Uri?>() }

    override fun save(file: File, name: String): FileSaver.Outcome {
        val asked = CompletableFuture<Asked?>().also { main.post { it.complete(open(name)) } }.get() ?: return FileSaver.Outcome.FAILED
        val to = asked.answer.get() ?: return FileSaver.Outcome.CANCELED
        return try {
            write(file, to)
            if (!isThere(file, to)) throw IOException("not the same")
            FileSaver.Outcome.SAVED
        } catch (_: Exception) {
            // Another app's part, which may answer with anything.
            drop(to)
            FileSaver.Outcome.FAILED
        }
    }

    /** Null: the window cannot be opened, or is open already. */
    private fun open(name: String): Asked? {
        val window = window?.takeIf { asked == null } ?: return null
        val asked = Asked(numbers++ % REQUESTS)
        val wish = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/zip").putExtra(Intent.EXTRA_TITLE, name)
        return try {
            window.open(wish, FIRST + asked.number)
            asked.also { this.asked = it }
        } catch (_: ActivityNotFoundException) { null } catch (_: SecurityException) { null }
    }

    /** True: the answer was for here. */
    fun answered(request: Int, result: Int, data: Intent?): Boolean {
        if (request !in FIRST until FIRST + REQUESTS) return false
        val to = data?.data?.takeIf { result == Activity.RESULT_OK }
        val asked = asked?.takeIf { it.number == request - FIRST }
        if (asked != null) {
            this.asked = null
            asked.answer.complete(to)
        } else if (to != null) Thread { if (size(to) == 0L) drop(to) }.start() // From before the app was ended: the system has made an empty file for it.
        return true
    }

    /** [window] is gone. The one that comes in its place gets the answer; where none does, [isOver], nobody will. */
    fun closed(window: Window, isOver: Boolean) {
        if (this.window !== window) return
        this.window = null
        if (!isOver) return
        asked?.answer?.complete(null)
        asked = null
    }

    private fun write(file: File, to: Uri) {
        val out = resolver.openFileDescriptor(to, "wt") ?: throw IOException("not opened")
        out.use {
            FileOutputStream(it.fileDescriptor).let { stream -> file.inputStream().use { from -> from.copyTo(stream) } }
            // What leads to another app cannot be told to. Any other fault means that it may not be there, though it can be read again from the memory.
            try { Os.fsync(it.fileDescriptor) } catch (e: ErrnoException) { if (e.errno !in UNSYNCED) throw e }
            if (it.canDetectErrors()) it.checkError()
        }
    }

    private fun isThere(file: File, at: Uri) = resolver.openInputStream(at)?.use { there -> file.inputStream().use { Exports.isSame(it, there) } } == true

    private fun size(uri: Uri): Long? = try {
        resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null }
    } catch (_: RuntimeException) { null }

    private fun drop(uri: Uri) { try { DocumentsContract.deleteDocument(resolver, uri) } catch (_: Exception) {} }

    private companion object {
        /** Beside those of Browser and Choosing. */
        const val FIRST = 2000
        const val REQUESTS = 1000
        /** This cannot be written through at all. */
        val UNSYNCED = setOf(OsConstants.EINVAL, OsConstants.ENOSYS, OsConstants.EOPNOTSUPP)
    }
}
