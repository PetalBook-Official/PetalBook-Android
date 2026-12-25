package app.petalbook.android

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Canvas
import android.graphics.drawable.Animatable2
import android.graphics.drawable.AnimatedVectorDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.animation.AlphaAnimation
import android.view.animation.Animation
import android.view.animation.AnimationSet
import android.view.animation.ScaleAnimation
import android.view.animation.PathInterpolator
import android.window.SplashScreenView
import kotlin.math.roundToInt

/**
 * The brand's ground and mark over the whole window while the app starts. The system's own start screen has the same ground and
 * no mark, so that nothing jumps as this takes its place. [moves]: false for a window that is made anew in the middle of it.
 * [changed]: it leaves, or it has gone. [seen]: once, as soon as it needs the main thread no more. That is the time for the web
 * view, which holds the thread for long: made before the window's first picture, it would hold up that and the motion.
 */
@SuppressLint("ViewConstructor") // Made in code only, never from a layout.
class StartScreen(private val activity: Activity, moves: Boolean, private val changed: () -> Unit, private val seen: () -> Unit) : View(activity) {
    private val hasMotion = ValueAnimator.areAnimatorsEnabled()
    private val start = Start(moves && hasMotion, Ticker(this)::after, ::move, ::leave)
    private val mark: Drawable = activity.getDrawable(if (start.step == Start.Step.WAITS) R.drawable.start_motion else R.drawable.start_mark)!!
    val isUp get() = start.isUp
    /** The icons of the system's bars lie on the brand's ground. */
    val isGround get() = start.step < Start.Step.LEAVES

    init {
        setBackgroundColor(activity.getColor(R.color.start))
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        mark.callback = this
        (mark as? AnimatedVectorDrawable)?.registerAnimationCallback(object : Animatable2.AnimationCallback() {
            override fun onAnimationEnd(drawable: Drawable) = start.rests()
        })
        followTheSystem()
        if (start.step == Start.Step.RESTS) afterPicture()
    }

    /**
     * The mark sets out only once the system's own screen has gone: before, it would move unseen. From Android 12 the system hands
     * that screen over. Left to itself, it goes with a motion of its own, which moves the window under it. Here it goes at once.
     */
    private fun followTheSystem() {
        if (Build.VERSION.SDK_INT < 31) return waitForTheSystem()
        activity.splashScreen.setOnExitAnimationListener {
            it.remove()
            // It puts the look of the system's bars back to what it found.
            changed()
            start.isUncovered()
        }
        // Not every start has that screen, and nothing says so. The system hands it over only after the window's first picture,
        // which can take long. Where it comes later than the wait, the motion begins once more.
        post {
            viewTreeObserver.registerFrameCommitCallback { start.pictureIsThere(::isUnderTheSystem) }
            // Nobody else may ask for a picture any more.
            invalidate()
        }
    }

    /**
     * Android 11 fades its screen out after the window's first picture and says nothing. The web view is made during that time
     * already: the page is not to wait for the motion. If that holds the main thread for longer, the mark sets out right after it.
     */
    private fun waitForTheSystem() = afterPicture {
        start.pictureIsThere { false }
        tell()
    }

    @SuppressLint("NewApi") // Asked above.
    private fun isUnderTheSystem() = (activity.window.decorView as ViewGroup).run { (0 until childCount).any { getChildAt(it) is SplashScreenView } }

    private fun move() {
        (mark as AnimatedVectorDrawable).run { reset(); start() }
        // The system moves it by itself once it was in a picture.
        afterPicture()
    }

    private var isSeen = false
    private fun afterPicture(then: () -> Unit = ::tell) {
        // A view that is not in the window yet keeps this until it is.
        post {
            // Told once the picture is handed over, not once it is drawn: from there on the motion goes on by itself.
            viewTreeObserver.addOnDrawListener(object : ViewTreeObserver.OnDrawListener {
                override fun onDraw() {
                    // It cannot be taken away while it is being called.
                    post { viewTreeObserver.removeOnDrawListener(this); then() }
                }
            })
            invalidate()
        }
    }

    private fun tell() {
        if (isSeen) return
        isSeen = true
        seen()
    }

    fun pageBegins() = start.pageBegins()
    fun pageIsThere() = start.pageIsThere()

    private fun leave() {
        // Where no picture came in all that time, the page has not even begun.
        tell()
        // Not a property animator: with the system's animations off that would take the mark away at once, and it is to fade.
        startAnimation(AnimationSet(true).apply {
            addAnimation(AlphaAnimation(1f, 0f))
            if (hasMotion) addAnimation(ScaleAnimation(1f, GROWS, 1f, GROWS, Animation.RELATIVE_TO_SELF, 0.5f, Animation.RELATIVE_TO_SELF, 0.5f))
            duration = LEAVES
            interpolator = PathInterpolator(0.4f, 0f, 0.2f, 1f)
            fillAfter = true
            setAnimationListener(object : Animation.AnimationListener {
                // With its first picture, which can be late. And not in the middle of drawing it.
                override fun onAnimationStart(animation: Animation) { post(changed) }
                override fun onAnimationRepeat(animation: Animation) {}
                override fun onAnimationEnd(animation: Animation) { post(::goes) }
            })
        })
        // It has no end while nobody sees the window.
        Ticker(this).after(4 * LEAVES, ::goes)
    }

    private fun goes() {
        if (!start.isUp) return
        start.gone()
        (parent as? ViewGroup)?.removeView(this)
        changed()
    }

    /** Also with a window that another takes the place of: that one has a mark of its own. */
    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        start.gone()
    }

    override fun onDraw(canvas: Canvas) {
        // The middle of the window, whatever that becomes meanwhile.
        val side = minOf((SIDE * resources.displayMetrics.density).roundToInt(), width, height)
        val left = (width - side) / 2
        val top = (height - side) / 2
        mark.setBounds(left, top, left + side, top + side)
        mark.draw(canvas)
    }

    override fun verifyDrawable(who: Drawable) = who === mark || super.verifyDrawable(who)

    // Nothing reaches the page or the bar under it.
    @SuppressLint("ClickableViewAccessibility") // There is nothing to press.
    override fun onTouchEvent(event: MotionEvent) = true
    override fun onGenericMotionEvent(event: MotionEvent) = true

    private companion object {
        /** In dp. */
        const val SIDE = 132
        const val LEAVES = 250L
        const val GROWS = 1.12f
    }
}
