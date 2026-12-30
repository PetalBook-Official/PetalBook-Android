package app.petalbook.android

import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.Executor

/** Where Google reaches this device: [SystemPush]. Both wait for Google. */
interface PushAddresses {
    /** The build has a project of Google's, and the phone Google's services. Else nothing is asked for, and Google is not. */
    val isPossible: Boolean
    @Throws(IOException::class) fun get(): String
    /** Nothing comes to it any more, and the next one is another. */
    @Throws(IOException::class) fun giveUp()
}

/** The notices of the account in the system's list. */
interface PushNotices {
    /** [id]: null for one without. [at]: when it was shown, in milliseconds. */
    class Shown(val tag: String, val id: String?, val at: Long)

    fun standing(): Standing
    /** Each group has its channel, by its name in the language the app has now. */
    fun name()
    fun post(one: Pushed.Notice, details: Pushed.Details?)
    fun shown(): List<Shown>
    /** All at once. Also what is left of those that a tap took away. */
    fun remove(tags: Collection<String>)
}

/** Where the keys of the sign-in lie. */
interface PushStore {
    /** Null: there are none, or they cannot be read now. */
    fun read(): PushKeys?
    @Throws(IOException::class) fun write(keys: PushKeys)
    fun destroy()
}

/**
 * The server's notices to a closed app: Core's docs/api.md, "Push", and docs/design/apps.md §7.2. It has the address and the keys of whoever is signed in, tells
 * the server of them when something changed, and says what becomes of a message. With the sign-in all of it goes, at once and without a network.
 */
