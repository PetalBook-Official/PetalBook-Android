package app.petalbook.android

import android.view.View

class Ticker(private val view: View) : BackGesture.Clock {
    override fun now() = System.currentTimeMillis()
    override fun after(milliseconds: Long, act: () -> Unit): () -> Unit {
        val run = Runnable(act)
        view.postDelayed(run, milliseconds)
        return { view.removeCallbacks(run) }
    }
}
