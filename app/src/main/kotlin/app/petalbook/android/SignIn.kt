package app.petalbook.android

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.webkit.CookieManager
import java.io.File
import java.io.IOException
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/**
 * The one place that knows how the app gets and holds its signed-in state. The page draws the sign-in; the app has a credential
 * of its own ([Account]) and makes the page's session from it ([AppSignIn]). A server that has no sign-in for apps, and a session from
 * before the app had one, are the server's ordinary session, which the web view keeps. No script can read either.
 */
class SignIn(
    private val activity: Activity,
    private val origin: Origin,
    private val clock: Ticker,
    private val bridge: () -> Bridge,
    private val clear: () -> Unit,
    /** Has the page ask the server whether the session still is. */
    private val ask: () -> Unit,
    /** Somebody has signed in by the page, perhaps another person than before. */
    private val came: () -> Unit,
    /** Who is there now. Null: it cannot be said. */
    private val isThere: (Who?) -> Unit,
    /** The one who is there is somebody else than before, for sure. */
    private val isOther: (Who) -> Unit,
    /** Has the page in the window take away what somebody else than [by] has stored, and says so when it has. */
    private val clears: (by: Who, then: () -> Unit) -> Unit,
    /** Opens the page anew, which then goes on with the sign-in that it finds. */
    private val looksAgain: () -> Unit,
    private val unsupported: () -> Unit,
    /** Somebody comes back from a provider to a sign-in that is not there any more, and is not signed in. */
    private val saysLate: () -> Unit,
    /** Somebody is signed in, whoever it was before: what was said to nobody does not stay over their page. */
    private val entered: () -> Unit,
) {
    private val browser = Browser(activity)
    private val kept = activity.getSharedPreferences("sign-in", Context.MODE_PRIVATE)
    private val app = shared(activity, origin)
    /** The spaces that are kept on this device. Null: this build keeps none. */
    val keeper get() = engines
    private val push = SystemPush.of(activity)
    private val saver = files!!
    private val outside = trips ?: Outside(app, { working.execute(it) }, { Handler(Looper.getMainLooper()).post(it) }, SystemClock::elapsedRealtime).also { trips = it }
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
                SigningOut.Takes.entries.firstOrNull { it.name == kept.getString("takes", null) } ?: SigningOut.Takes.ALL_BUT_TEXTS,
                SigningOut.Takes.entries.firstOrNull { it.name == kept.getString("wanted", null) }, kept.getBoolean("discards", false),
                kept.getBoolean("sweeps", false),
                kept.getString("forgets", null)?.let { Who(it, kept.getString("forgets-user", null), session = kept.getString("forgets-session", null)) },
                kept.getLong("since", 0).takeIf { it != 0L },
            )
            // Not `apply`: the app may be ended the next moment.
            @SuppressLint("ApplySharedPref", "UseKtx")
            set(value) { kept.edit().putString("signing-out", value.step.name).putString("of", value.of).putBoolean("deletes", value.deletes).putInt("count", value.count).putString("takes", value.takes.name)
                .putString("wanted", value.wanted?.name).putBoolean("discards", value.discards).putBoolean("sweeps", value.sweeps)
                .putString("forgets", value.forgets?.key).putString("forgets-user", value.forgets?.user).putString("forgets-session", value.forgets?.session).putLong("since", value.since ?: 0).commit() }
    })

    /** The server's id of whoever is signed in. Null: nobody, or it cannot be said. */
    @Volatile private var user: String? = null
    /** Whose word of being signed in is not cleared once more with what the one before has left. */
    val stays get() = signingOut.stays(user)

    private fun session() = sessionIn(cookies.getCookie(origin.text))

    /** The page sends this to the server now. Called on threads of the web view, before the request goes. */
    fun sends(method: String, path: String) {
        when (Step.of(method, path)) {
            Step.OUT -> signingOut.asked(session(), clock.now())
            Step.DELETION -> signingOut.asked(session(), clock.now(), deletes = true, who = app.person())
            // Else the app makes the session itself, and knows when.
            Step.IN -> if (Step.isNew(path) && app.isPlain) signsIn = true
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
            if (session != null) signingOut.isFollowed()
            work { app.tellWho() }
            if (signsIn && session != null && session == app.ownSession()) {
                signsIn = false
                // By itself, on a server without a sign-in for apps: a device that was signed in before is the last person's.
                work {
                    if (app.account.isSignedIn) app.account.signOut(null)
                    app.tellWho()
                    app.noteOwn()
                }
                came()
                isThere(Who(Who.OWN))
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
        if (signingOut.step == SigningOut.Step.CLEARING) return true
        if (signingOut.sees(session(), clock.now()) == SigningOut.Todo.CLEAR) return true
        if (signingOut.step == SigningOut.Step.ASKED) watch()
        if (signingOut.step == SigningOut.Step.WRITING) cleared()
        return false
    }

    /** At a start: whether what a sign-out has left to do is still wanted. Not once somebody has signed in, nor where that cannot be said now. */
    fun goesOnSweeping(then: (isNobody: Boolean) -> Unit) = leaver.execute {
        val isNobody = session() == null && app.isNobody()
        user = app.whoIsThere()?.user
        main {
            if (!isNobody && (session() != null || app.account.isSignedIn)) signingOut.isFollowed()
            then(isNobody)
        }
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
        // What another has left is gone with it.
        if (signingOut.takes != SigningOut.Takes.NOTHING) work { app.account.held().leftover?.let(app.account::cleared) }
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
            leaver.execute(::forgets)
            return then(true)
        }
        leaver.execute {
            // After the account was deleted, or a sign-out that was cut off. Otherwise there is nothing left to do.
            try { app.leave(signingOut.takes == SigningOut.Takes.NOTHING) } catch (_: IOException) {}
            forgets()
            tellServer()
            main {
                cookies.removeAllCookies {
                    cookies.flush()
                    written = null
                    then(false)
                }
            }
        }
    }

    /**
     * What waits of what was shared with whoever has signed out is content of theirs, which they gave up with the rest. After they are
     * out: what comes from then on is not theirs. Noted until it is done, as the app may be ended before.
     */
    private fun forgets() {
        signingOut.run { Arrivals.of(activity).forget(forgets ?: return, forgetsUntil) }
        signingOut.forgotten()
    }

    /** The server has said that an account is no more: nobody can ever ask for what waits of theirs. */
    private fun forgetsDeleted() { app.deleted()?.let { Arrivals.of(activity).forget(it) } }

    // ---- What the page asks for, and never sees

    /** Also where the window goes on with the other place. */
    private val isGone get() = isClosed || activity.isDestroyed
    private var isClosed = false

    /** Whose stored data the page has taken away, and for which device. */
    private var cleared: String? = null

    /** Only now can the page be asked to clear. */
    fun documentStarts() = work { app.clearLeftover() }

    private val hearer: AppSignIn.Hearer = Entering(object : AppSignIn.Hearer {
        override fun carries(carries: Boolean) = main { bridge().send("carries", mapOf("carries" to carries)) }
        override fun isThere(who: Who?) {
            user = who?.user
            main { this@SignIn.isThere(who) }
        }
        override fun changed(user: String?) = main { bridge().send("account.changed", mapOf("user" to user)) }
        override fun replaced(old: String?, new: String) {
            signingOut.renewed(old, new)
            signingOut.isFollowed()
        }
        override fun clears(whose: String, by: Who) = main {
            val done = "$whose ${by.key}"
            if (cleared == done) return@main
            // Once: by the next start there may be something of the new person's.
            if (kept.getString("cleared", null) != done) {
                isOther(by)
                kept.edit().putString("cleared", done).apply()
            }
            // Kept as still to do until the web view has written it.
            this@SignIn.clears(by) {
                cleared = done
                clock.after(WRITTEN) { work { app.account.cleared(whose, by.key) } }
            }
        }
    }) { main(entered) }

    val carries get() = app.attempt != null

    /** For the web view's threads: the page's request, where the app has to send it. */
    fun answer(method: String, path: String, query: String?, headers: Map<String, String>): AppServer.Answer? {
        val body = headers.entries.firstOrNull { it.key.equals(AppSignIn.BODY, ignoreCase = true) }?.let { bridge().body(it.value) }
        return app.answer(method, path, query, headers, body?.toByteArray())
    }

    private fun main(work: () -> Unit) = activity.runOnUiThread { if (!isGone) work() }

    /** On the thread that asks the server. What cannot be done now is done another time. */
    private fun work(work: () -> Unit) = working.execute { try { work() } catch (_: IOException) {} }

    /** `engine.request` */
    fun writes(asked: Bridge.Written): Bridge.Later {
        val keeper = keeper ?: throw Refusal.unsupported()
        return asked.head.run { Bridge.answered(::main) { keeper.write(method, path, headers, asked.body, it) } }
    }

    /** `copies.list`, `copies.set` and `copies.export`. */
    fun <T> ofCopies(ask: EngineKeeper.(done: (Result<T>) -> Unit) -> Unit, said: (T) -> Any?): Bridge.Later {
        val keeper = keeper ?: throw Refusal.unsupported()
        val later = Bridge.Later()
        keeper.ask { result -> main { result.fold({ later.answer(said(it)) }, { later.refuse(it as? Refusal ?: Refusal.failed()) }) } }
        return later
    }

    private fun later(work: () -> Any?): Bridge.Later {
        val later = Bridge.Later()
        working.execute {
            val result = try { work() } catch (_: IOException) { null }
            main { if (result != null) later.answer(result) else later.refuse(Refusal.failed()) }
        }
        return later
    }

    fun begin(again: Boolean) = later { app.begin(again) }
    fun finish() = later { app.finish() }
    fun renew() = later { mapOf("result" to app.renew()).also { forgetsDeleted() } }

    /** Before the first page: who left something here, and what the server was not told yet. */
    fun starts() {
        app.hearer = hearer
        keeper?.hearer = copies
        there = this
        outside.window = window
        saver.window = saves
        // Else [end] does it, once they are out.
        if (signingOut.step != SigningOut.Step.CLEARING) leaver.execute(::forgets)
        activity.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(network)
        seen()
    }

    private val copies = { space: String, state: String -> main { bridge().send("copies.changed", mapOf("space" to space, "state" to state)) } }

    private val network = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            tellServer()
            push.look()
            // It may not be known yet who has signed in.
            work { app.clearLeftover() }
        }
    }

    /** The app is in front, or a network is there. */
    fun seen() {
        work {
            // First: the rest may wait for the server.
            app.tellWho()
            app.settle()
            // After it: what it gives up is to be ended too.
            tellServer()
            app.noteOwn()
            app.clearLeftover()
            if (app.renewIfDue()) hearer.changed(null)
            forgetsDeleted()
        }
        // Notices may be allowed since, or the server not have answered.
        push.look()
        due?.invoke()
        due = clock.after(OFTEN) { seen() }
    }
    private var due: (() -> Unit)? = null

    /** The app is not in front: nothing is asked by itself. */
    fun left() {
        due?.invoke()
        due = null
    }

    fun close() {
        isClosed = true
        left()
        if (there === this) there = null
        keeper?.run {
            seen(this@SignIn, false)
            if (hearer === copies) hearer = null
        }
        saver.closed(saves, isOver = activity.isFinishing)
        // Else Android has taken the window away, and there will be another one.
        if (activity.isFinishing) outside.cancel()
        if (outside.window === window) outside.window = null
        if (app.hearer === hearer) {
            app.hearer = null
            activity.getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(network)
        }
    }

    private fun tellServer() = telling.execute { app.account.revokeWaiting() }

    /**
     * `account.signOut`, with a network or without. [done]: nobody is signed in any more; the page goes to its sign-in by itself, and
     * [page] then takes away what is left. In a sign-in that is not finished it ends that alone. [changes]: what becomes of those that
     * only this device has; it is refused where there are any that the person has not given up.
     */
    fun signOut(keep: Boolean?, changes: Engine.Changes?, page: () -> Unit) =
        signOut(when (keep) { true -> SigningOut.Takes.NOTHING; false -> SigningOut.Takes.ALL; null -> SigningOut.Takes.ALL_BUT_TEXTS }, changes, page = page)

    /**
     * The app was ended before the engine had said whether something would be lost. It is asked now, before a page is open in which something could be
     * written that goes with the rest, and until then the person is signed in. True: [page] waits for it. That it was for everything is noted nowhere: it is
     * asked as for what they were shown.
     */
    fun goesOnLeaving(page: GoingOn.Page): Boolean {
        val takes = signingOut.unanswered
        when (goingOn.opens(takes != null, isAsking || leaving != null, page)) {
            GoingOn.Does.OPENS -> return false
            GoingOn.Does.WAITS -> {}
            GoingOn.Does.ASKS -> {
                isAsking = true
                signOut(takes!!, if (signingOut.discards) Engine.Changes.DISCARD else null, isResumed = true) {}
            }
        }
        return true
    }

    /** [isResumed]: a page is held until it is known, perhaps another window's by then. */
    private fun signOut(takes: SigningOut.Takes, changes: Engine.Changes?, isResumed: Boolean = false, page: () -> Unit): Bridge.Later {
        leaving?.let { return it }
        val later = Bridge.Later()
        leaving = later
        outside.cancel()
        val at = System.currentTimeMillis()
        // Not after what waits for the server: that may take a while.
        leaver.execute {
            var why: Refusal? = null
            var isOut = false
            try {
                app.leaves(true)
                val tell = app.leaveUnfinished { cookies.setCookie(origin.text, "$SESSION=; Path=/; Max-Age=0; Secure") }
                if (tell != null) {
                    // It ends that sign-in alone, and is not for whoever is there at the next start.
                    if (isResumed) signingOut.isRefused()
                    telling.execute(tell)
                    work { app.settle() }
                } else {
                    app.leaves(false)
                    val leaving = app.person()
                    // Before all else, as it may be refused. It may wait for the server, or for the person who looks for a place for files: until it is done
                    // they are signed in as before. A start of the app asks once more.
                    keeper?.let {
                        isAsking = true
                        // Nothing is noted where all is to stay: should the app be ended now, they are signed in as before.
                        if (changes != Engine.Changes.LEAVE) signingOut.wants(takes, changes?.isGivenUp == true, leaving, at)
                        try { it.leave(changes) } catch (e: Refusal) {
                            signingOut.isRefused()
                            throw e
                        }
                    }
                    app.leaves(true)
                    signingOut.begins(session(), takes, leaving, at)
                    try { app.leave(takes == SigningOut.Takes.NOTHING) } catch (e: IOException) {
                        signingOut.givesUp()
                        throw e
                    }
                    isOut = true
                    // Before anybody can sign in, and also without a network.
                    push.clear()
                    if (Places.areThere) SystemNotices.reminders(activity).clear(Place.ACCOUNT)
                    forgets()
                    cookies.setCookie(origin.text, "$SESSION=; Path=/; Max-Age=0; Secure")
                    cookies.flush()
                    // Another window may have taken the place of this one, as while the person looked for a place for files. That one clears then; without
                    // any, the next one does as it opens.
                    Handler(Looper.getMainLooper()).post {
                        val there = there
                        if (isResumed) goingOn.ends(isOut = true) else if (there === this) page() else if (there?.signingOut?.step == SigningOut.Step.CLEARING) there.clear()
                    }
                }
            } catch (_: IOException) { why = Refusal.failed() } catch (e: Refusal) { why = e }
            isAsking = false
            keeper?.left()
            app.leaves(false)
            // Not by [main]: this window may be closed by now, and another one's page waits.
            if (isResumed && !isOut) Handler(Looper.getMainLooper()).post { goingOn.ends(isOut = false) }
            main {
                leaving = null
                why?.let(later::refuse) ?: later.answer(null)
                tellServer()
            }
        }
        return later
    }
    private var leaving: Bridge.Later? = null

    /** A sign-in at a provider, in the browser over the app. */
    fun goOutside(way: AppSignIn.Way): Bridge.Later {
        val later = Bridge.Later()
        val asks = bridge().document
        outside.begin(way) { answer ->
            val isThere = !isGone && bridge().document === asks
            if (isThere) later.answer(answer)
            isThere
        }
        return later
    }

    @Suppress("DEPRECATION") private val saves = SystemSaver.Window(activity::startActivityForResult)

    private val window = object : Outside.Window {
        override fun open(url: String) = browser.open(url, origin.text + ProviderRequest.CALLBACK)
        override fun close() = browser.close()
        override fun after(milliseconds: Long, work: () -> Unit) = clock.after(milliseconds, work)
        override fun looksAgain() = looksAgain.invoke()
        override fun saysUnsupported() = unsupported()
    }

    /** The app is in front, or something is over it. */
    fun inFront(isInFront: Boolean) {
        if (!isInFront) return outside.left()
        outside.returned()
        if (late.take()) leaver.execute { if (app.isNobody()) main(saysLate) }
    }

    fun answered(request: Int, result: Int, data: Intent?) = saver.answered(request, result, data) || browser.answered(request, result, data) { address ->
        // An Auth Tab gives its address to the app that Android has started anew, too.
        if (address == null || outside.isOpen) outside.answered(address) else late.comes(address, outside, app)
    }

    /**
     * The account while the window shows the other place: whoever is signed in stays so, and their engine is open, sends what waits, and is
     * paused with the app. All that has to do with a page waits for the account's own.
     */
    class Behind(context: Context, origin: Origin, private val clock: Ticker) {
        private val app = shared(context, origin)
        private val system = context.getSystemService(ConnectivityManager::class.java)
        private val push = SystemPush.of(context)
        private var due: (() -> Unit)? = null
        private val network = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = look()
        }

        fun starts() = system.registerDefaultNetworkCallback(network)

        fun seen(isSeen: Boolean) {
            engines?.seen(this, isSeen)
            due?.invoke()
            due = null
            if (!isSeen) return
            look()
            due = clock.after(OFTEN) { seen(true) }
        }

        private fun look() {
            working.execute {
                try {
                    // First: the rest may wait for the server.
                    app.tellWho()
                    app.clearLeftover()
                } catch (_: IOException) {}
            }
            telling.execute { app.account.revokeWaiting() }
            push.look()
        }

        fun close() {
            seen(false)
            system.unregisterNetworkCallback(network)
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

        private const val SESSION = Cookie.SESSION

        /** How often it is looked whether the page's session has to be made anew. */
        private const val OFTEN = 5 * 60_000L

        // One for the whole app, not for each window: two would renew the same credential beside each other.
        @Volatile private var one: AppSignIn? = null
        private var link: AppServer? = null
        private var trips: Outside? = null
        private var engines: EngineKeeper? = null
        private var files: SystemSaver? = null
        /** That of the window that is there now. On the main thread. */
        @SuppressLint("StaticFieldLeak") // Until the window is closed.
        private var there: SignIn? = null
        /** A sign-out is under way in this process, and not one that an earlier one was ended in. */
        @Volatile private var isAsking = false
        private val goingOn = GoingOn()
        private val late = LateReturn(Origin(BuildConfig.ORIGIN).text, SystemClock::elapsedRealtime)
        /** Whether the app is to come to the front for this address: an open sign-in has asked for it and goes on with it, or none is open. */
        fun comes(address: String) = trips?.takes(address) == true || late.comes(address, trips, one)
        /** For a file of a space that is kept on this device. Null: there is no engine for the page that is there. */
        fun ofEngine(path: String) = engines?.answer("GET", path, emptyMap())

        /** Whether somebody is signed in, as `places.list` has it. True also where that cannot be said now. Not on the main thread: it reads the credential. */
        fun isSomebodyThere(context: Context, origin: Origin) = !shared(context, origin).isNobody()

        /** Who may see what was shared. Null: it cannot be said. Not on the main thread. */
        fun whoSeesShared(context: Context, origin: Origin) = shared(context, origin).person()

        /** Whose it is what is shared now. Not on the main thread. */
        fun ownerOfShared(context: Context, origin: Origin) = shared(context, origin).owner()

        /** Whose the account's notices are. A message starts the app without a window, and then only the credential is looked at. Not on the main thread. */
        fun whoIsPushed(context: Context, origin: Origin): Pushing.Sitting {
            val app = one
            val held = try { app?.account?.held() ?: vault(context.applicationContext, origin).read() } catch (_: IOException) { return Pushing.Sitting.Unknown }
            if (held.isLost) return Pushing.Sitting.Unknown
            if (held.refresh == null) return Pushing.Sitting.Nobody
            return Pushing.Sitting.Somebody(held.device ?: return Pushing.Sitting.Unknown, held.user, app?.account?.turn ?: 0)
        }

        /** `/api/app/push`, with the app's credential, once more where the server does not take that. Null: there was no answer. */
        fun asksForPush(context: Context, origin: Origin, user: String, method: String, body: Map<String, String>?): AppServer.Answer? {
            val app = shared(context, origin)
            var refused: String? = null
            repeat(2) {
                val token = (working.submit(Callable { app.token(user, refused) }).get() as? Engine.Token.Is)?.token ?: return null
                val json = if (body == null) emptyMap() else mapOf("Content-Type" to "application/json")
                val answer = try { link!!.send(method, "/api/app/push", Account.bearer(token) + json, body?.let { link!!.write(it).toByteArray() }) } catch (_: IOException) { return null }
                if (answer.status != 401) return answer
                refused = token
            }
            return null
        }

        private fun vault(context: Context, origin: Origin) = Vault(SealedFile(context.noBackupFilesDir, "sign-in", origin.text, KeystoreKeys))

        /** Asks the server, one after the other. */
        private val working = Executors.newSingleThreadExecutor()
        /** Tells the server what has ended here. Nothing waits for it. */
        private val telling = Executors.newSingleThreadExecutor()
        private val leaver = Executors.newSingleThreadExecutor()

        @Synchronized private fun shared(context: Context, origin: Origin): AppSignIn = one ?: run {
            val context = context.applicationContext
            val cookies = CookieManager.getInstance()
            val kept = context.getSharedPreferences("sign-in", Context.MODE_PRIVATE)
            val server = HttpServer(origin.text, Client.ours) { Dev.connect(context, it) }
            val jar = object : Jar {
                override val session get() = sessionIn(cookies.getCookie(origin.text))
                override fun set(cookie: String) = cookies.setCookie(origin.text, cookie)
                override fun keep() = cookies.flush()
            }
            val made = object : AppSignIn.Made {
                override var mark: String?
                    get() = kept.getString("made", null)
                    @SuppressLint("ApplySharedPref", "UseKtx") // The app may be ended the next moment.
                    set(value) { kept.edit().putString("made", value).commit() }
                override var entered: String?
                    get() = kept.getString("entered", null)
                    @SuppressLint("ApplySharedPref", "UseKtx")
                    set(value) { if (value != entered) kept.edit().putString("entered", value).commit() }
                override var at: Long
                    get() = kept.getLong("made-at", 0)
                    set(value) { kept.edit().putLong("made-at", value).apply() }
            }
            val account = Account(server, vault(context, origin), SystemClock::elapsedRealtime)
            AppSignIn(server, account, jar, made, SystemClock::elapsedRealtime).also {
                it.name = (Settings.Global.getString(context.contentResolver, "device_name") ?: Build.MODEL ?: "Android").take(80)
                one = it
                files = SystemSaver(context.contentResolver)
                link = server
                if (GoEngine.isHere) engines = engines(context, origin, it)
                val push = SystemPush.of(context)
                // It must not wait: who that is is read once more, there.
                it.follower = { who ->
                    engines?.isThere(who)
                    push.look()
                }
            }
        }

        private fun engines(context: Context, origin: Origin, app: AppSignIn): EngineKeeper {
            val kept = object : EngineKeeper.Kept {
                private val file = context.getSharedPreferences("engine", Context.MODE_PRIVATE)
                override var persons: Set<String>
                    get() = file.getStringSet("persons", null).orEmpty().toSet()
                    @SuppressLint("ApplySharedPref", "UseKtx") // The app may be ended the next moment.
                    set(value) { file.edit().putStringSet("persons", value).commit() }
                override var givenUp: Set<String>
                    get() = file.getStringSet("given-up", null).orEmpty().toSet()
                    @SuppressLint("ApplySharedPref", "UseKtx")
                    set(value) { if (value != givenUp) file.edit().putStringSet("given-up", value).commit() }
            }
            val people = object : EngineKeeper.People {
                override fun held() = app.account.held()
                override val turn get() = app.account.turn
                override fun token(person: String, refused: String?) = app.token(person, refused)
            }
            val clock = Handler(Looper.getMainLooper())
            val exports = Exports(File(context.noBackupFilesDir, "engine-files"), files!!)
            val calls = Executors.newCachedThreadPool()
            calls.execute(exports::clear)
            val keeper = EngineKeeper(
                GoEngine.Maker(context, origin.text, app.name) { Dev.connect(context, it) }, people, kept,
                steps = Executors.newSingleThreadExecutor(), calls = calls, asks = working, exports = exports,
                after = { milliseconds, work -> clock.postDelayed(work, milliseconds) }, report = { what, word -> Log.w(GoEngine.TAG, "$what: $word") },
            )
            val watch = NetworkWatch(keeper::metered, keeper::networkBack)
            context.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) = watch.available(network)
                override fun onCapabilitiesChanged(network: Network, now: NetworkCapabilities) = watch.says(
                    network,
                    isMetered = !now.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) && !now.hasCapability(NetworkCapabilities.NET_CAPABILITY_TEMPORARILY_NOT_METERED),
                    isGood = now.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
                )
                override fun onLost(network: Network) = watch.lost(network)
            })
            return keeper
        }

        fun namesIn(cookies: String?) = cookies.orEmpty().split(';').map { it.substringBefore('=').trim() }.filter { it.isNotEmpty() }

        /** The server's session in what the web view would send. With https its name has the prefix that ties it to the one host. */
        fun sessionIn(cookies: String?) = cookies?.split(';')?.map { it.trim() }
            ?.firstOrNull { it.startsWith("$SESSION=") }?.substringAfter('=')?.takeIf { it.isNotEmpty() }
    }
}
