package app.petalbook.android.update

import java.io.File
import java.io.IOException
import java.util.concurrent.Executor

/** Looks for a version, fetches it, and has it ready to be installed: docs/updates.md. It knows nothing of Android. */
class Updates(
    private val folder: File, private val running: PackageSays, private val version: String, private val keys: List<ByteArray>, private val channel: String,
    private val device: Device, private val fetch: UpdateFetch,
    /** One thread each: the list is looked at while a package comes. */
    private val looks: Executor, private val loads: Executor,
) {
    interface Device {
        val system: Int
        val abis: List<String>
        fun isMetered(): Boolean
        /** What a package says of itself. Null: it cannot be read. */
        fun read(file: File): PackageSays?
        /** The clock on the wall. */
        fun now(): Long
        /** A clock that nobody can set, and that goes on while the device sleeps. */
        fun elapsed(): Long
        /** The state is another one. On any thread. */
        fun changed()
        fun log(what: String)
    }

    enum class Step { NONE, CHECKING, AVAILABLE, DOWNLOADING, READY }
    enum class Problem { OFFLINE, REFUSED, SPACE, FAILED }

    /** Core's docs/design/apps.md §7.9. */
    data class State(val step: Step, val version: String, val next: String?, val progress: Double?, val checkedAt: Long?, val problem: Problem?, val isMetered: Boolean) {
        fun toMap(): Map<String, Any?> = mapOf(
            "mode" to "self", "step" to step.name.lowercase(), "version" to version, "next" to next, "progress" to progress, "checkedAt" to checkedAt,
            "problem" to problem?.name?.lowercase(), "metered" to isMetered, "returnedFrom" to null,
        )
    }

    private class Getting(val offer: Offer, /** The person wants it over any connection. */ @Volatile var isAsked: Boolean) {
        val stop = Stop()
        @Volatile var isTooDear = false
    }

    private var record = UpdateRecord()
    private var list: UpdateList? = null
    private var offer: Offer? = null
    private var ready: Offer? = null
    private var getting: Getting? = null
    private var isLooking = false
    /** Who waits for the look that is queued or under way. Null: there is none. */
    private var asking: MutableList<() -> Unit>? = null
    /** Who waits for what is on the disk. Null: it was read. */
    private var reading: MutableList<() -> Unit>? = mutableListOf()
    private var waitsForAsk = false
    private var progress = 0.0
    private var problem: Problem? = null
    private var failures = 0
    private var packageFailures = 0
    private var next = 0L
    private var said: State? = null

    val state @Synchronized get() = State(step, version, listOfNotNull(ready, offer).firstOrNull()?.version?.takeIf { step >= Step.AVAILABLE }, progress.takeIf { step == Step.DOWNLOADING }, record.checkedAt, problem, waitsForAsk && step == Step.AVAILABLE)
    private val step get() = when {
        ready != null -> Step.READY
        getting != null -> Step.DOWNLOADING
        isLooking -> Step.CHECKING
        waitsForAsk -> Step.AVAILABLE
        else -> Step.NONE
    }

    private val listFile = File(folder, "list.json")
    private val recordFile = File(folder, "state.json")
    private fun fileOf(offer: Offer) = File(folder, "${offer.code}.apk")

    /** What there is from before, first of all. A package that was there whole is ready again, also without a network. */
    fun starts() {
        synchronized(this) { next = device.elapsed() + FIRST }
        looks.execute {
            try { reads() } finally { synchronized(this) { reading.also { reading = null } }?.forEach { it() } }
        }
    }

    private fun reads() {
        folder.mkdirs()
        val kept = UpdateRecord.load(recordFile)
        // Of another key or channel, or none yet: the next look brings one.
        val before = try { UpdateList.read(listFile.readText(), keys, channel) } catch (_: Refused) { null } catch (_: IOException) { null }
        // One of the two may have been lost.
        synchronized(this) {
            record = kept.saw(channel, before?.serial ?: 0)
            list = before
        }
        val there = choose()
        tidy(there)
        if (there != null && isGood(there)) synchronized(this) {
            offer = there
            ready = there
        }
        tell()
    }

    /** In milliseconds: how long until the next look is due. */
    @Synchronized fun due() = maxOf(0, next - device.elapsed())

    /** Once it is known what is there from before. */
    fun known(then: () -> Unit) {
        synchronized(this) { reading?.add(then) } ?: then()
    }

    /** Looks now, once however often it is asked meanwhile: a connection may hang. [then]: once it is known whether there is one, not when it is there. */
    fun look(then: () -> Unit = {}) {
        synchronized(this) {
            asking?.let {
                it += then
                return
            }
            asking = mutableListOf(then)
        }
        looks.execute {
            try { lookNow() } finally { synchronized(this) { asking.also { asking = null } }?.forEach { it() } }
        }
    }

    /** The app is in front again: a connection that costs nothing may be there by now. */
    fun seen() = looks.execute {
        val waiting = synchronized(this) { offer?.takeIf { waitsForAsk && getting == null && ready == null } }
        if (waiting != null && !device.isMetered()) get(waiting, isAsked = false)
    }

    /** The person asks for it, whatever the connection costs. */
    fun download() {
        val wanted = synchronized(this) {
            getting?.isAsked = true
            offer?.takeIf { getting == null && ready == null }
        }
        if (wanted != null) get(wanted, isAsked = true)
    }

    private fun choose() = synchronized(this) { list?.choose(running.code, device.system, device.abis, record.left) }

    private fun lookNow() {
        synchronized(this) { isLooking = true }
        tell()
        try {
            val text = fetch.list(Stop())
            val new = UpdateList.read(text, keys, channel)
            if (new.serial < synchronized(this) { record.serial(channel) }) throw Refused("the list is older than one seen before")
            UpdateRecord.write(listFile, text)
            synchronized(this) {
                list = new
                record = record.saw(channel, new.serial).copy(checkedAt = device.now())
                failures = 0
                problem = null
            }
            save()
        } catch (e: Exception) {
            synchronized(this) {
                isLooking = false
                failures++
                wrong(e)
                again()
            }
            return tell()
        }
        val found = choose()
        val isNew = synchronized(this) {
            isLooking = false
            if (found?.id != offer?.id) packageFailures = 0
            offer = found
            // It was taken out, or there is a newer one.
            getting?.takeIf { it.offer.id != found?.id }?.let {
                it.stop.stop()
                getting = null
            }
            // The one that is ready stays until a newer one is fetched, if the list still has it.
            if (ready != null && list?.offers?.none { it.id == ready?.id } == true) ready = null
            if (found == null || found.id == ready?.id) waitsForAsk = false
            again()
            found != null && found.id != ready?.id && getting == null
        }
        if (!isNew || found == null) {
            if (synchronized(this) { getting == null }) loads.execute { tidy(synchronized(this) { ready ?: offer }) }
            return tell()
        }
        if (device.isMetered() && !UpdateFetch.isWhole(fileOf(found), found)) {
            synchronized(this) { waitsForAsk = true }
            return tell()
        }
        get(found, isAsked = false)
    }

    private fun get(offer: Offer, isAsked: Boolean) {
        val new = Getting(offer, isAsked)
        synchronized(this) {
            if (getting?.offer?.id == offer.id) return
            getting?.stop?.stop()
            getting = new
            waitsForAsk = false
            progress = 0.0
        }
        tell()
        loads.execute { getNow(new) }
    }

    private fun getNow(new: Getting) {
        // The list offers something else by now.
        if (new.stop.isStopped) return
        try {
            // One package at most: the one before goes first.
            synchronized(this) { if (ready?.id != new.offer.id) ready = null }
            tidy(new.offer)
            var asked = 0L
            fetch.bring(new.offer, fileOf(new.offer), new.stop) { got ->
                advance(got.toDouble() / new.offer.size)
                if (!new.isAsked && got - asked >= PIECE) {
                    asked = got
                    if (device.isMetered()) {
                        new.isTooDear = true
                        new.stop.stop()
                    }
                }
            }
            check(new.offer)
            synchronized(this) {
                if (getting !== new) return
                getting = null
                ready = new.offer
                packageFailures = 0
                problem = null
            }
        } catch (e: Exception) {
            synchronized(this) {
                if (getting !== new) return
                getting = null
                if (new.isTooDear) waitsForAsk = true else {
                    // A version that is known stays offered, also where a press is needed for it.
                    waitsForAsk = new.isAsked && e is Offline
                    packageFailures++
                    wrong(e)
                }
                again()
            }
        }
        tell()
    }

    /** Whether the whole package is the app's own. One that is not is deleted, and never fetched again. */
    private fun check(offer: Offer) {
        try {
            (device.read(fileOf(offer)) ?: throw Refused("the package cannot be read")).check(running, offer)
        } catch (e: Refused) {
            fileOf(offer).delete()
            synchronized(this) { record = record.leaves(offer) }
            save()
            throw e
        }
    }

    private fun isGood(offer: Offer) = UpdateFetch.isWhole(fileOf(offer), offer) && try {
        check(offer)
        true
    } catch (_: Refused) {
        false
    }

    // ---- Installing

    /** Hands over the package that is ready, looked at once more, on the thread of the packages. [install] throws what went wrong before Android had it. */
    fun install(install: (File, Offer) -> Unit, failed: (Problem?) -> Unit) = loads.execute {
        val offer = synchronized(this) { ready } ?: return@execute failed(null)
        try {
            if (!UpdateFetch.isWhole(fileOf(offer), offer)) {
                fileOf(offer).delete()
                throw Refused("the package has changed since it was fetched")
            }
            check(offer)
            install(fileOf(offer), offer)
        } catch (e: Exception) {
            synchronized(this) {
                if (e is Refused) ready = null
                wrong(e)
                again()
            }
            tell()
            failed(state.problem)
        }
    }

    /** Android did not install it. */
    fun notInstalled(why: Problem) {
        val left = synchronized(this) {
            problem = why
            val offer = ready ?: return
            // A full device says nothing of the package.
            if (why != Problem.SPACE) record = record.failed(offer)
            (offer.id in record.left).also { if (it) ready = null }
        }
        save()
        if (left) loads.execute { tidy(null) }
        tell()
    }

    // ---- What is kept

    /** Deletes what no version needs. */
    private fun tidy(keep: Offer?) {
        val names = listOf(recordFile.name, listFile.name) + if (keep == null) emptyList() else listOf(fileOf(keep).name, UpdateFetch.partOf(fileOf(keep)).name)
        folder.listFiles()?.filter { it.name !in names }?.forEach { it.deleteRecursively() }
    }

    private fun save() {
        val record = synchronized(this) { record }
        try { record.save(recordFile) } catch (e: IOException) { device.log("the state of the updates was not saved: ${e.message}") }
    }

    private fun wrong(e: Exception) {
        problem = when {
            e is Refused -> Problem.REFUSED
            UpdateFetch.isFull(e) -> Problem.SPACE
            e is Offline -> Problem.OFFLINE
            else -> Problem.FAILED
        }
        device.log("no update: ${e.message}")
    }

    /** The next look, sooner after a failure. */
    private fun again() {
        val failed = maxOf(failures, packageFailures)
        next = device.elapsed() + if (failed == 0) USUAL else minOf(RETRY shl minOf(failed - 1, 10), USUAL)
    }

    private fun advance(part: Double) {
        val rounded = Math.floor(part * 100) / 100
        synchronized(this) {
            if (rounded == progress) return
            progress = rounded
        }
        tell()
    }

    private fun tell() {
        synchronized(this) {
            val new = state
            if (new == said) return
            said = new
        }
        device.changed()
    }

    companion object {
        private const val MINUTE = 60_000L
        const val FIRST = MINUTE / 2
        const val USUAL = 240 * MINUTE
        const val RETRY = 10 * MINUTE
        /** So often it is asked whether the connection still costs nothing. */
        private const val PIECE = 1024 * 1024L
    }
}
