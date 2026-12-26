package app.petalbook.android

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.Properties

/** Bytes that nobody but the app can read. An [IOException] of any of it: not now, and all is as it was. */
interface Sealed {
    /** What is there can never be read again: its key is gone or broken, or it was damaged or brought from another device. */
    class Useless : Exception()

    /** Null: nothing is there. */
    fun read(): ByteArray?

    /** It is on the disk when this returns, whole. What was there and could not be read is set aside. */
    fun write(bytes: ByteArray)

    /** Gives [take] what was set aside and can be read after all, and takes it away once that has returned. */
    fun aside(take: (ByteArray) -> Unit)

    /** Needs no key. */
    fun delete()

    /** A word beside it, which needs no key: whoever is signed in here is not any more. On the disk when it is set. */
    var left: Left?
    enum class Left { ALL, KEEPS_STORED }
}

/**
 * What the app keeps of the sign-in: Core's docs/design/milestones/native-sign-in.md §5.6. All of it is one file, so that each
 * step is there whole or not at all, whenever the app is ended.
 */
class Vault(private val file: Sealed) {
    /** Not a data class: its text would have the tokens in it. */
    class Held(
        /** The id the server has for this device. Kept after a sign-out: the server then knows the device again. */
        val device: String? = null,
        /** Whose sign-in it is or was, where the server said it. */
        val user: String? = null,
        val refresh: String? = null,
        /** Whose stored data may still be on this device although they are not signed in any more: an id, [OWN] or [UNKNOWN]. */
        val leftover: String? = null,
        /** Only there to be ended on the server: [TOKEN] or [SESSION], and what it is. */
        val revoke: List<String> = emptyList(),
        /** There is something, and it cannot be read. That may pass, so it is not the same as nothing. */
        val isLost: Boolean = false,
        /** How the server ended the sign-in that was here last. */
        val ended: Engine.End? = null,
    ) {
        fun with(device: String? = this.device, user: String? = this.user, refresh: String? = this.refresh, leftover: String? = this.leftover, revoke: List<String> = this.revoke, ended: Engine.End? = this.ended) =
            Held(device, user, refresh, leftover, revoke.distinct(), ended = ended)

        /** Nobody is signed in any more. [keep]: what the person has stored stays until somebody else signs in. */
        fun left(keep: Boolean) = with(user = null, refresh = null, ended = null, revoke = revoke + listOfNotNull(refresh?.let { TOKEN + it }),
            // Of one who left before, that is as it was.
            leftover = if (refresh == null && user == null) leftover else if (keep) both(leftover, user ?: UNKNOWN) else null)
    }

    /** What is of no use is as nothing: nobody is signed in. */
    @Synchronized fun read(): Held {
        val left = file.left ?: return stored()
        // Nobody, also while the keystore does not answer.
        return try { stored().left(left == Sealed.Left.KEEPS_STORED) } catch (_: IOException) { Held() }
    }

    private fun stored(): Held {
        val bytes = try { file.read() ?: return Held() } catch (_: Sealed.Useless) { null }
        return bytes?.let(::parsed) ?: Held(leftover = UNKNOWN, isLost = true)
    }

    private fun parsed(bytes: ByteArray): Held? {
        val all = Properties()
        try { all.load(ByteArrayInputStream(bytes)) } catch (_: IllegalArgumentException) { return null }
        fun list(name: String) = (0 until (all.getProperty(name)?.toIntOrNull() ?: 0)).mapNotNull { all.getProperty("$name.$it") }
        val ended = all.getProperty("ended")?.let { Engine.End(it, all.getProperty("copies"), list("remove")) }
        return Held(all.getProperty("device"), all.getProperty("user"), all.getProperty("refresh"), all.getProperty("leftover"), list("revoke"), ended = ended)
    }

    @Synchronized fun change(change: (Held) -> Held) {
        val before = stored()
        val left = file.left ?: return store(change(before))
        // By itself, before anything else is: an app that is ended in between must not take a new sign-in for the one that was left.
        val out = before.left(left == Sealed.Left.KEEPS_STORED)
        store(out)
        file.left = null
        store(change(out))
    }

    private fun store(new: Held) {
        val all = Properties()
        for ((name, value) in listOf("device" to new.device, "user" to new.user, "refresh" to new.refresh, "leftover" to new.leftover, "ended" to new.ended?.reason, "copies" to new.ended?.copies)) value?.let { all.setProperty(name, it) }
        for ((name, list) in listOf("revoke" to new.revoke, "remove" to new.ended?.remove.orEmpty())) {
            all.setProperty(name, list.size.toString())
            list.forEachIndexed { at, one -> all.setProperty("$name.$at", one) }
        }
        file.write(ByteArrayOutputStream().also { all.store(it, null) }.toByteArray())
    }

    /** Signed out where nothing can be read or written now. False: what was to be revoked is gone with it. */
    @Synchronized fun leave(keep: Boolean): Boolean {
        // Whoever left before that: it stays as they said.
        if (file.left != null) return true
        try { file.left = if (keep) Sealed.Left.KEEPS_STORED else Sealed.Left.ALL } catch (_: IOException) {
            file.delete()
            return false
        }
        return true
    }

    /** What could not be read as somebody signed in anew, and now can: those sign-ins are over, and the server is to hear of it. */
    @Synchronized fun recover() = file.aside { bytes ->
        val old = parsed(bytes) ?: return@aside
        change { now ->
            // Of the device that is signed in, an older token would end the one it has.
            val isSame = now.refresh != null && (old.device == now.device || old.refresh == now.refresh)
            now.with(revoke = now.revoke + old.revoke + listOfNotNull(old.refresh.takeIf { !isSame }?.let { TOKEN + it }))
        }
    }

    companion object {
        /** Who may still have something here, when [another] leaves it too. */
        fun both(one: String?, another: String?) = if (one == null || one == another) another else if (another == null) one else UNKNOWN

        const val TOKEN = "token:"
        const val SESSION = "session:"
        /** Whoever has the page's own session, until the server has said who that is. */
        const val OWN = "?own"
        /** Nobody's id: more than one, or it cannot be said any more. */
        const val UNKNOWN = "?"
    }
}