class Pushing(
    private val addresses: PushAddresses,
    private val notices: PushNotices,
    private val store: PushStore,
    private val kept: Kept,
    private val people: People,
    private val server: Server,
    /** What the phone reminds of itself. Null: of nothing. */
    private val reminds: () -> Reminders.Reminds?,
    /** What it leaves to the server is another part now. */
    private val leaves: () -> Unit,
    /** One after the other. They may wait for Google and the server. */
    private val steps: Executor,
    private val now: () -> Long,
) {
    /**
     * On the disk. [of]: the device whose keys and address these are. [isStale]: the address is of somebody who has left, and Google may not know it yet.
     * [told]: a sum of what the server took last. [until]: from when on it reminds, as it took it. [isRefused]: it has no key for Google.
     */
    data class State(val of: String? = null, val isStale: Boolean = false, val told: String? = null, val until: Long? = null, val isRefused: Boolean = false)
    interface Kept { var state: State }

    /** Who is signed in to the app. */
    sealed interface Sitting {
        /** [turn]: another one with each sign-in. [user]: null until the server has said it. */
        data class Somebody(val device: String, val user: String?, val turn: Int) : Sitting
        data object Nobody : Sitting
        /** It cannot be said now, and nothing follows from that. */
        data object Unknown : Sitting
    }
    fun interface People { fun who(): Sitting }

    /** Asks in the name of [user]. Null: there was no answer. */
    fun interface Server { fun send(user: String, method: String, body: Map<String, String>?): AppServer.Answer? }

    /** The app is in front: hears that there is something new, and nothing is shown. */
    @Volatile var front: (() -> Unit)? = null

    private val lock = Any()
    /** Another one once somebody has left: what was under way for them is not kept, and not shown. */
    private var round = 0
    // On `steps`.
    private var turn: Int? = null
    /** The server has answered since the app was started. */
    private var isAnswered = false

    /** For `push.state`. */
    fun state() = if (!addresses.isPossible || kept.state.isRefused) "unavailable" else notices.standing().name.lowercase()
    val isPossible get() = addresses.isPossible

    /** What the phone need not remind of from then on, as the server does. */
    val until get() = kept.state.until

    /** Somebody may have come or gone, a network be there, notices be allowed, or the list of reminders be another one. */
    fun look() = steps.execute(::lookNow)

    /** `push.enable`, after the question. [done]: the server has answered, or cannot be asked now. */
    fun enable(done: () -> Unit) = steps.execute {
        // It may have a key by now.
        if (kept.state.isRefused) isAnswered = false
        try { lookNow() } finally { done() }
    }

    /** Whoever was signed in has left. From the moment this returns nothing of theirs is shown or can be opened. */
    fun clear() {
        synchronized(lock) {
            if (kept.state.of == null) return
            round++
            kept.state = State(isStale = true)
            store.destroy()
        }
        remove { true }
        steps.execute(::dropStale)
    }

    private fun lookNow() {
        val who = who() as? Sitting.Somebody
        // First, whoever is there: what is on its way to the address may still be the last person's.
        if (!addresses.isPossible || !dropStale() || who == null) return
        val user = who.user ?: return
        if (notices.standing() != Standing.ON) return silence(user)
        notices.name()
        if (kept.state.isRefused && isAnswered) return
        val (keys, of) = synchronized(lock) { (keysOf(who.device) ?: return) to round }
        val address = try { addresses.get() } catch (_: IOException) { return }
        val reminds = reminds()
        val body = listOfNotNull(
            "kind" to "fcm", "address" to address, "key" to PushKeys.text(keys.public), "auth" to PushKeys.text(keys.auth),
            reminds?.let { "asOf" to it.asOf }, reminds?.until?.let { "until" to java.time.Instant.ofEpochMilli(it).toString() },
        ).toMap()
        val sum = PushKeys.text(MessageDigest.getInstance("SHA-256").digest(body.toString().toByteArray()))
        if (isAnswered && sum == kept.state.told) return
        val until = reminds?.until
        // The server may take it and its answer be lost: until that is known the phone reminds of whatever either of the two may take for the other's.
        if (!change(of) { it.copy(until = if (it.until == null || until == null) null else maxOf(it.until, until)) }) return
        val answer = server.send(user, "PUT", body) ?: return
        when {
            answer.status == 204 -> change(of) { it.copy(told = sum, until = until, isRefused = false) }
            answer.status == 409 && answer.error == "provider_not_configured" -> change(of) { State(it.of, isRefused = true) }
            else -> return
        }
        isAnswered = true
    }

    /** Notices are turned off in the system. */
    private fun silence(user: String) {
        val (told, of) = synchronized(lock) { kept.state.told to round }
        if (told != null && server.send(user, "DELETE", null)?.status == 204) change(of) { it.copy(told = null, until = null) }
    }

    /** False: somebody has left meanwhile. */
    private fun change(of: Int, change: (State) -> State): Boolean {
        val isOther = synchronized(lock) {
            if (round != of) return false
            val before = kept.state
            val after = change(before)
            if (after != before) kept.state = after
            before.until != after.until
        }
        if (isOther) leaves()
        return true
    }

    private fun who(): Sitting {
        val who = people.who()
        if (who is Sitting.Nobody) clear()
        if (who is Sitting.Somebody) {
            // Also the same person anew: the server has forgotten the address with the sign-in before.
            if (kept.state.of.let { it != null && it != who.device } || turn.let { it != null && it != who.turn }) clear()
            turn = who.turn
        }
        return who
    }

    /** Under the lock. Made at the first use of a sign-in. Null: they cannot be kept. */
    private fun keysOf(device: String): PushKeys? {
        if (kept.state.of == device) store.read()?.let { return it }
        val keys = PushKeys.make()
        try { store.write(keys) } catch (_: IOException) { return null }
        kept.state = kept.state.copy(of = device)
        return keys
    }

    private fun dropStale(): Boolean {
        if (!kept.state.isStale) return true
        try { addresses.giveUp() } catch (_: IOException) { return false }
        synchronized(lock) { kept.state = kept.state.copy(isStale = false) }
        return true
    }

    // ---- What Google brings

    /** On the thread that Google's part gives. [isReminded]: a to-do is said now, by its mark. */
    fun came(data: Map<String, String>, isReminded: (isIt: (todo: String) -> Boolean) -> Unit) {
        val of = synchronized(lock) { round }
        val state = kept.state
        val who = people.who()
        if (state.of == null || state.isStale || who is Sitting.Nobody || who is Sitting.Somebody && who.device != state.of) return
        when (val it = Pushed.of(data)) {
            is Pushed.Read -> remove { shown -> shown.id in it.ids }
            is Pushed.Notice -> {
                front?.let { tell -> return tell() }
                val keys = store.read()
                if (it.group == PushGroup.REMINDERS && keys != null) isReminded { todo -> keys.mark("todo:$todo") == it.replaces }
                val details = it.details(keys)
                synchronized(lock) { if (round == of) notices.post(it, details) }
            }
        }
    }

    /** `notices.keep`. One that came a moment ago the page may not have read of yet. */
    fun keep(unread: Set<String>) = remove { it.at < now() - SETTLES && (if (it.id == null) unread.isEmpty() else it.id !in unread) }

    private fun remove(which: (PushNotices.Shown) -> Boolean) = notices.remove(notices.shown().filter(which).map { it.tag })

    private companion object {
        const val SETTLES = 60_000L
    }
}
