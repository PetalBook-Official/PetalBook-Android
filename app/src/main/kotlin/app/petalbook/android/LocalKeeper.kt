package app.petalbook.android

import java.util.concurrent.ExecutionException
import java.util.concurrent.Executor
import java.util.concurrent.FutureTask

/** Core's engine for the pages of this device that no account has. It knows of no server and of nobody who is signed in. */
interface LocalEngine {
    /** As [Engine.answer]. */
    fun answer(method: String, path: String, headers: Map<String, String>, body: ByteArray? = null): Engine.Answer
    /** Writes what is typed to the pages' files, and waits until that is done. */
    fun pause()
    fun resume()

    interface Maker {
        /** Whether there are such pages here already. Asks the disk, and makes nothing. */
        val isUsed: Boolean
        fun open(): LocalEngine
    }
}

/**
 * Has the engine of the local place, from the first time it is asked for until the app ends. Nothing that becomes of an account reaches it.
 * It is paused while the app is not in front, whichever place is shown: so a backup finds the latest text in the files.
 */
class LocalKeeper(
    private val maker: LocalEngine.Maker,
    /** One after the other: opening and pausing. */
    private val steps: Executor,
    private val calls: Executor,
    /** For the system's log: a word, never what it is about. */
    private val report: (what: String, word: String) -> Unit,
) {
    private val lock = Object()
    // All of these under the lock.
    private var engine: LocalEngine? = null
    private val inFront = mutableSetOf<Any>()
    private val load = Load()

    val isUsed get() = maker.isUsed

    /** The pages of this device cannot be opened before the app is updated: for their own page, as at a start. An account's page that asks for them with [open] is answered, and says it itself. */
    val newer = Newer()
    /** They are not tried again: another version of the app is another process. */
    @Volatile var isNewer = false
        private set

    /** Makes the pages of this device where there are none yet. */
    fun open(done: (Result<Unit>) -> Unit) = steps.execute { done(runCatching { opened() }.map {}) }

    // On `steps`. One that did not open is tried again the next time.
    private fun opened(): LocalEngine = synchronized(lock) { engine } ?: try {
        if (isNewer) throw Engine.Fault(Newer.WORD)
        maker.open().also { synchronized(lock) { engine = it } }
    } catch (e: Engine.Fault) {
        if (!isNewer) report("the pages of this device do not open", e.word)
        isNewer = e.word == Newer.WORD
        throw e
    }

    /** [opened], for a page of this device, which cannot say it. */
    private fun asked() = try { opened() } catch (e: Engine.Fault) {
        if (isNewer) newer.found()
        throw e
    }

    private fun <T> step(work: () -> T): T {
        val step = FutureTask(work)
        steps.execute(step)
        return try { step.get() } catch (e: ExecutionException) { throw e.cause ?: e }
    }

    /** [ofAccount]: the page of the account's place asks. It gets nothing before the person has used the other one, and then what was typed there last too. */
    private fun ready(ofAccount: Boolean): LocalEngine? {
        if (!ofAccount) return synchronized(lock) { engine } ?: step(::asked)
        // After what folds, if that is under way.
        return step {
            if (!maker.isUsed) null else synchronized(lock) { engine } ?: opened().also { foldNow() }
        }
    }

    /** What was typed goes to the pages: before the account's page reads them. */
    fun fold() = steps.execute(::foldNow)

    private fun foldNow() {
        val engine = synchronized(lock) { engine } ?: return
        try { engine.pause() } catch (e: Engine.Fault) { report("not all that was typed is in the pages", e.word) }
        // Also where the app came to the front meanwhile.
        if (synchronized(lock) { inFront.isNotEmpty() }) engine.resume()
    }

    /** [window]: which one it is; one may come before the other has gone. */
    fun seen(window: Any, isSeen: Boolean) {
        val engine = synchronized(lock) {
            val was = inFront.isNotEmpty()
            if (isSeen) inFront += window else inFront -= window
            engine.takeIf { was != inFront.isNotEmpty() }
        } ?: return
        if (isSeen) engine.resume() else steps.execute { if (synchronized(lock) { inFront.isEmpty() }) foldNow() }
    }

    /** What a page reads. Null: it does not open, or there is nothing for an account's page yet. On threads of the web view. */
    fun answer(method: String, path: String, headers: Map<String, String>, ofAccount: Boolean): Engine.Answer? = try {
        ready(ofAccount)?.answer(method, path, headers)
    } catch (e: Engine.Fault) {
        report("no answer", e.word)
        null
    }

    /** `engine.request`. An answer means that it is on the disk; without one it may be or not. */
    fun write(method: String, path: String, headers: Map<String, String>, body: ByteArray, ofAccount: Boolean, done: (Result<Engine.Answer>) -> Unit) = calls.execute {
        done(runCatching {
            val engine = try { ready(ofAccount) } catch (_: Engine.Fault) { null } ?: throw Refusal.failed()
            if (!synchronized(lock) { load.takes(body.size) }) throw Refusal.failed()
            try { engine.answer(method, path, headers, body) } catch (e: Engine.Fault) {
                report("a call of the page's", e.word)
                throw Refusal.failed()
            } finally { synchronized(lock) { load.gives(body.size) } }
        })
    }

    /** What the engine is at of the page's requests: so many, and so much of what they carry. */
    private class Load {
        private var count = 0
        private var bytes = 0
        fun takes(size: Int): Boolean {
            if (count >= EngineKeeper.MOST_WRITING || bytes + size > EngineKeeper.MOST_CARRIED) return false
            count++
            bytes += size
            return true
        }
        fun gives(size: Int) {
            count--
            bytes -= size
        }
    }
}
