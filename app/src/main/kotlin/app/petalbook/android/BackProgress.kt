package app.petalbook.android

/**
 * How far across the window the finger is. The system's own progress goes after the finger on a spring, some 150 ms late, so
 * the finger's place counts; but when the gesture is given up the finger says nothing more, and the system runs its progress
 * back to 0. All places are in pixels.
 */
class BackProgress(private val start: Float, private val width: Int, private val edge: BackGesture.Edge) {
    private var place = start
    private var last = 0f
    private var peak = 0f

    fun at(place: Float, progress: Float): Float {
        val moved = place != this.place
        val falls = progress < last
        val before = last
        this.place = place
        last = progress
        // Not a finger. And before the system's says anything, it may yet be none.
        if (place.isNaN() || start.isNaN() || width <= 0 || progress <= 0f) return progress.coerceIn(0f, 1f)
        val far = ((place - start) * (if (edge == BackGesture.Edge.LEFT) 1 else -1) / width).coerceIn(0f, 1f)
        if (moved || !falls || progress >= far) {
            peak = 0f
            return far
        }
        if (peak == 0f) peak = before
        return far * progress / peak
    }
}
