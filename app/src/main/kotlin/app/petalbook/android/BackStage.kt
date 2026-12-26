package app.petalbook.android

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import android.widget.ImageView

/**
 * Draws back from page to page. While the finger is down the web view itself is moved, and the picture of the page before is
 * seen under it. When it lets go the web view is put back to its place at once, hidden under that picture, so that the page
 * can change there; what slides on is a picture of the page that is left.
 */
// (Nothing on a picture can be pressed: Handover only passes the finger on to the page.)
@SuppressLint("ClickableViewAccessibility")
class BackStage(
    private val activity: Activity,
    private val root: FrameLayout,
    private val holder: View,
    private val pictures: Pictures<Bitmap>,
    private val bar: () -> BottomBar,
    private val color: () -> Int,
    /** Where the page stands, in CSS pixels. */
    private val scroll: () -> Int,
    /** A picture of the page is being taken. */
    private val isTaken: () -> Boolean,
    /** Nothing lies over the page or beside it any more. */
    private val isEmpty: () -> Unit,
) : BackGesture.Stage {
    private fun layer() = ImageView(activity).apply {
        scaleType = ImageView.ScaleType.FIT_XY
        visibility = View.GONE
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }
    private val under = layer()
    private val shade = layer().apply { setBackgroundColor(0xFF000000.toInt()) }
    private val over = layer()
    private val overShade = layer().apply { setBackgroundColor(0xFF000000.toInt()) }
    private val leaving = layer()
    private val layers = listOf(under, shade, over, overShade, leaving)

    private var motion = BackMotion.STILL
    private var side = 1
    private var look = BackMotion.REST
    private var animator: ValueAnimator? = null

    /** The bar is the leaving page's alone, and goes with it. Where both pages have it, it stands. */
    private var barGoes = false
    /** The page has let go and lies under the picture. */
    private var isLeft = false
    private var isThere = false
    /** Of the page before. Null: the plain ground stands for it. */
    private var picture: Bitmap? = null
    /** Of the page that is held, as it was taken hold of. */
    private var own: Bitmap? = null

    /** Something is moved, or lies over the page: no picture of the window is one of the page. */
    val isBusy get() = motion != BackMotion.STILL

    init {
        root.addView(under, 0, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        root.addView(shade, 1, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        val above = root.indexOfChild(holder) + 1
        listOf(over, overShade, leaving).forEachIndexed { n, view -> root.addView(view, above + n, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)) }
        over.setOnTouchListener(Handover(holder) { isThere || !isLeft })
    }

    private fun size() = Pictures.Size(root.width, root.height)
    private fun ImageView.show(image: Bitmap?) {
        setImageBitmap(image)
        setBackgroundColor(color())
        visibility = View.VISIBLE
    }

    override fun begin(edge: BackGesture.Edge, asks: Boolean): BackGesture.Hold {
        if (!pictures.leadsBack) return BackGesture.Hold.NO.also { clear() }
        val before = pictures.before(size())
        val isWide = root.width >= Edges.WIDE * activity.resources.displayMetrics.density
        val next = BackMotion.of(isWide, ValueAnimator.areAnimatorsEnabled(), asks, before != Pictures.Before.Unknown)
        // Back leads to a page, and nothing is before the one that is known: that one has been left, and the new one is not told yet.
        val image = if (pictures.isFirst) null else pictures.ofCurrent(size(), scroll())?.image
        val hold = next.holds(image != null, isTaken())
        if (hold == BackGesture.Hold.SOON) return hold
        clear()
        if (hold == BackGesture.Hold.NO) return hold
        bar().settle()
        motion = next
        own = image
        side = if (edge == BackGesture.Edge.LEFT) 1 else -1
        val shot = (before as? Pictures.Before.Picture)?.shot
        picture = shot?.image
        barGoes = motion == BackMotion.SLIDE && shot != null && !shot.hasBar && bar().isUp
        if (motion != BackMotion.LITTLE) {
            under.show(picture)
            shade.visibility = View.VISIBLE
        }
        draw(BackMotion.REST)
        return hold
    }

    override fun move(progress: Float) = draw(motion.held(progress, LITTLE * activity.resources.displayMetrics.density / root.width.coerceAtLeast(1)))

    private fun draw(look: BackMotion.Look) {
        this.look = look
        val width = root.width * side
        val page = if (isLeft) leaving else holder
        page.translationX = look.page * width
        page.alpha = look.alpha
        if (barGoes && !isLeft) bar().translationX = look.page * width
        (if (isLeft) over else under).translationX = look.before * width
        (if (isLeft) overShade else shade).alpha = look.shade
    }

    private fun animate(moving: Moving, step: (Float) -> Unit, end: () -> Unit) {
        animator?.cancel()
        // (Switched off while the finger was down.)
        val timing = moving.takes(Motion.animates()) ?: run {
            animator = null
            step(1f)
            return end()
        }
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = timing.time
            interpolator = timing.interpolator()
            addUpdateListener { step(it.animatedValue as Float) }
            addListener(object : AnimatorListenerAdapter() {
                private var isOff = false
                override fun onAnimationCancel(animation: Animator) { isOff = true }
                override fun onAnimationEnd(animation: Animator) { if (!isOff) end() }
            })
            start()
        }
    }

    private fun run(to: BackMotion.Look, moving: Moving, end: () -> Unit) {
        val from = look
        animate(moving, { draw(BackMotion.mix(from, to, it)) }, end)
    }

    override fun giveUp() = run(BackMotion.REST, motion.lets) { clear() }

    override fun leave() {
        if (motion == BackMotion.LITTLE) return giveUp()
        val now = look
        over.show(picture)
        overShade.visibility = View.VISIBLE
        leaving.show(own)
        // The pictures have the bar where it belongs. Its own comes when the page before asks for it, and this one may still be on its way out.
        if (barGoes || !bar().isUp) bar().alpha = 0f
        holder.translationX = 0f
        holder.alpha = 1f
        bar().translationX = 0f
        under.visibility = View.GONE
        shade.visibility = View.GONE
        isLeft = true
        draw(now)
        run(motion.gone, motion.lets) {
            leaving.visibility = View.GONE
            leaving.setImageDrawable(null)
            animator = null
            if (!barGoes) bar().alpha = 1f
            if (isThere) uncover()
        }
    }

    override fun lift() {
        if (!isLeft || isThere) return
        isThere = true
        if (animator == null) uncover()
    }

    private fun uncover() {
        bar().alpha = 1f
        animate(Moving.LIFT, { over.alpha = 1 - it }) { clear() }
    }

    override fun putBack() {
        if (!isLeft || isThere) return
        animator?.cancel()
        animator = null
        // The page never went: it comes in again from where its picture is now.
        under.show(picture)
        shade.visibility = View.VISIBLE
        for (view in listOf(over, overShade, leaving)) view.visibility = View.GONE
        isLeft = false
        bar().alpha = 1f
        draw(look)
        run(BackMotion.REST, motion.lets) { clear() }
    }

    override fun clear() {
        animator?.cancel()
        animator = null
        picture = null
        own = null
        for (view in layers) {
            view.visibility = View.GONE
            view.translationX = 0f
            view.alpha = 1f
            view.setImageDrawable(null)
        }
        if (isBusy) for (view in listOf(holder, bar())) {
            view.translationX = 0f
            view.alpha = 1f
        }
        look = BackMotion.REST
        motion = BackMotion.STILL
        barGoes = false
        isLeft = false
        isThere = false
        isEmpty()
    }

    private companion object {
        /** In dp. */
        const val LITTLE = 16
    }
}
