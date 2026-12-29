package app.petalbook.android

import android.content.ContentResolver
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.CancellationSignal
import android.provider.OpenableColumns
import java.io.IOException

/** What another app sends to this one: `ACTION_SEND` and `ACTION_SEND_MULTIPLE`. Nothing in it is believed. */
object Receiving {
    fun isShare(action: String?) = action == Intent.ACTION_SEND || action == Intent.ACTION_SEND_MULTIPLE

    /**
     * Whether a window that is made with this intent is to take it. [isRestored]: one that is made anew, after the app was
     * ended or for another size; from the list of recent apps the intent comes once more. A new intent for a window that is
     * there is always new.
     */
    fun isNew(action: String?, flags: Int, isRestored: Boolean) = isShare(action) && !isRestored && flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0

    /**
     * Whether it may be read. The app reads with its own rights: an address of its own store would hand what is in there to
     * the page. [owner]: the package that the system says the authority is of; null where it says none.
     */
    fun isAllowed(scheme: String?, authority: String?, own: String, owner: String?) = Picking.isAllowed(scheme, authority, own) && owner != own

    class Words(val text: String?, val html: String?, val title: String?, val isTooLong: Boolean)

    /** Of the extras, as they came. */
    fun words(text: Any?, html: Any?, subject: Any?, title: Any?): Words {
        fun string(of: Any?) = when (of) {
            is CharSequence -> of.toString()
            is List<*> -> of.filterIsInstance<CharSequence>().joinToString("\n")
            else -> null
        }?.takeIf { it.isNotBlank() }
        fun isTooLong(one: String) = one.length > MOST_TEXT && one.codePointCount(0, one.length) > MOST_TEXT
        val plain = string(text)
        val rich = if (plain == null) string(html) else null
        val named = (string(subject) ?: string(title))?.replace(Regex("\\s+"), " ")?.trim()?.let {
            if (it.codePointCount(0, it.length) <= MOST_TITLE) it else it.substring(0, it.offsetByCodePoints(0, MOST_TITLE))
        }
        val isLong = plain?.let(::isTooLong) == true || rich?.let(::isTooLong) == true
        return Words(plain?.takeUnless(::isTooLong), rich?.takeUnless(::isTooLong), named, isLong)
    }

    /**
     * Which addresses are the files that are shared: what the extra names, else the [clipped]. But some browsers put the preview picture
     * of a link there: beside a [text] that is sent as one, it is no file.
     */
    fun <T> addresses(stream: List<T>, clipped: List<T>, type: String?, text: Any?): List<T> {
        val isText = type?.startsWith("text/", ignoreCase = true) == true && words(text, null, null, null).run { this.text != null || isTooLong }
        return stream.ifEmpty { if (isText) emptyList() else clipped }.distinct()
    }

    /** What is held against what came: how long the opened file is said to be. The size that a provider lists is often wrong, and refuses nothing. */
    fun length(declared: Long) = declared.takeIf { it >= 0 }

    /** Reading an extra of another app's may throw: a broken parcel, or a class that is not here. */
    private fun <T> guarded(read: () -> T): T? = try { read() } catch (_: RuntimeException) { null }

    /** On any thread: nothing is asked of the other app yet. */
    @Suppress("DEPRECATION") // Asked for what it is, whatever the sender says.
    fun read(intent: Intent, resolver: ContentResolver, packages: PackageManager, own: String): SharedBox.Shared {
        fun extra(name: String) = guarded { intent.extras?.get(name) }
        val stream = extra(Intent.EXTRA_STREAM)
        val clip = guarded { intent.clipData }
        val clipped = (0 until minOf(clip?.itemCount ?: 0, MOST_READ)).mapNotNull { guarded { clip?.getItemAt(it) } }
        val uris = addresses((if (stream is List<*>) stream.take(MOST_READ) else listOfNotNull(stream)).filterIsInstance<Uri>(), clipped.mapNotNull { guarded { it.uri } }, guarded { intent.type }, extra(Intent.EXTRA_TEXT))
        val words = words(extra(Intent.EXTRA_TEXT) ?: clipped.firstNotNullOfOrNull { guarded { it.text } }, extra(Intent.EXTRA_HTML_TEXT), extra(Intent.EXTRA_SUBJECT), extra(Intent.EXTRA_TITLE))
        return SharedBox.Shared(words.text, words.html, words.title, uris.map { source(it, resolver, packages, own) }, words.isTooLong)
    }

    private fun source(uri: Uri, resolver: ContentResolver, packages: PackageManager, own: String) = object : SharedBox.Source {
        override val fallback = guarded { uri.lastPathSegment }

        override fun open(): SharedBox.Given {
            val authority = uri.authority
            val owner = authority?.let { packages.resolveContentProvider(it.substringAfterLast('@'), 0)?.packageName }
            if (!isAllowed(uri.scheme, authority, own, owner)) throw IOException("not allowed")
            val signal = CancellationSignal()
            val name = guarded {
                resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null, signal)?.use {
                    if (!it.moveToFirst()) return@use null
                    it.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { at -> at >= 0 }?.let(it::getString)
                }
            }
            val file = resolver.openAssetFileDescriptor(uri, "r", signal) ?: throw IOException("not opened")
            val stream = file.createInputStream()
            return SharedBox.Given(
                name ?: fallback, guarded { resolver.getType(uri) }, length(file.declaredLength), stream,
                check = { file.parcelFileDescriptor.takeIf { it.canDetectErrors() }?.checkError() },
                close = { try { stream.close() } finally { file.close() } },
            )
        }
    }

    private const val MOST_TEXT = 200_000
    private const val MOST_TITLE = 300
    /** Far more than an item has, so that it can be said that there were more. */
    private const val MOST_READ = 100
}
