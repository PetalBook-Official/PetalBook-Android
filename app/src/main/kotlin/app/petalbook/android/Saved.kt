package app.petalbook.android

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import java.io.FileOutputStream
import java.io.IOException

/** The phone has no room for it. */
class NoSpace : IOException() {
    companion object {
        fun isIn(e: Exception) = (e as? ErrnoException ?: e.cause as? ErrnoException)?.errno.let { it == OsConstants.ENOSPC || it == OsConstants.EDQUOT }
    }
}

/**
 * A new file in the phone's Downloads. Until it is [publish]ed the system keeps it from every other app, and shows it nowhere:
 * half of a file is never seen as a whole one. Needs no permission.
 */
class Saved private constructor(private val resolver: ContentResolver, val uri: Uri) {
    private val file: ParcelFileDescriptor = resolver.openFileDescriptor(uri, "w") ?: throw IOException("not opened")
    private val out = FileOutputStream(file.fileDescriptor)

    fun write(bytes: ByteArray, count: Int = bytes.size) = room { out.write(bytes, 0, count) }

    /** All of it is on the disk when this returns. */
    fun settle() = room { Os.fsync(file.fileDescriptor) }

    /** Shows it. The name it has now, which is another one where there was such a file already. */
    fun publish(): String? {
        file.close()
        if (resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null) != 1) throw IOException("not published")
        return name(resolver, uri)
    }

    /** Takes it away again. */
    fun drop() {
        try { file.close() } catch (_: IOException) {}
        delete(resolver, uri)
    }

    private fun room(act: () -> Unit) = try { act() } catch (e: Exception) {
        throw if (NoSpace.isIn(e)) NoSpace() else IOException("not written", e)
    }

    companion object {
        private val all = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

        fun make(resolver: ContentResolver, name: String, type: String): Saved {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, type)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            // The system refuses with one of several exceptions, by its version.
            val uri = try { resolver.insert(all, values) } catch (e: RuntimeException) { throw IOException("not made", e) } ?: throw IOException("not made")
            return try { Saved(resolver, uri) } catch (e: Exception) {
                delete(resolver, uri)
                throw e as? IOException ?: IOException("not opened", e)
            }
        }

        fun delete(resolver: ContentResolver, uri: Uri) {
            try { resolver.delete(uri, null, null) } catch (_: RuntimeException) {}
        }

        /** Null: it is not there any more, or not whole. */
        fun name(resolver: ContentResolver, uri: Uri): String? = try {
            resolver.query(uri, arrayOf(MediaStore.Downloads.DISPLAY_NAME, MediaStore.Downloads.IS_PENDING), null, null, null)?.use { if (it.moveToFirst() && it.getInt(1) == 0) it.getString(0) else null }
        } catch (_: RuntimeException) { null }

        /** Takes away what the app was ended in the middle of. An app sees only its own here. */
        fun dropUnfinished(resolver: ContentResolver, own: String) {
            val query = Bundle().apply {
                putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_ONLY)
                putString(ContentResolver.QUERY_ARG_SQL_SELECTION, "${MediaStore.Downloads.OWNER_PACKAGE_NAME} = ?")
                putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, arrayOf(own))
            }
            try {
                resolver.query(all, arrayOf(MediaStore.Downloads._ID), query, null)?.use { while (it.moveToNext()) delete(resolver, ContentUris.withAppendedId(all, it.getLong(0))) }
            } catch (_: RuntimeException) {}
        }
    }
}
