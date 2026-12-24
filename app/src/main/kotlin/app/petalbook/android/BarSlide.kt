package app.petalbook.android

/**
 * How the bar at the bottom goes with the page it belongs to, where the web slides one page over another: the same time, curve
 * and distance as in Core's `web/src/components/ui/slide.ts`. Of the two pages one lies on top and goes the whole width; the one
 * below gives way by a third of it, a little darker, and is seen as far as the other does not cover it.
 */
object BarSlide {
    /** As parts of the window's width. [edge]: where what covers the bar begins. [shade]: how much darker it is. */
    data class Look(val x: Float, val edge: Float, val shade: Float) {
        /** How much of the bar is seen, from its own left edge on. */
        val seen get() = (edge - x).coerceIn(0f, 1f)
    }

    /** The page is there, and the bar with it. */
    val HERE = Look(0f, 1f, 0f)
    private val ASIDE = Look(-1f / 3, 0f, 0.1f)
    private val BESIDE = Look(1f, 2f, 0f)

    /** Where the bar is while its page is not there. A page that is opened comes over the one before, and back takes it off again. */
    fun away(opens: Boolean, comes: Boolean) = if (opens == comes) BESIDE else ASIDE

    const val TIME = 320L
    private val curve = Curve(0.32, 0.72, 0.0, 1.0)

    fun at(from: Look, to: Look, passed: Long): Look {
        val part = curve.at((passed.toDouble() / TIME).coerceIn(0.0, 1.0)).toFloat()
        fun of(a: Float, b: Float) = a + (b - a) * part
        return Look(of(from.x, to.x), of(from.edge, to.edge), of(from.shade, to.shade))
    }
}

/**
 * The step from one page to the next that the web draws now. `nav.page` says that there is one, `nav.bar` a little later whether
 * the bar goes or comes with it, and the app's own script when the slide has begun. [opens]: over the page before; else back.
 */
class PageStep(val opens: Boolean, private val said: Long) {
    private var start: Long? = null
    private var isDrawn = false

    /** The web changes the page without a slide: after typing, for one, or between two places. */
    var isStill = false
        private set

    /** [at]: when the slide began. Null: its first picture comes next, or [does] is false and there is none. */
    fun heard(does: Boolean, at: Long?, now: Long) {
        isStill = !does
        isDrawn = does
        if (does && at != null) start = at.coerceIn(said, maxOf(said, now))
    }

    /** The web view has a new picture. The first one after the slide was drawn begins it. */
    fun pictured(now: Long) {
        if (isDrawn && start == null) start = now
    }

    /** By now the web has ended it, whatever became of it. */
    fun isOver(now: Long) = now - said > LONGEST

    /** Null: not yet. A script that says nothing keeps no bar waiting. */
    fun began(now: Long): Long? {
        if (start == null && isOver(now)) start = now
        return start
    }

    companion object {
        const val LONGEST = 640L

        /** Null: which way it goes is not said. A page that takes another's place in the history may do either. */
        fun of(before: Int?, now: Int?, said: Long) = if (before == null || now == null || before == now) null else PageStep(now > before, said)
    }
}
