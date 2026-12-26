package app.petalbook.android

/**
 * One system back from the finger to the page's answer: what is sent when, and when the picture comes and goes. Knows nothing
 * of how it looks ([Stage]) nor of Android. Core's docs/design/apps.md §7.6 has the rules.
 */
class BackGesture(private val stage: Stage, private val page: Page, private val clock: Clock, private val state: () -> BackState) {
    enum class Edge { LEFT, RIGHT }

    /** Whether the page goes with the finger. */
    enum class Hold {
        YES,
        /** Not without a picture of it, which is being taken. */
        SOON,
        /** Nothing is to move, and nothing of the rest is called. The page draws its own way. */
        NO,
    }

    /** What is seen. */
    interface Stage {
        /** The page is to be taken hold of. */
        fun begin(edge: Edge, asks: Boolean): Hold
        /** [progress]: how far across the window the finger is, 0 to 1. */
        fun move(progress: Float)
        /** Given up: the page goes back to its place. */
        fun giveUp()
        /** Let go: the page goes, and the one before lies over it as a picture until [lift] or [putBack]. */
        fun leave()
        /** The page before is there. */
        fun lift()
        /** It was not left. */
        fun putBack()
        /** At once and without motion: whatever lies over the page or has moved it is no more. */
        fun clear()
    }

    /** What the page hears. */
    interface Page {
        fun backing(phase: String, progress: Float, edge: Edge)
        /** [began]: when the finger came down, in milliseconds since 1970. The number it was sent with. */
        fun back(began: Long?): Int
        /** There is nothing to go back to. */
        fun leaveApp()
        /** `nav.back.gone`: the picture of the back of this [number], or the plain ground in place of one, is off the page. */
        fun gone(number: Int)
        /** No picture waits any more: whether back is the app's may change again. */
        fun isFree()
    }

    interface Clock {
        fun now(): Long
        /** What it returns calls it off. */
        fun after(milliseconds: Long, act: () -> Unit): () -> Unit
    }

    private class Finger(val at: Long, val state: BackState, /** The page has not seen it: the picture took it. */ val isUnseen: Boolean, /** How many backs were sent before it. */ val sent: Int) {
        /** Since when the system has it for itself. */
        var taken: Long? = null
    }
    private class Gesture(val finger: Finger?, var state: BackState, val edge: Edge) {
        var progress = 0f
        /** The page was told that its layer moves. */
        var isTold = false
        /** The app has moved the page. */
        var isDrawn = false
        /** Nothing is drawn (any more): what it was about has changed. */
        var isStill = false
    }

    /** The picture that lies over the page and waits for answers. */
    private class Cover(first: Int, /** Calls off its time. */ val stop: () -> Unit) {
        /** The numbers of its own back and of those after it that have no answer yet. */
        val open = mutableListOf(first)
        /** One of them led to another page: what was left is not to come back. */
        var hasArrived = false
    }

    private var finger: Finger? = null
    private var gesture: Gesture? = null
    private var isDead = false
    private var sent = 0
    private var stopRepeating: (() -> Unit)? = null

    private var cover: Cover? = null
    val isWaiting get() = cover != null
    /** The page takes the picture of this back to lie over it, and is to hear when that is gone. */
    private var owesGone: Int? = null
    /**
     * The backs that are not drawn here and have no answer yet, how long that is waited for, and until when the page they led to
     * may still come in: what the finger would take hold of moves, or is the page that is being left.
     */
    private val ownWays = mutableListOf<Int>()
    private var answersUntil = 0L
    private var comesUntil = 0L
    private var slides = SLIDES
    private val drawsItself get() = clock.now().let { it < comesUntil || ownWays.isNotEmpty() && it < answersUntil }
    /** When something was last tapped. It may have opened a page that has not said so yet. */
    private var tapped = -TAP
    private var isAway = false
    /** The system is in the middle of a gesture of back. */
    val isRunning get() = gesture != null || isDead

    // ---- The finger, as the window sees it

    fun down() {
        finger = Finger(clock.now(), state(), isWaiting, sent)
    }

