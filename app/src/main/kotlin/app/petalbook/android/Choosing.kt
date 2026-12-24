package app.petalbook.android

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.content.res.AssetFileDescriptor
import android.net.Uri
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.view.Gravity
import android.webkit.ValueCallback
import android.webkit.WebChromeClient.FileChooserParams
import android.widget.ProgressBar
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

/** The page's file inputs: the system's own chooser, and the camera for a picture. Neither needs a permission. */
class Choosing(private val activity: Activity) {
    private val folder = File(activity.cacheDir, FOLDER)
    /** A thread for each, as one may wait for another app for ever. */
    private val copying = Executors.newCachedThreadPool()
    private val main = Handler(Looper.getMainLooper())
    /** The one input that waits. It takes no other press until it has an answer. */
    private var asked: Asked? = null
    private var numbers = 0
    private var waiting: AlertDialog? = null

    private class Asked(val number: Int, val answer: ValueCallback<Array<Uri>>, val photo: File?) {
        @Volatile var isOver = false
        /** For the other app, which may be waiting for its own server. */
        val signal = CancellationSignal()
        val open = AtomicReference<AssetFileDescriptor>()
    }

    fun choose(answer: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
        finish(null)
        val types = Picking.types(params.acceptTypes.orEmpty().toList())
        val pick = Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).apply {
            type = types.singleOrNull() ?: "*/*"
            if (types.size > 1) putExtra(Intent.EXTRA_MIME_TYPES, types.toTypedArray())
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, params.mode == FileChooserParams.MODE_OPEN_MULTIPLE)
        }
        val photo = if (Picking.takesPhoto(types)) newFile("IMG_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(Date())}.jpg") else null
        val camera = photo?.let { file ->
            val uri = shared(file)
            Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, uri).addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                .apply { clipData = ClipData.newRawUri(null, uri) }.takeIf { it.resolveActivity(activity.packageManager) != null }
        }
        val asked = Asked(numbers++ % REQUESTS, answer, photo.takeIf { camera != null }).also { this.asked = it }
        try {
            activity.startActivityForResult(if (camera == null) pick else Intent.createChooser(pick, null).putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(camera)), FIRST + asked.number)
        } catch (_: ActivityNotFoundException) {
            finish(null)
        } catch (_: SecurityException) {
            finish(null)
        }
        return true
    }

    /** True: the answer was for here. */
    fun answered(request: Int, result: Int, data: Intent?): Boolean {
        if (request !in FIRST until FIRST + REQUESTS) return false
        // From before the app was ended, or before the page went: nobody waits for it any more.
        val asked = asked?.takeIf { it.number == request - FIRST } ?: return true
        if (result != Activity.RESULT_OK) finish(null) else read(asked, addresses(data))
        return true
    }

    private fun addresses(data: Intent?): List<Uri> {
        val clip = data?.clipData
        return (if (clip != null) (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri } else listOfNotNull(data?.data)).distinct()
    }

    /** Looks at what was chosen, which may be on its way from another computer, and copies what the web view could not read whole. */
    private fun read(asked: Asked, chosen: List<Uri>) {
        main.postDelayed({ if (this.asked === asked) sayWaiting() }, SOON)
        copying.execute {
            val ready = try {
                // A camera answers with its picture alone; some name it once more, by an address they were given by the app.
                val foreign = chosen.filter { Picking.isAllowed(it.scheme, it.authority, activity.packageName) }
                when {
                    foreign.isNotEmpty() -> if (foreign.size == chosen.size) foreign.map { whole(it, asked) } else throw IOException("not allowed")
                    asked.photo != null && asked.photo.length() > 0 && chosen.all { it == shared(asked.photo) } -> listOf(shared(asked.photo))
                    else -> throw IOException("nothing")
                }
            } catch (e: IOException) { e } catch (e: RuntimeException) { e } finally { asked.open.set(null) }
            main.post {
                if (this.asked !== asked) return@post
                if (ready is List<*>) @Suppress("UNCHECKED_CAST") finish((ready as List<Uri>).toTypedArray())
                else {
                    finish(null)
                    Toast.makeText(activity, if (ready is NoSpace) R.string.no_space else R.string.not_read, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun whole(uri: Uri, asked: Asked): Uri {
        val resolver = activity.contentResolver
        val (name, size) = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null, asked.signal)?.use {
            if (!it.moveToFirst()) return@use null
            val at = it.getColumnIndex(OpenableColumns.DISPLAY_NAME) to it.getColumnIndex(OpenableColumns.SIZE)
            (if (at.first < 0) null else it.getString(at.first)) to (if (at.second < 0 || it.isNull(at.second)) null else it.getLong(at.second))
        } ?: (null to null)
        val file = resolver.openAssetFileDescriptor(uri, "r", asked.signal) ?: throw IOException("not opened")
        asked.open.set(file)
        file.use {
            if (asked.isOver) throw IOException("cancelled")
            if (Picking.isWhole(size, it.parcelFileDescriptor.statSize) && it.startOffset == 0L && name != null) return uri
            val copy = newFile(FileName.of(null, name, uri.lastPathSegment))
            try {
                it.createInputStream().use { from ->
                    copy.outputStream().use { to ->
                        val piece = ByteArray(64 * 1024)
                        while (true) {
                            if (asked.isOver) throw IOException("cancelled")
                            val count = from.read(piece)
                            if (count < 0) break
                            try { to.write(piece, 0, count) } catch (e: IOException) { throw if (NoSpace.isIn(e)) NoSpace() else e }
                        }
                    }
                    // Another app's stream that breaks off tells it here, if at all.
                    it.parcelFileDescriptor.takeIf { pipe -> pipe.canDetectErrors() }?.checkError()
                }
                if (maxOf(size ?: 0, it.declaredLength) > copy.length()) throw IOException("cut off")
            } catch (e: Exception) {
                copy.parentFile?.deleteRecursively()
                throw e
            }
            return shared(copy)
        }
    }

    private fun sayWaiting() {
        val space = (24 * activity.resources.displayMetrics.density).toInt()
        waiting = AlertDialog.Builder(activity).setMessage(R.string.reading_file)
            .setView(ProgressBar(activity).apply { setPadding(space, space, space, 0); foregroundGravity = Gravity.CENTER })
            .setNegativeButton(android.R.string.cancel) { _, _ -> finish(null) }.setOnCancelListener { finish(null) }.show()
    }

    /** Every input gets an answer, also "nothing": without one the page could never open a chooser again. */
    private fun finish(files: Array<Uri>?) {
        waiting?.dismiss()
        waiting = null
        val asked = asked ?: return
        this.asked = null
        asked.isOver = true
        copying.execute {
            asked.signal.cancel()
            try { asked.open.getAndSet(null)?.close() } catch (_: IOException) {}
        }
        if (files == null) asked.photo?.parentFile?.deleteRecursively()
        asked.answer.onReceiveValue(files)
    }

    /** A new page is there, or none: what was copied for the one before is of no use. */
    fun pageGone() {
        finish(null)
        clear()
    }

    /** Takes every copy and every picture away. */
    fun clear() { folder.deleteRecursively() }

    private fun newFile(name: String) = File(File(folder, UUID.randomUUID().toString()).apply { mkdirs() }, name)
    private fun shared(file: File) = FileProvider.getUriForFile(activity, "${activity.packageName}.files", file)

    private companion object {
        /** As res/xml/files.xml names it. */
        const val FOLDER = "chosen"
        const val FIRST = 1000
        const val REQUESTS = 1000
        const val SOON = 500L
    }
}
