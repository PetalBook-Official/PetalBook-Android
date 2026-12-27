package app.petalbook.android

import android.animation.ValueAnimator
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator

/**
 * The times and curves of all that the app itself moves: Core's docs/design/motion.md, and so the same as the web's beside it.
 * What only a resource can move has them in `res/values/motion.xml` and `res/interpolator`, the mark of the start in `res/drawable/start_motion.xml`. `MotionTest` holds both.
 */
object Motion {
    /** Color, fades, and what leaves. */
    const val FAST = 150L
    /** Arriving, moving, height. */
    const val BASE = 200L
    /** A sheet goes back down. */
    const val SINK = 250L
    /** A sheet comes up; a menu on a phone. */
    const val RISE = 320L

    /** What arrives. */
    val ENTER = Curve(0.22, 1.0, 0.36, 1.0)
    /** What goes from one place to another, height, sheets. */
    val MOVE = Curve(0.32, 0.72, 0.0, 1.0)
    /** Fades: CSS's `ease-out`. */
    val OUT = Curve(0.0, 0.0, 0.58, 1.0)
    /** A whole screen. */
    val PAGE = Curve(0.4, 0.0, 0.2, 1.0)

    /** The start screen goes (docs/design/apps.md §7.10). With the system's animations off too: it then only fades. */
    val START_LEAVES = Timing(SINK, PAGE)

    /** A menu grows from so much of its size, and shrinks to so much as it goes. */
    const val MENU_FROM = 0.6f
    const val MENU_TO = 0.85f

    /** How long something is under way before a mark says so: Core's busy button. */
    const val PATIENCE = 300L

    /** The way that what arrives travels, in dp. */
    const val SHIFT = 8

    /** False: the person has switched the system's animations off. */
    fun animates() = ValueAnimator.areAnimatorsEnabled()
}

data class Timing(val time: Long, val curve: Curve) {
    fun interpolator() = curve.run { PathInterpolator(x1.toFloat(), y1.toFloat(), x2.toFloat(), y2.toFloat()) }
}

/** Each motion of the app's own. */
enum class Moving(private val timing: Timing) {
    NOTICE_COMES(Timing(Motion.BASE, Motion.ENTER)),
    NOTICE_GOES(Timing(Motion.FAST, Motion.OUT)),
    /** By the window's animation, which is in `res/anim`. */
    SHEET_COMES(Timing(Motion.RISE, Motion.MOVE)),
    SHEET_GOES(Timing(Motion.SINK, Motion.MOVE)),
    /** A row of a list comes or goes, and its room with it. */
    ROW(Timing(Motion.BASE, Motion.MOVE)),
    MENU_COMES(Timing(Motion.RISE, Motion.MOVE)),
    MENU_GOES(Timing(Motion.BASE, Motion.OUT)),
    /** The bar, where it does not go with its page: as a sheet. */
    BAR_COMES(Timing(Motion.RISE, Motion.MOVE)),
    BAR_GOES(Timing(Motion.SINK, Motion.MOVE)),
    /** Back, once the finger lets go: the page goes on, or comes back. */
    BACK(Timing(Motion.BASE, Motion.ENTER)),
    /** And where it only gave way, as it would ask first. */
    BACK_ASKS(Timing(Motion.FAST, Motion.ENTER)),
    /** The picture that fades off the page that has arrived. */
    LIFT(Timing(Motion.FAST, Motion.OUT)),
    /** The ground of the chosen entry of the bar. */
    PILL(Timing(Motion.BASE, Motion.MOVE)),
    /** The notice that the page could not be loaded, and the page that takes its place. */
    FAILURE_COMES(Timing(Motion.FAST, Motion.OUT)),
    FAILURE_GOES(Timing(Motion.FAST, Motion.OUT)),
    /** The picture of the place that is left, off the page of the other one. */
    PLACE(Timing(Motion.BASE, Motion.OUT)),
    /** The colors of another theme or palette. */
    THEME(Timing(Motion.BASE, Motion.OUT));

    /** Null: there is no motion, and what would come after it is done at once. */
    fun takes(animates: Boolean) = timing.takeIf { animates }
}

/** A view on its way out: a screen reader and the keys no longer find it. (A finger it has to refuse by itself.) */
fun ViewGroup.isFoundNoLonger() {
    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
    clearFocus()
}