    fun up(isTap: Boolean) {
        finger = null
        if (isTap) pressed()
    }

    /** What is not a tap by its way may still have pressed something. */
    fun pressed() {
        tapped = clock.now()
    }

    /** What is on the screen may be another page than the one that is known. */
    fun isJustTapped(at: Long = clock.now()) = at - tapped < TAP

    fun taken() {
        finger?.taken = clock.now()
    }

    /** The last touch, if a back that comes now can be its: it was not lifted, and the page still holds to what it said. */
    private fun fingerNow() = finger?.takeIf { f -> f.taken.let { it == null || clock.now() - it < HELD } }

    /** The page has gone, or goes, elsewhere since [finger] came down: what counts is where it came to. */
    private fun isPast(finger: Finger?) = finger != null && (finger.isUnseen || finger.sent != sent && finger.state.does == BackState.Does.SHELL)

    // ---- The system's back

    /** It may be a finger at the edge, or a button that reports the same and never goes further. */
    fun started(edge: Edge) {
        // The one before should have been ended by the system. What it left is not to stay.
        if (gesture != null) cancelled()
        isDead = false
        val finger = fingerNow()
        gesture = Gesture(finger, finger?.state ?: state(), edge)
    }

    fun progressed(progress: Float) {
        val now = gesture ?: return
        val before = now.progress
        now.progress = progress.coerceIn(0f, 1f)
        if (isPast(now.finger) && !now.isTold && !now.isDrawn) now.state = state()
        when (now.state.does) {
            BackState.Does.NONE -> {}
            BackState.Does.WEB -> {
                if (if (now.isTold) now.progress == before else progress <= 0f) return
                tell(now)
            }
            BackState.Does.SHELL -> {
                // A picture still lies over the page: the back counts, and is not drawn before that is gone.
                if (!now.isDrawn && (progress <= 0f || now.isStill || isWaiting)) return
                if (!now.isDrawn && (drawsItself || isJustTapped(now.finger?.at ?: clock.now()))) {
                    now.isStill = true
                    return
                }
                if (!now.isDrawn) {
                    val hold = stage.begin(now.edge, now.state.asks)
                    now.isStill = hold == Hold.NO
                    now.isDrawn = hold == Hold.YES
                    if (!now.isDrawn) return
                }
                stage.move(now.progress)
            }
        }
    }

    private fun tell(now: Gesture) {
        page.backing(if (now.isTold) "move" else "begin", now.progress, now.edge)
        now.isTold = true
        // A finger that rests says nothing, and the page takes silence for the end.
        stopRepeating?.invoke()
        stopRepeating = clock.after(REPEAT) { if (gesture === now) tell(now) }
    }

    fun cancelled() {
        val now = gesture
        end()
        isDead = false
        now ?: return
        forget(now.finger)
        if (now.isTold) page.backing("cancel", now.progress, now.edge)
        if (now.isDrawn) stage.giveUp()
    }

    /** Back is made: by a gesture, or by a button or a version of Android that reports nothing before. */
    fun invoked() {
        if (isDead) {
            // It was for a document that is no more.
            isDead = false
            return
        }
        val finger = fingerNow()
        val now = gesture ?: Gesture(finger, finger?.state ?: state(), Edge.LEFT)
        end()
        forget(now.finger)
        when (now.state.does) {
            // Two backs that come at once never lead out of the app.
            BackState.Does.NONE -> if (!isPast(now.finger) && !isWaiting) page.leaveApp()
            // The touch itself may have closed what this back was for: the page can only tell by when it began.
            BackState.Does.WEB -> {
                val began = now.finger?.at
                val number = send(began)
                // The page may know better by now, that it leads to another page, and take it that a picture lies over it.
                if (began != null) page.gone(number)
            }
            BackState.Does.SHELL -> {
                if (!now.isDrawn) {
                    ownWays += send(null)
                    answersUntil = clock.now() + LONGEST
                    return
                }
                val number = page.back(now.finger?.at ?: clock.now())
                sent++
                owesGone = number
                dropCover()
                cover = Cover(number, clock.after(LONGEST) { timeIsUp() })
                stage.leave()
            }
        }
    }

