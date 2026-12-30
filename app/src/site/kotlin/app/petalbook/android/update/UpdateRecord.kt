package app.petalbook.android.update

import app.petalbook.android.Json
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/** What the updater keeps from one start to the next, in a folder that no backup takes. */
data class UpdateRecord(
    /** Of the last list that was believed, by channel: a candidate is followed by its release, which reads the other list. */
    val serials: Map<String, Long> = emptyMap(),
    /** The last look that worked, in milliseconds since 1970. */
    val checkedAt: Long? = null,
    /** Packages that are not tried again: [Offer.id]. */
    val left: List<String> = emptyList(),
    /** Installations that did not work, by package. */
    val failures: Map<String, Int> = emptyMap(),
) {
    fun serial(channel: String) = serials[channel] ?: 0
    fun saw(channel: String, serial: Long) = copy(serials = serials + (channel to maxOf(serial, serial(channel))))
    fun leaves(offer: Offer) = copy(left = (left - offer.id + offer.id).takeLast(50), failures = failures - offer.id)
    fun failed(offer: Offer) = ((failures[offer.id] ?: 0) + 1).let { if (it >= MOST) leaves(offer) else copy(failures = failures + (offer.id to it)) }

    fun save(file: File) = write(file, Json.text(mapOf("v" to 1, "serials" to serials, "checkedAt" to checkedAt, "left" to left, "failures" to failures)))

    companion object {
        /** Installations that did not work, before a package is left out. */
        const val MOST = 3

        fun load(file: File): UpdateRecord {
            val kept = try { Json.map(file.readText()) } catch (_: IOException) { null }?.takeIf { it["v"] == 1 } ?: return UpdateRecord()
            return UpdateRecord(
                serials = (kept["serials"] as? Map<*, *>).orEmpty().entries.mapNotNull { (channel, serial) -> (channel as? String)?.let { name -> (serial as? Number)?.let { name to it.toLong() } } }.toMap(),
                checkedAt = (kept["checkedAt"] as? Number)?.toLong(),
                left = (kept["left"] as? List<*>).orEmpty().filterIsInstance<String>(),
                failures = (kept["failures"] as? Map<*, *>).orEmpty().entries.mapNotNull { (id, count) -> (id as? String)?.let { name -> (count as? Int)?.let { name to it } } }.toMap(),
            )
        }

        /** Whole, or as it was before. */
        fun write(file: File, text: String) {
            val new = File(file.path + ".new")
            FileOutputStream(new).use {
                it.write(text.encodeToByteArray())
                it.fd.sync()
            }
            if (!new.renameTo(file)) throw IOException("${file.name} cannot be put in its place")
        }
    }
}
