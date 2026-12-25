package app.petalbook.android

/** How a page goes with the finger. */
enum class BackMotion {
    /** It does not. The page draws its own way, if any. */
    STILL,
    /** It would ask first: a little, and back to its place. */
    LITTLE,
    /** As far as the finger, off the picture (or the plain ground) of the page before. */
    SLIDE,
    /** Nobody has a picture of the page before: a part of the way, and the rest once it lets go. */
    NUDGE,
    /** A wide window: nothing goes sideways. */
    FADE;

    /** Where things stand; sideways as a part of the window's width, away from the finger's edge. */
    data class Look(val page: Float, val alpha: Float, val before: Float, val shade: Float)

    /** [progress] of the finger; [little]: a few pixels, as a part of the width. */
    fun held(progress: Float, little: Float) = when (this) {
        STILL -> REST
        LITTLE -> REST.copy(page = little * progress)
        SLIDE -> Look(progress, 1f, -BEHIND * (1 - progress), SHADE * (1 - progress))
        NUDGE -> REST.copy(page = PART * progress)
        FADE -> REST.copy(alpha = 1 - progress)
    }

    /** How it moves once the finger lets go. */
    val lets get() = if (this == LITTLE) Moving.BACK_ASKS else Moving.BACK

    /** Where it ends when the page goes. */
    val gone get() = when (this) {
        STILL, LITTLE -> REST
        SLIDE -> Look(1f, 1f, 0f, 0f)
        NUDGE -> Look(2 * PART, 0f, 0f, 0f)
        FADE -> Look(0f, 0f, 0f, 0f)
    }

    /**
     * Once let go, what goes on out of the window is a picture of the page. Without one it would be blank: such a page is not
     * taken hold of. That is so for one that has just been opened, and may still slide in, and for one that shows a secret.
     */
    fun holds(hasPicture: Boolean, isTaken: Boolean) = when {
        this == STILL -> BackGesture.Hold.NO
        this == LITTLE || hasPicture -> BackGesture.Hold.YES
        isTaken -> BackGesture.Hold.SOON
        else -> BackGesture.Hold.NO
    }

    companion object {
        val REST = Look(0f, 1f, 0f, 0f)
        /** As the web has the page below while another slides over it. */
        private const val BEHIND = 1f / 3
        private const val SHADE = 0.1f
        private const val PART = 0.12f

        fun of(isWide: Boolean, animates: Boolean, asks: Boolean, isKnown: Boolean) = when {
            !animates -> STILL
            isWide -> if (asks) STILL else FADE
            asks -> LITTLE
            isKnown -> SLIDE
            else -> NUDGE
        }

        fun mix(a: Look, b: Look, part: Float): Look {
            fun of(a: Float, b: Float) = a + (b - a) * part
            return Look(of(a.page, b.page), of(a.alpha, b.alpha), of(a.before, b.before), of(a.shade, b.shade))
        }
    }
}
