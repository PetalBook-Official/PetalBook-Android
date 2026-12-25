package app.petalbook.android

import kotlin.math.roundToLong

/**
 * How the bar at the bottom goes with the page it belongs to, where the web slides one page over another: the same
 * distance as in Core's `web/src/components/ui/slide.ts`. Of the two pages one lies on top and goes the whole width; the one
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

    fun at(from: Look, to: Look, passed: Long, pace: Pace): Look {
        val part = pace.curve.at((passed.toDouble() / pace.time).coerceIn(0.0, 1.0)).toFloat()
        fun of(a: Float, b: Float) = a + (b - a) * part
        return Look(of(from.x, to.x), of(from.edge, to.edge), of(from.shade, to.shade))
    }
}

/** How a page slides: how long, and by which curve. */
data class Pace(val time: Long, val curve: Curve) {
    /** By then the web has ended it, whatever became of it: Core's `web/src/components/ui/slide.ts` gives it twice its time. */
    val longest get() = 2 * time

    companion object {
        /** Of a web that says neither. */
        val USUAL = Pace(320, Curve(0.32, 0.72, 0.0, 1.0))
        private val times = 100.0..1000.0
        private val across = 0.0..1.0
        /** Past the end and back again is a way too, but not one that leaves the window far behind. */
        private val along = -1.0..2.0

        /** `ms` and `curve` of `nav.page`. What cannot be is as if it was not said: the page is another one all the same. */
        fun of(ms: Any?, curve: Any?): Pace {
            val time = (ms as? Number)?.toDouble()?.takeIf { it in times }?.roundToLong()
            val four = (curve as? List<*>)?.takeIf { it.size == 4 }?.map { (it as? Number)?.toDouble() ?: Double.NaN }
            val isCurve = four != null && four[0] in across && four[2] in across && four[1] in along && four[3] in along
            return Pace(time ?: USUAL.time, if (isCurve) Curve(four[0], four[1], four[2], four[3]) else USUAL.curve)
        }
    }
}

/** What `nav.page` says of a page that slides in. [began]: by the clock on the wall. */
data class Slide(val opens: Boolean, val began: Long, val pace: Pace = Pace.USUAL)

/**
 * The slide from one page to the next that the web draws now: `nav.page` says which way it goes and when it began. [opens]: over
 * the page before; else back. [said]: when the app heard of it.
 */
class PageStep(val opens: Boolean, began: Long, private val said: Long, val pace: Pace = Pace.USUAL) {
    /** When the web asked for it, and once it is seen, since when. (Whoever sets the clock moves nothing.) */
    var began = began.coerceIn(said - pace.longest, said)
        private set
    /** When the web view had its last picture. */
    private var last: Long? = null

    /**
     * The web view has a new picture [now]. Answers how far the slide is in it. The first one shows the page where it starts, 30 ms
     * after it was asked for or 300. One that comes after a gap was begun when the gap did, and shows the page as it was then: the
     * slide's own clock is far ahead of what is seen.
     */
    fun pictured(now: Long): Long {
        val before = last ?: now.also { began = maxOf(began, now) }
        last = now
        return minOf(now, before + LATE) - began
    }

    /** Nothing more comes: the web view has drawn no picture for as long as the web lets a slide last. */
    fun isStill(now: Long) = now - (last ?: said) > pace.longest

    fun isOver(now: Long) = now - said > pace.longest

    private companion object {
        /** Two pictures of a screen that shows 60 in a second. */
        const val LATE = 34
    }
}
