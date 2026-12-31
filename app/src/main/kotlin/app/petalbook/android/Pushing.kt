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
    /** Says under which tags it has put something up. */
    fun post(one: Pushed.Notice, details: Pushed.Details?): Collection<String>
    fun shown(): List<Shown>
    /** All at once, also what is not in the list yet, and what is left of those that a tap took away. */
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
    /** On [steps], after so many milliseconds. */
    private val after: (Long, () -> Unit) -> Unit,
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

    /** The account's page is in front: hears that there is something new, and nothing is shown. */
    @Volatile var front: (() -> Unit)? = null

    private val lock = Any()
    /** Another one once somebody has left: what was under way for them is not kept, and not shown. */
    private var round = 0
    // On `steps`.
    private var turn: Int? = null
    /** The server has answered what it was asked last, since the app was started. While it has not, it may hold what it was told or what it had before. */
    private var isAnswered = false
    /** What Google said last. It is asked again only when it says that there is another one, or after a day. */
    private var address: String? = null
    /** When it was asked last, whatever came of it. */
    private var askedAt: Long? = null
    /** What it last said by itself that was not [address]. Said once more it is nothing new. */
    private var heard: String? = null
    private var isOther = false
    private var isWaiting = false
    /** Under the lock: all that was put up since the app was started. Android may not list the last of it yet. */
    private val posted = mutableSetOf<String>()

    /** For `push.state`. */
    fun state() = if (!addresses.isPossible || kept.state.isRefused) "unavailable" else notices.standing().name.lowercase()
    val isPossible get() = addresses.isPossible

    /** What the phone need not remind of from then on, as the server does. */
    val until get() = kept.state.until?.takeIf { addresses.isPossible }

    /** Somebody may have come or gone, a network be there, notices be allowed, or the list of reminders be another one. */
    fun look() = steps.execute(::lookNow)

    /** Google says [id] by itself. It does so also as an answer to being asked, with the one it had: that must not be a reason to ask again. */
    fun registered(id: String) = steps.execute {
        if (id == address || id == heard) return@execute
        heard = id
        isOther = true
        lookNow()
    }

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
        sweep()
        steps.execute { dropStale() }
    }

    private fun lookNow() {
        val who = who() as? Sitting.Somebody
        // First, whoever is there: what is on its way to the address may still be the last person's.
        if (!dropStale()) return
        if (!addresses.isPossible) {
            // Nothing comes any more, and the server is told anew once it does.
            change(synchronized(lock) { round }) { it.copy(told = null, until = null) }
            return
        }
        if (who == null) return
        val reminds = reminds()
        val until = reminds?.until
        // The server may take it and its answer be lost, or never hear of it: until that is known the phone reminds of whatever either of the two may take for the other's.
        val of = synchronized(lock) { round }
        if (!change(of) { it.copy(until = if (it.until == null || until == null) null else maxOf(it.until, until)) }) return
        val user = who.user ?: return
        if (notices.standing() != Standing.ON) return silence(user)
        notices.name()
        if (kept.state.isRefused && isAnswered) return
        val keys = synchronized(lock) { if (round == of) keysOf(who.device) else null } ?: return
        val address = addressNow() ?: return
        val body = listOfNotNull(
            "kind" to "fcm", "address" to address, "key" to PushKeys.text(keys.public), "auth" to PushKeys.text(keys.auth),
            reminds?.let { "asOf" to it.asOf }, reminds?.until?.let { "until" to java.time.Instant.ofEpochMilli(it).toString() },
        ).toMap()
        val sum = PushKeys.text(MessageDigest.getInstance("SHA-256").digest(body.toString().toByteArray()))
        if (isAnswered && sum == kept.state.told && until == kept.state.until) return
        isAnswered = false
        val answer = server.send(user, "PUT", body) ?: return
        when {
            answer.status == 204 -> change(of) { it.copy(told = sum, until = until, isRefused = false) }
            answer.status == 409 && answer.error == "provider_not_configured" -> change(of) { State(it.of, isRefused = true) }
            else -> return
        }
        isAnswered = true
    }

    /** The one there is, or Google's answer. Null: there is none now, and it is tried again. However often it is wanted, a minute lies between two questions. */
    private fun addressNow(): String? {
        val since = askedAt?.let { now() - it }
        if (address != null && !isOther && since != null && since in 0 until DAY) return address
        if (since != null && since in 0 until PAUSE) {
            if (!isWaiting) after(PAUSE - since) {
                isWaiting = false
                lookNow()
            }
            isWaiting = true
            return address
        }
        askedAt = now()
        return try {
            addresses.get().also {
                address = it
                isOther = false
            }
        } catch (_: IOException) { address }
    }

    /** Notices are turned off in the system. */
    private fun silence(user: String) {
        val (told, of) = synchronized(lock) { kept.state.told to round }
        if (told == null) return
        isAnswered = false
        if (server.send(user, "DELETE", null)?.status == 204) change(of) { it.copy(told = null, until = null) }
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
        // The app may have been ended in the middle of a sign-out.
        synchronized(lock) { store.destroy() }
        sweep()
        if (!addresses.isPossible) return false
        try { addresses.giveUp() } catch (_: IOException) { return false }
        // The next one is another, and nobody waits for it.
        address = null
        askedAt = null
        heard = null
        isOther = false
        sweep()
        synchronized(lock) {
            posted.clear()
            kept.state = kept.state.copy(isStale = false)
        }
        return true
    }

    /** All of them go, also one of a moment ago that Android does not list yet. */
    private fun sweep() = notices.remove(notices.shown().map { it.tag } + synchronized(lock) { posted.toList() })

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
                synchronized(lock) { if (round == of) posted += notices.post(it, details) }
            }
        }
    }

    /** `notices.keep`. One that came a moment ago the page may not have read of yet. */
    fun keep(unread: Set<String>) = remove { it.at < now() - SETTLES && (if (it.id == null) unread.isEmpty() else it.id !in unread) }

    private fun remove(which: (PushNotices.Shown) -> Boolean) = notices.remove(notices.shown().filter(which).map { it.tag })

    private companion object {
        const val SETTLES = 60_000L
        const val PAUSE = 60_000L
        const val DAY = 24 * 60 * PAUSE
    }
}
