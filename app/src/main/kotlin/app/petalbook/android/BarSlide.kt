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

/** What `nav.page` says of a page that slides in. [began]: by the clock on the wall. */
data class Slide(val opens: Boolean, val began: Long)

/**
 * The slide from one page to the next that the web draws now: `nav.page` says which way it goes and when it began. [opens]: over
 * the page before; else back. [said]: when the app heard of it.
 */
class PageStep(val opens: Boolean, began: Long, private val said: Long) {
    /** When it began. (Whoever sets the clock moves nothing.) */
    var began = began.coerceIn(said - LONGEST, said)
        private set
    private var isSeen = false

    /** The web view has a new picture. A slow page has its first one late, and then still shows the slide from its beginning. */
    fun pictured(now: Long) {
        if (isSeen) return
        isSeen = true
        began = maxOf(began, now - MOMENT)
    }

    /** By now the web has ended it, whatever became of it. */
    fun isOver(now: Long) = now - said > LONGEST

    companion object {
        const val LONGEST = 640L
        const val MOMENT = 48L
    }
}
