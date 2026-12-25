package app.petalbook.android

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.CookieManager

/**
 * The one place that knows how the app gets and holds its signed-in state. For now that is the server's ordinary session: the
 * web's own page signs in, and the web view keeps the cookie, which no script can read. An app's own credential takes its place here.
 */
class SignIn(
    context: Context,
    private val origin: Origin,
    private val clock: Ticker,
    private val clear: () -> Unit,
    /** Has the page ask the server whether the session still is. */
    private val ask: () -> Unit,
    /** Somebody has signed in, perhaps another person than before. */
    private val came: () -> Unit,
) {
    private val kept = context.getSharedPreferences("sign-in", Context.MODE_PRIVATE)
    private val cookies = CookieManager.getInstance()
    private var watchedUntil = 0L
    private var isWatching = false
    private var written: String? = null
    private var clearings = 0
    @Volatile private var signsIn = false

    val signingOut = SigningOut(object : SigningOut.Kept {
        override var state: SigningOut.State
            get() = SigningOut.State(
                SigningOut.Step.entries.firstOrNull { it.name == kept.getString("signing-out", null) } ?: SigningOut.Step.NONE,
                kept.getString("of", null), kept.getBoolean("deletes", false), kept.getInt("count", 0),
            )
            // Not `apply`: the app may be ended the next moment.
            @SuppressLint("ApplySharedPref", "UseKtx")
            set(value) { kept.edit().putString("signing-out", value.step.name).putString("of", value.of).putBoolean("deletes", value.deletes).putInt("count", value.count).commit() }
    })

    private fun session() = sessionIn(cookies.getCookie(origin.text))

    /** The page sends this to the server now. Called on threads of the web view, before the request goes. */
    fun sends(method: String, path: String) {
        when (Step.of(method, path)) {
            Step.OUT, Step.DELETION -> signingOut.asked(session(), clock.now(), Step.of(method, path) == Step.DELETION)
            Step.IN -> if (Step.isNew(path)) signsIn = true
            null -> return
        }
        clock.after(0) { watch() }
    }

    /** The web view writes its cookies some 30 s late, and says nothing when one changes: so it is looked after for a while. */
    private fun watch() {
        watchedUntil = clock.now() + WATCHED
        if (!isWatching) look()
    }

    private fun look() {
        val isSoon = clock.now() < watchedUntil
        looked()
        isWatching = isSoon || signingOut.step == SigningOut.Step.ASKED
        if (isWatching) clock.after(if (isSoon) EVERY else SELDOM) { look() }
    }

    /** Writes a change of the session to the disk, and goes on with a sign-out. */
    fun looked() {
        val session = session()
        if (session != written) {
            cookies.flush()
            written = session
            if (signsIn && session != null) {
                signsIn = false
                came()
            }
        }
        when (signingOut.sees(session, clock.now())) {
            SigningOut.Todo.CLEAR -> clearSoon()
            SigningOut.Todo.ASK_SERVER -> ask()
            SigningOut.Todo.NOTHING -> {}
        }
    }

    /** At a start. True: a sign-out was cut off after the session had ended, so clear before anything is opened. */
    fun isLeaving(): Boolean {
        if (signingOut.step == SigningOut.Step.CLEARING || signingOut.sees(session(), clock.now()) == SigningOut.Todo.CLEAR) return true
        if (signingOut.step == SigningOut.Step.ASKED) watch()
        if (signingOut.step == SigningOut.Step.WRITING) cleared()
        return false
    }

    /** What the server said when it was asked. */
    fun heard(isOver: Boolean, why: Boolean) {
        // Somebody may have signed in since.
        looked()
        if (signingOut.heard(isOver, why)) clearSoon()
    }

    /** Not at once: the web view may be in the middle of saying something, and it goes. */
    private fun clearSoon() { clock.after(0, clear) }

    /** The page has cleared its store. */
    fun cleared() {
        signingOut.cleared()
        val number = ++clearings
        clock.after(WRITTEN) { if (number == clearings) signingOut.written() }
    }

    /** The app is left, and may be ended. */
    fun keep() = cookies.flush()

    /** Takes every cookie away, then goes on. Not those of somebody who has signed in since: then [then] is given true. */
    fun end(then: (isSignedIn: Boolean) -> Unit) {
        if (session()?.let(signingOut::isAnother) == true) {
            // What flows of the one before have left. One with a path of its own, such as the pass of a link to a page, cannot be named
            // here and stays: whoever has the link gets it, and it says nothing of an account.
            namesIn(cookies.getCookie(origin.text)).filter { it != SESSION }.forEach { cookies.setCookie(origin.text, "$it=; Path=/; Max-Age=0; Secure") }
            cookies.flush()
            return then(true)
        }
        cookies.removeAllCookies {
            cookies.flush()
            written = null
            then(false)
        }
    }

    enum class Step {
        IN, OUT, DELETION;

        companion object {
            private val starts = setOf("login", "setup", "register", "auth", "invites", "email", "password", "session", "account")

            /** Whether it may make a session of its own, and not only change the one there is. */
            fun isNew(path: String) = path.split('/').filter { it.isNotEmpty() }.getOrNull(1) in starts - setOf("session", "account", "password")

            /** What a request to the server may do to the session. Null: nothing. [path] is decoded. */
            fun of(method: String, path: String): Step? {
                val parts = path.split('/').filter { it.isNotEmpty() }
                if (method == "GET" || method == "HEAD" || parts.size < 2 || parts[0] != "api") return null
                return when (parts.drop(1)) {
                    listOf("logout") -> OUT
                    listOf("account", "deletion") -> DELETION
                    else -> IN.takeIf { parts[1] in starts }
                }
            }
        }
    }

    companion object {
        private const val EVERY = 200L
        private const val SELDOM = 2_000L

        /** The web waits 30 s for the answer to a sign-in. */
        private const val WATCHED = 35_000L

        /** The web view writes what a page stores 5 s and more after it. */
        private const val WRITTEN = 30_000L

        private const val SESSION = "__Host-petalbook_session"

        fun namesIn(cookies: String?) = cookies.orEmpty().split(';').map { it.substringBefore('=').trim() }.filter { it.isNotEmpty() }

        /** The server's session in what the web view would send. With https its name has the prefix that ties it to the one host. */
        fun sessionIn(cookies: String?) = cookies?.split(';')?.map { it.trim() }
            ?.firstOrNull { it.startsWith("$SESSION=") }?.substringAfter('=')?.takeIf { it.isNotEmpty() }
    }
}
