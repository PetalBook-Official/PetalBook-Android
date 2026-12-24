package app.petalbook.android

/** How the pill behind the chosen entry's icon comes and goes, from 0 (away) to 1 (there), as in Material's own bar. */
object Pill {
    private const val NARROW = 0.4f
    private const val FADE = 0.2f

    /** It grows sideways out of the icon's middle. */
    fun width(progress: Float) = NARROW + (1 - NARROW) * progress

    /** It is seen, or gone, after the first fifth of the way. */
    fun alpha(progress: Float, comes: Boolean) = (if (comes) progress / FADE else (progress - (1 - FADE)) / FADE).coerceIn(0f, 1f)
}
