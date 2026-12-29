package app.petalbook.android

import android.app.Activity
import android.widget.Toast

/** What the window says while something that was shared is read, and where it could not be kept. */
class Arriving(private val activity: Activity, private val look: () -> Look) : Arrivals.Window {
    private var card: Card? = null

    override fun reading(cancel: () -> Unit): () -> Unit {
        drop()
        val new = Card(activity, look(), R.string.reading_file, true, android.R.string.cancel, act = cancel) {}
        // Not by a press beside it, as the share would have to be made again.
        new.setCanceledOnTouchOutside(false)
        new.setOnCancelListener { cancel() }
        new.show()
        card = new
        return { if (card === new) drop() }
    }

    fun drop() {
        card?.dismiss()
        card = null
    }

    override fun read(outcome: SharedBox.Outcome) {
        // What is kept, the page says; the one thing that is not in it is a text that was too long.
        if (outcome is SharedBox.Outcome.Kept && outcome.isTooLong) say(activity.words.getString(R.string.shared_text_too_long))
        if (outcome !is SharedBox.Outcome.Nothing) return
        val words = activity.words
        val name = outcome.name.orEmpty()
        say(when (outcome.why) {
            SharedBox.Why.DEVICE_FULL -> words.getString(R.string.shared_device_full)
            SharedBox.Why.OUTBOX_FULL -> words.getString(R.string.shared_outbox_full)
            SharedBox.Why.TOO_LARGE -> words.getString(R.string.shared_too_large, name, "100 MB")
            SharedBox.Why.TEXT_TOO_LONG -> words.getString(R.string.shared_text_too_long)
            SharedBox.Why.TOO_MANY -> words.resources.getQuantityString(R.plurals.shared_too_many, SharedBox.Limits().files, SharedBox.Limits().files)
            SharedBox.Why.UNREADABLE -> if (outcome.name == null) words.getString(R.string.not_read) else words.getString(R.string.shared_unreadable, name)
            SharedBox.Why.INTERRUPTED -> words.getString(R.string.shared_interrupted)
            SharedBox.Why.EMPTY -> words.getString(R.string.not_read)
        })
    }

    private fun say(said: String) = Toast.makeText(activity, said, Toast.LENGTH_LONG).show()
}