    private fun send(began: Long?): Int {
        sent++
        val number = page.back(began)
        // The picture stays until this one has its answer too, but no longer than its own time.
        cover?.open?.add(number)
        return number
    }

    /** The system tells the end of a gesture late: the next finger may be down by then, and is another. */
    private fun forget(finger: Finger?) {
        if (this.finger === finger) this.finger = null
    }

    private fun timeIsUp() {
        cover = null
        stage.lift()
        page.isFree()
    }

    private fun dropCover() {
        cover?.stop?.invoke()
        cover = null
    }

    private fun end() {
        stopRepeating?.invoke()
        stopRepeating = null
        gesture = null
    }

    // ---- The page

    /**
     * `nav.back.done`. Only what the picture waits for changes anything, and that once the last of it is there. [number]:
     * null from a web that knows of none. It has one answer for all that wait.
     */
    fun answered(number: Int?, arrived: Boolean) {
        // Under a picture the page draws no way of its own.
        if (ownWays.removeAll { number == null || it <= number } && arrived && !isWaiting) comesUntil = clock.now() + slides
        val open = cover?.open ?: return
        if (number != null && number !in open) return
        if (arrived) cover?.hasArrived = true
        // They come in order: one that is before this and was not answered never will be.
        if (number == null) open.clear() else open.removeAll { it <= number }
        settle()
    }

    /** Another page is there. [longest]: when the web has ended its way in, in milliseconds. It is said before the answer to the back or after it. */
    fun slides(longest: Long) {
        slides = longest + LATER
        if (clock.now() < comesUntil) comesUntil = maxOf(comesUntil, clock.now() + slides)
    }

    /** The page was too busy to get the back of this [number] in time, and never answers it. */
    fun lost(number: Int) {
        ownWays.remove(number)
        if (cover?.open?.remove(number) == true) settle()
    }

    private fun settle() {
        val now = cover?.takeIf { it.open.isEmpty() } ?: return
        dropCover()
        // Also where only one before the last led to another page: that is the one on the screen, and nothing comes in again.
        if (now.hasArrived) stage.lift() else {
            // The page does not ask when the picture of one that was not left goes.
            owesGone = null
            stage.putBack()
        }
        page.isFree()
    }

    /** The window has another size: no picture fits any more. A back that is under way still counts. */
    fun resized() {
        dropCover()
        gesture?.let {
            it.isStill = true
            it.isDrawn = false
        }
        stage.clear()
        page.isFree()
    }

    /** Nothing lies over the page any more. One word for the last picture: another one is only there after this was said. */
    fun uncovered() {
        val number = owesGone
        if (number == null || isAway) return
        owesGone = null
        page.gone(number)
    }

    /** Nobody sees the app. The page may not hear anything now: it is told when the app comes back. */
    fun left() {
        isAway = true
        reset()
    }

    fun cameBack() {
        isAway = false
        // Its end may never have been said to an app that nobody saw.
        isDead = false
        uncovered()
    }

    /** There is another document, or none: it knows of no picture. */
    fun documentStarts() {
        owesGone = null
        ownWays.clear()
        comesUntil = 0
        slides = SLIDES
        reset()
    }

    /** Whatever is under way is of no interest any more. */
    fun reset() {
        isDead = isRunning
        end()
        finger = null
        dropCover()
        stage.clear()
    }

    companion object {
        const val REPEAT = 300L
        /** The longest that a picture lies over the page, from its own back on. The page counts the same. */
        const val LONGEST = 4000L
        /** What the end of a slide may take to be seen. */
        private const val LATER = 10L
        /** How long a page may still slide in once it is there, where it does not say how long it takes. */
        const val SLIDES = 650L
        /** How long after a tap the page on the screen may be another one than the page said. */
        const val TAP = 1000L
        /** How long after the system took the touch the page holds to what back would have done. The same as the web's. */
        const val HELD = 3000L
    }
}
