package app.petalbook.android.update

/**
 * One installation between the window that waits for it and the thread that hands the package to Android. Both ask here, under one lock: what nobody waits
 * for any more is never handed over, and what was handed over cannot be left until Android has said something.
 */
class Handover<W : Any>(private val abandon: (Int) -> Unit) {
    private var by: W? = null
    private var session: Int? = null
    private var isWithAndroid = false

    @Synchronized fun begins(by: W) {
        this.by = by
        isWithAndroid = false
    }

    @Synchronized fun isWanted(by: W) = this.by === by
    @Synchronized fun isOf(session: Int) = this.session == session

    /** Null: nobody waits any more, and nothing was made. */
    @Synchronized fun opens(by: W, create: () -> Int): Int? = if (this.by !== by) null else create().also { session = it }

    /** The last moment to turn back is right before it. */
    @Synchronized fun commits(by: W, commit: () -> Unit): Boolean {
        if (this.by !== by) return false
        commit()
        isWithAndroid = true
        return true
    }

    /** Android asks the person, who can say no there. Null: nobody waits. */
    @Synchronized fun asks(): W? {
        isWithAndroid = false
        return by
    }

    /** The person turns back. False: it is too late, the package is with Android. */
    @Synchronized fun leaves(by: W): Boolean {
        if (this.by === by && isWithAndroid) return false
        gone(by)
        return true
    }

    /** The window is no more, whatever it waited for. */
    fun gone(by: W) {
        val session = synchronized(this) {
            if (this.by !== by) return
            this.by = null
            isWithAndroid = false
            session.also { session = null }
        }
        session?.let(abandon)
    }

    /** It is over. Who waited for it. */
    @Synchronized fun ends(): W? {
        session = null
        isWithAndroid = false
        return by.also { by = null }
    }
}

/** Does something at once in a window that is in front, else as soon as it is: Android starts nothing for an app that nobody sees. */
class InFront<T : Any>(private val act: (T) -> Unit) {
    private var isInFront = false
    private var waits: T? = null

    fun takes(what: T) {
        if (isInFront) act(what) else waits = what
    }
    fun resumed() {
        isInFront = true
        waits.also { waits = null }?.let(act)
    }
    fun paused() { isInFront = false }
}
