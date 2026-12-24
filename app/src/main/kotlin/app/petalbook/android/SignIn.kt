package app.petalbook.android

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.CookieManager

/**
 * The one place that knows how the app gets and holds its signed-in state. For now that is the server's ordinary session: the
 * web's own page signs in, and the web view keeps the cookie, which no script can read. An app's own credential takes its place here.
 */
class SignIn(context: Context, private val origin: Origin, private val clock: Ticker, private val clear: () -> Unit) {
    private val kept = context.getSharedPreferences("sign-in", Context.MODE_PRIVATE)
    private val cookies = CookieManager.getInstance()
    private var watchedUntil = 0L
    private var isWatching = false
    private var written: String? = null

    val signingOut = SigningOut(object : SigningOut.Kept {
        override var step: SigningOut.Step
            get() = SigningOut.Step.entries.firstOrNull { it.name == kept.getString("signing-out", null) } ?: SigningOut.Step.NONE
            // Not `apply`: the app may be ended the next moment.
            @SuppressLint("ApplySharedPref", "UseKtx")
            set(value) { kept.edit().putString("signing-out", value.name).commit() }
    })

    private fun session() = sessionIn(cookies.getCookie(origin.text))

    /** The page sends this to the server now. Called on threads of the web view, before the request goes. */
    fun sends(method: String, path: String) {
        when (Step.of(method, path)) {
            Step.OUT -> signingOut.asked(session(), clock.now())
            Step.IN -> {}
            null -> return
        }
        clock.after(0) { watch() }
    }

    /** The web view writes its cookies some 30 s late, and says nothing when one changes: so it is looked after for a while. */
    private fun watch() {
        watchedUntil = clock.now() + SigningOut.LONGEST + 2 * EVERY
        if (!isWatching) look()
    }

    private fun look() {
        isWatching = clock.now() < watchedUntil
        looked()
        if (isWatching) clock.after(EVERY) { look() }
    }

    /** At a start: a sign-out was cut off after the server had ended the session. */
    fun isLeaving() = signingOut.step == SigningOut.Step.CLEARING || signingOut.sees(session(), clock.now())

    /** Writes a change of the session to the disk, and goes on with a sign-out. */
    fun looked() {
        val session = session()
        if (session != written) {
            cookies.flush()
            written = session
        }
        if (signingOut.sees(session, clock.now())) clear()
    }

    /** The page has cleared its store. */
    fun cleared() {
        signingOut.cleared()
        clock.after(WRITTEN) { signingOut.written() }
    }

    /** The app is left, and may be ended. */
    fun keep() = cookies.flush()

    /** Takes the session and every other cookie away, then goes on. */
    fun end(then: () -> Unit) = cookies.removeAllCookies {
        cookies.flush()
        written = null
        then()
    }

    enum class Step {
        IN, OUT;

        companion object {
            private val starts = setOf("login", "setup", "register", "auth", "invites", "email", "password", "session", "account")

            /** What a request to the server may do to the session. Null: nothing. [path] is decoded. */
            fun of(method: String, path: String): Step? {
                val parts = path.split('/').filter { it.isNotEmpty() }
                if (method == "GET" || method == "HEAD" || parts.size < 2 || parts[0] != "api") return null
                return if (parts.drop(1) == listOf("logout")) OUT else IN.takeIf { parts[1] in starts }
            }
        }
    }

    companion object {
        private const val EVERY = 200L

        /** The web view writes what a page stores 5 s and more after it. */
        private const val WRITTEN = 30_000L

        /** The server's session in what the web view would send. With https its name has the prefix that ties it to the one host. */
        fun sessionIn(cookies: String?) = cookies?.split(';')?.map { it.trim() }
            ?.firstOrNull { it.startsWith("__Host-petalbook_session=") }?.substringAfter('=')?.takeIf { it.isNotEmpty() }
    }
}
