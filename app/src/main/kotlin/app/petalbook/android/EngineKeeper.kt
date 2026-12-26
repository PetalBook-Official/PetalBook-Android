package app.petalbook.android

import java.io.IOException
import java.util.concurrent.Executor
import java.util.concurrent.FutureTask
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Has the engine of whoever is signed in to the app, one at a time, and of nobody else: the page gets answers only from the engine of
 * the person whose page it is. It is told of every sign-in and of the end of one, and then deletes what is here of anybody else.
 */
class EngineKeeper(
    private val maker: Engine.Maker,
    private val people: People,
    private val kept: Kept,
    /** One after the other: opening, closing, and whose it is. */
    private val steps: Executor,
    /** What may wait for the server. */
    private val calls: Executor,
    /** The one thread that asks the server for tokens. It never waits for the engine. */
    private val asks: Executor,
    private val after: (milliseconds: Long, work: () -> Unit) -> Unit,
    /** For the system's log: a word, never what it is about. */
    private val report: (what: String, word: String) -> Unit,
    private val patience: Long = 10_000,
) {
    /** Who is signed in: [AppSignIn]. */
    interface People {
        /** Throws where it cannot be said now. */
        fun held(): Vault.Held
        val turn: Int
        /** Asks the server. [refused]: one that it did not take. */
        fun token(person: String, refused: String?): Engine.Token
    }

    /** Whose copies there may be on this device, by their ids. On the disk when it is set. */
    interface Kept { var persons: Set<String> }

    /** To the page: `copies.changed`. */
    @Volatile var hearer: ((space: String, state: String) -> Unit)? = null

    private val lock = Object()
    // All of these under the lock.
    private var engine: Engine? = null
    private var person: String? = null
    /** Whose the page is: null while nobody is signed in to the app, or it cannot be said. */
    private var page: String? = null
    private var isTold = false
    private var waiting = 0
    private var isLeaving = false
    private var isMetered = false
    private val inFront = mutableSetOf<Any>()

    // On `steps` alone.
    private var turn = 0

    // ---- Whose it is

    /** Whoever is there may be another one now. Called in order, and waits for nothing. */
    fun isThere(who: Who?) {
        synchronized(lock) {
            page = who?.takeIf { it.key != Who.OWN && it.key != Who.NOBODY }?.user
            isTold = true
        }
        follow()
    }

    private fun follow() {
        synchronized(lock) { waiting++ }
        steps.execute {
            try { followNow() } finally { synchronized(lock) { waiting--; lock.notifyAll() } }
        }
    }

    private fun followNow() {
        if (synchronized(lock) { isLeaving }) return
        val now = people.turn
        val held = try { people.held() } catch (_: IOException) { return }
        // Who that is the server has not said yet, or it cannot be read: nothing is concluded from that.
        if (held.isLost || held.refresh != null && held.user == null) return
        val wanted = held.user
        val (old, whose) = synchronized(lock) { engine to person }
        if (old != null && whose == wanted) {
            if (turn != now && held.refresh != null) old.signedInAgain()
            turn = now
        } else {
            if (old != null) {
                gone()
                // What the server does not have stays, unseen, until that person is here again.
                when (tried("the engine of the person before") { old.signOut(null) }) {
                    null -> kept.persons -= whose!!
                    LEFT -> {}
                    else -> tried("it") { old.close() }
                }
            }
            turn = now
            if (wanted != null) open(wanted)
        }
        for (other in kept.persons - setOfNotNull(wanted)) if (tried("the copies of somebody else") { maker.forget(other, null) } == null) kept.persons -= other
    }

    /** Null: it went well. Else the word for it. */
    private fun tried(what: String, work: () -> Unit): String? = try { work(); null } catch (e: Engine.Fault) {
        report(what, e.word)
        e.word
    }

    private fun gone() = synchronized(lock) {
        engine = null
        person = null
        told = emptyList()
    }

    private fun open(wanted: String) {
        // First: what is there of them must not be forgotten when the app is ended now.
        kept.persons += wanted
        tried("the engine does not open") {
            var given: String? = null
            val new = maker.open(wanted, synchronized(lock) { isMetered }, { isFresh ->
                val answer = FutureTask { people.token(wanted, given.takeIf { isFresh }) }
                asks.execute(answer)
                answer.get().also { if (it is Engine.Token.Is) given = it.token }
            }, ::changed)
            synchronized(lock) {
                engine = new
                person = wanted
                // It may have changed while the engine opened.
                new.metered(isMetered)
                if (inFront.isEmpty()) new.inBackground()
            }
        }
        changed()
    }

    /** The engine of the person whose the page is. At a start, and after a sign-in, it is waited for a little. */
    private fun ready(): Engine? = synchronized(lock) {
        val until = System.nanoTime() + patience * 1_000_000
        while (!isTold || waiting > 0) {
            val left = (until - System.nanoTime()) / 1_000_000
            if (left <= 0) break
            lock.wait(left)
        }
        engine.takeIf { person != null && person == page && !isLeaving }
    }

    // ---- The app's life, and the network's

    /** [window]: which one it is; one may come before the other has gone. */
    fun seen(window: Any, isSeen: Boolean) = synchronized(lock) {
        val was = inFront.isNotEmpty()
        if (isSeen) inFront += window else inFront -= window
        val now = inFront.isNotEmpty()
        // At once: Android stops the app soon after it was left.
        if (was != now) engine?.run { if (now) inFront() else inBackground() }
    }

    fun metered(on: Boolean) = synchronized(lock) {
        isMetered = on
        engine?.metered(on)
    }

    fun networkBack() = synchronized(lock) { engine?.networkBack() }

    // ---- What the page asks for

    /** Null: there is no engine for this page. On threads of the web view. */
    fun answer(method: String, path: String, headers: Map<String, String>): Engine.Answer? = try {
        ready()?.answer(method, path, headers)
    } catch (e: Engine.Fault) {
        report("no answer", e.word)
        null
    }

    /** `copies.list`. */
    fun list(done: (Result<List<Engine.Space>>) -> Unit) = calls.execute {
        done(runCatching { (ready() ?: throw Refusal.failed()).spaces() }.recoverCatching { throw refusal(it) })
    }

    /** `copies.set`. */
    fun set(space: String, keep: Boolean, sure: Boolean, done: (Result<Unit>) -> Unit) = calls.execute {
        done(runCatching {
            val engine = ready() ?: throw Refusal.failed()
            if (keep) engine.keep(space) else engine.spaces().firstOrNull { it.space == space }?.let { engine.drop(it.id, sure) } ?: Unit
        }.recoverCatching { throw refusal(it) })
        changed()
    }

    private fun refusal(from: Throwable) = when {
        from is Refusal -> from
        from is Engine.Fault && from.word == "unsent" -> Refusal.unsent()
        else -> Refusal.failed().also { if (from is Engine.Fault) report("a call of the page's", from.word) else throw from }
    }

    // ---- What changed

    private var told = emptyList<Engine.Space>()
    private val isToTell = AtomicBoolean()

    /** On threads of the engine's, which may hold what a call under the lock waits for: so never the lock here. */
    private fun changed() {
        if (isToTell.getAndSet(true)) return
        // Several changes at once are one.
        after(TOGETHER) { calls.execute(::tell) }
    }

    private fun tell() {
        isToTell.set(false)
        val news = synchronized(lock) {
            val now = try { engine?.takeIf { person == page }?.spaces() } catch (_: Engine.Fault) { null } ?: return
            val before = told
            told = now
            now.filter { it !in before }.map { it.space to it.state } + before.filter { old -> now.none { it.id == old.id } }.map { it.space to REMOVED }
        }
        for ((space, state) in news) hearer?.invoke(space, state)
    }

    // ---- Signing out

    /**
     * The first step of a sign-out: deletes what is kept of the person, and waits until it is done. Throws a [Refusal] where something
     * is left that the server does not have and the person has not given up: then all is as it was. From here to [left] no
     * engine is opened, and the page gets nothing.
     */
    fun leave(changes: Engine.Changes?) {
        synchronized(lock) { isLeaving = true }
        val step = FutureTask { leaveNow(changes) }
        steps.execute(step)
        if (step.get()) return
        left()
        throw Refusal.unsent()
    }

    /** The sign-out is over, or came to nothing. */
    fun left() {
        synchronized(lock) { isLeaving = false }
        follow()
    }

    /** False: something here is on no server, or is held for another reason. */
    private fun leaveNow(changes: Engine.Changes?): Boolean {
        val user = try { people.held().user } catch (_: IOException) { null } ?: return true
        val mine = synchronized(lock) { engine.takeIf { person == user } }
        fun ask(changes: Engine.Changes?) = tried("the engine did not sign out") { if (mine != null) mine.signOut(changes) else maker.forget(user, changes) }
        var word = ask(changes)
        // Where it cannot send now it does not say what is here, and that may be a copy with nothing unsent in it that is held all the same.
        if (changes == Engine.Changes.SEND && word !in setOf(null, LEFT, "unsent")) word = ask(null)
        if (word == null || word == LEFT) {
            if (mine != null) gone()
            // Else still remembered, so that the rest goes with the next look at who is there.
            if (word == null) kept.persons -= user
            return true
        }
        val isUnsent = word == "unsent" || try { mine?.spaces()?.any { it.unsent > 0 } == true } catch (_: Engine.Fault) { false }
        // Whatever else is wrong with the engine must not hold a person who wants to leave: what is here goes when it can.
        return changes == Engine.Changes.DISCARD || !isUnsent
    }

    companion object {
        private const val TOGETHER = 100L
        /** Of a copy that is not there any more. */
        private const val REMOVED = "removed"
        /** The account is gone from this device, but for files that could not be deleted yet. */
        private const val LEFT = "left"
    }
}

/** What the system says of the network, as the engine wants to hear it: what it costs, and then that it is back. */
class NetworkWatch(private val metered: (Boolean) -> Unit, private val back: () -> Unit) {
    private var current: Any? = null
    private var isNew = false
    private var wasGood = false

    @Synchronized fun available(network: Any) {
        current = network
        isNew = true
        wasGood = false
    }

    /** Follows each [available] at once. [isGood]: the system has reached the internet by it, which is not so before a sign-in to a hotel's. */
    @Synchronized fun says(network: Any, isMetered: Boolean, isGood: Boolean) {
        if (network != current) return
        metered(isMetered)
        if (isNew || isGood && !wasGood) back()
        isNew = false
        wasGood = isGood
    }

    @Synchronized fun lost(network: Any) { if (network == current) current = null }
}
