package app.petalbook.android

import android.app.backup.BackupAgent
import android.app.backup.BackupDataInput
import android.app.backup.BackupDataOutput
import android.os.ParcelFileDescriptor
import java.io.File

/** The phone's own backup, as `res/xml` says what is in it: the system does it all, but for when a file was changed last. */
class PagesBackup : BackupAgent() {
    override fun onRestoreFile(data: ParcelFileDescriptor, size: Long, destination: File, type: Int, mode: Long, mtime: Long) =
        super.onRestoreFile(data, size, destination, type, mode, milliseconds(mtime))

    // Of backups that are no files, which this app has none of.
    override fun onBackup(before: ParcelFileDescriptor?, data: BackupDataOutput?, after: ParcelFileDescriptor?) {}
    override fun onRestore(data: BackupDataInput?, version: Int, after: ParcelFileDescriptor?) {}

    companion object {
        /**
         * Android keeps the time in seconds and sets it as if it were milliseconds, seen on Android 17: every page would be of January 1970,
         * and the last ones not the first in the list. One that is right already, before 5138 as seconds and after March 1973 as milliseconds, stays.
         */
        fun milliseconds(time: Long) = if (time in 1 until 100_000_000_000) time * 1000 else time
    }
}
