package app.petalbook.android

import java.io.File
import java.io.IOException
import java.util.concurrent.ExecutionException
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
    /** Files of what is on this device alone. */
    private val exports: Exports,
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
    interface Kept {
        var persons: Set<String>
        /** Of whom also what is on no server was given up, as they were shown it, and could not be deleted yet. */
        var givenUp: Set<String>
    }

    /** What is kept of whoever is signed in cannot be opened before the app is updated. */
    val newer = Newer()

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
    /** Requests of the page that the engine is at. */
    private var writing = 0
    /** What they carry, in bytes. */
    private var carried = 0
    private var isMetered = false
    private val inFront = mutableSetOf<Any>()

    // On `steps` alone.
    private var turn = 0
    /** Whose files a newer version of the app made. They are not tried again: another version of the app is another process. */
    private var isNewer: String? = null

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
        if (wanted != isNewer) {
            isNewer = null
            newer.take()
        }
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
            if (wanted != null && isNewer == null) open(wanted)
        }
        for (other in kept.persons - setOfNotNull(wanted)) forget(other)
    }

    private fun forget(other: String) {
        val isGivenUp = other in kept.givenUp
        val word = tried("the copies of somebody else") { maker.forget(other, Engine.Changes.DISCARD.takeIf { isGivenUp }) }
        // Given up before a newer version of the app was there. It is not tried again: only that one could, and there they have it again.
        if (word != null && !(isGivenUp && word == Newer.WORD)) return
        kept.persons -= other
        kept.givenUp -= other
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
        if (wanted in kept.givenUp) {
            forget(wanted)
            // What they write from now on was not given up.
            kept.givenUp -= wanted
        }
        // First: what is there of them must not be forgotten when the app is ended now.
        kept.persons += wanted
        val word = tried("the engine does not open") {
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
        if (word == Newer.WORD) {
            isNewer = wanted
            newer.found()
        }
        changed()
    }

    /** The engine of the person whose the page is. At a start, and after a sign-in, it is waited for a little. */
    private fun ready(): Engine? = synchronized(lock) { waited() }

    private fun waited(): Engine? {
        val until = System.nanoTime() + patience * 1_000_000
        while (!isTold || waiting > 0) {
            val left = (until - System.nanoTime()) / 1_000_000
            if (left <= 0) break
            lock.wait(left)
        }
        return engine.takeIf { person != null && person == page }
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

    /** What the page reads. Null: there is no engine for this page. On threads of the web view. */
    fun answer(method: String, path: String, headers: Map<String, String>): Engine.Answer? = try {
        ready()?.answer(method, path, headers)
    } catch (e: Engine.Fault) {
        report("no answer", e.word)
        null
    }

    /**
     * `engine.request`: what the page writes. An answer means that it is on the disk; without one it may be or not. Nothing is written during a
     * sign-out, as it might be in no file, and be deleted.
     */
    fun write(method: String, path: String, headers: Map<String, String>, body: ByteArray, done: (Result<Engine.Answer>) -> Unit) = calls.execute {
        done(runCatching {
            val engine = synchronized(lock) {
                val engine = waited()
                if (engine == null || isLeaving || writing >= MOST_WRITING || carried + body.size > MOST_CARRIED) throw Refusal.failed()
                writing++
                carried += body.size
                engine
            }
            try { engine.answer(method, path, headers, body) } finally { synchronized(lock) { writing--; carried -= body.size; lock.notifyAll() } }
        }.recoverCatching { throw refusal(it) })
    }

    /** `copies.list`. */
    fun list(done: (Result<List<Engine.Space>>) -> Unit) = calls.execute {
        done(runCatching { (ready() ?: throw Refusal.failed()).spaces() }.recoverCatching { throw refusal(it) })
    }

    /** `copies.set`. */
    fun set(space: String, keep: Boolean, sure: Boolean, done: (Result<Unit>) -> Unit) = calls.execute {
        done(runCatching {
            val engine = ready()?.takeIf { !synchronized(lock) { isLeaving } } ?: throw Refusal.failed()
            if (keep) engine.keep(space) else engine.spaces().firstOrNull { it.space == space }?.let { engine.drop(it.id, sure) } ?: Unit
        }.recoverCatching { throw if (it is Engine.Fault && it.word == "disk_full") Refusal.diskFull() else refusal(it) })
        changed()
    }

    /** `copies.export`: done once the files are where the person chose. */
    fun export(space: String, done: (Result<Unit>) -> Unit) = calls.execute {
        done(runCatching {
            val engine = ready()?.takeIf { !synchronized(lock) { isLeaving } } ?: throw Refusal.failed()
            val copy = engine.spaces().firstOrNull { it.space == space } ?: throw Refusal.failed()
            written(engine, listOf(copy), copy.name) {}
        }.recoverCatching { throw refusal(it) })
    }

    /** Has the engine write what is only here of [copies], and the person say where it goes. [then] gets the folder, once it is saved. Throws where it is not. */
    private fun written(engine: Engine, copies: List<Engine.Space>, called: String, then: (File) -> Unit) {
        var place: File? = null
        try {
            place = exports.newOut()
            if (!place.mkdirs()) throw IOException("no folder")
            for (copy in copies) try { engine.export(copy.id, File(place, copy.id)) } catch (e: Engine.Fault) { if (e.word != "no_copy") throw e }
            when (exports.save(place, copies.associate { it.id to it.name }, called)) {
                null, FileSaver.Outcome.SAVED -> then(place)
                FileSaver.Outcome.CANCELED -> throw Refusal.canceled()
                FileSaver.Outcome.FAILED -> throw Refusal.failed()
            }
        } catch (_: IOException) {
            report("an export", "io")
            throw Refusal.failed()
        } finally { place?.let(exports::forget) }
    }

    /** Whether files wait that are nowhere else, and of nobody who is here. */
    fun isLeft(done: (Boolean) -> Unit) = calls.execute { done(exports.isWaiting) }

    /** Offers them, and deletes them here once they are saved. Null: none wait any more. */
    fun saveLeft(done: (FileSaver.Outcome?) -> Unit) = calls.execute {
        done(try { exports.saveLeft() } catch (_: IOException) { FileSaver.Outcome.FAILED })
    }

    private fun refusal(from: Throwable) = when {
        from is Refusal -> from
        from is Engine.Fault && from.word == "unsent" -> Refusal.unsent()
        from is Engine.Fault && from.word == Newer.WORD -> Refusal.newer()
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
     * The first step of a sign-out: deletes what is kept of the person, and waits until it is done, for [Engine.Changes.EXPORT] also for the person.
     * Throws a [Refusal] where it is not: then all is as it was. Who has given it up is let out whatever is wrong with the engine, but for two things. `unsent`
     * says that there is something they were not shown, and the page asks them again. What a newer version of the app made is not given up either: `newer`,
     * and only [Engine.Changes.LEAVE] lets them out. From here to [left] no engine is opened, and nothing is written.
     */
    fun leave(changes: Engine.Changes?) {
        synchronized(lock) { isLeaving = true }
        try {
            // Not on `steps`, while the person looks for a place: the page reads meanwhile. After it, for the engine that is just being opened.
            var saved: File? = null
            val engine = if (changes == Engine.Changes.EXPORT) FutureTask { mine() }.also(steps::execute).get() else null
            if (engine == null) return now { if (changes == Engine.Changes.LEAVE) leaveIt() else leaveNow(changes, null) }
            // What the page has written is in the files.
            synchronized(lock) {
                val until = System.nanoTime() + WRITES * 1_000_000
                while (writing > 0 && System.nanoTime() < until) lock.wait(100)
            }
            val copies = try { engine.spaces() } catch (e: Engine.Fault) { throw refusal(e) }
            try { written(engine, copies, "PetalBook") { saved = it; now { leaveNow(changes, saved) } } } catch (e: Engine.Fault) { throw refusal(e) }
        } catch (e: Refusal) {
            left()
            throw e
        }
    }

    private fun now(work: () -> Unit) {
        val step = FutureTask { work() }
        steps.execute(step)
        try { step.get() } catch (e: ExecutionException) { throw e.cause ?: e }
    }

    /** The sign-out is over, or came to nothing. */
    fun left() {
        synchronized(lock) { isLeaving = false }
        follow()
    }

    /** Null: it cannot be said now who is signed in. */
    private fun held() = try { people.held().takeIf { !it.isLost } } catch (_: IOException) { null }
    /** Whose the engine is counts where [held] is null. */
    private fun user(held: Vault.Held?) = if (held != null) held.user else synchronized(lock) { person }
    private fun mine() = mine(user(held()))
    private fun mine(user: String?) = synchronized(lock) { engine.takeIf { user != null && person == user } }

    /** All of theirs stays, and nothing remembers that it was to go: it is there again when they are. */
    private fun leaveIt() {
        val user = user(held()) ?: return
        mine(user)?.let {
            tried("it") { it.close() }
            gone()
        }
        kept.persons -= user
        kept.givenUp -= user
    }

    /** [saved]: the files that the person has by now. */
    private fun leaveNow(changes: Engine.Changes?, saved: File?) {
        val held = held()
        val user = user(held)
        if (user == null) {
            // Without an engine nobody knows whose that is here, nor whether it is unsent.
            if (held == null && changes?.isGivenUp != true && kept.persons.isNotEmpty()) throw Refusal.unsent()
            return
        }
        val mine = mine(user)
        val names = try { mine?.spaces().orEmpty() } catch (_: Engine.Fault) { emptyList() }.associate { it.id to it.name }
        // The engine writes by itself what it deletes: also what came since, or is of a space that is on no list.
        val rest = if (saved != null) try { exports.newLeft() } catch (_: IOException) { throw Refusal.failed() } else null
        fun ask(changes: Engine.Changes?) = tried("the engine did not sign out") { if (mine != null) mine.signOut(changes, rest) else maker.forget(user, changes) }
        var word = ask(changes.takeIf { it != Engine.Changes.EXPORT || rest != null })
        // Where it cannot send now it does not say what is here, and that may be a copy with nothing unsent in it that is held all the same.
        if (changes == Engine.Changes.SEND && word !in setOf(null, LEFT, "unsent", Newer.WORD)) word = ask(null)
        if (word == null || word == LEFT) {
            if (mine != null) gone()
            // Else still remembered, so that the rest goes with the next look at who is there.
            if (word == null) {
                kept.persons -= user
                // Those files are gone: should the person stay after all, they get new ones.
                isNewer = null
            }
            if (rest != null) {
                exports.drop(rest, saved!!)
                exports.keepLeft(rest, names)
            }
            return
        }
        rest?.let(exports::forget)
        if (word == Newer.WORD) throw Refusal.newer()
        if (changes?.isGivenUp == true && word != "unsent") {
            if (mine != null) {
                tried("it") { mine.close() }
                gone()
                // Perhaps it goes without that engine. This the app tries by itself, so never as [Engine.Changes.EVERYTHING].
                when (tried("nor without an engine") { maker.forget(user, Engine.Changes.DISCARD) }) {
                    null -> { kept.persons -= user; return }
                    // [left] opens an engine again.
                    "unsent" -> throw Refusal.unsent()
                    Newer.WORD -> throw Refusal.newer()
                }
            }
            kept.persons += user
            kept.givenUp += user
            return
        }
        val isUnsent = word == "unsent" || try { mine?.spaces()?.any { it.isUnsent } == true } catch (_: Engine.Fault) { true }
        throw if (isUnsent) Refusal.unsent() else Refusal.failed()
    }

    companion object {
        private const val TOGETHER = 100L
        /** At once. The page waits for each of its writes, so there are never so many. */
        const val MOST_WRITING = 32
        const val MOST_CARRIED = 2 * Call.MOST_WRITTEN
        /** How long an export waits for what the page has written before it, in milliseconds. The page itself gives up after as long. */
        private const val WRITES = 30_000L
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
