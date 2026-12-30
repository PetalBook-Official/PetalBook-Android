package app.petalbook.android

import java.io.IOException

/** The cookies of the page. */
interface Jar {
    val session: String?
    /** As the server sets it. */
    fun set(cookie: String)
    /** To the disk: the web view does it some 30 s late. */
    fun keep()
}

/**
 * The sign-in between the page, which draws it, and the server: Core's docs/design/apps.md §7.2, "Signing in". The page is told
 * what became of what it asked, and never a credential.
 *
 * What asks the server waits for it, and is called on one thread, one after the other: so there is never more than one renewal,
 * and none beside a sign-in that is ending. [answer] comes from the web view's threads, and a sign-out from any.
 */
class AppSignIn(private val server: AppServer, val account: Account, private val jar: Jar, private val made: Made, private val now: () -> Long) {
    /** The last session that the app made for the page: which, without being it, and when by the clock on the wall. */
    interface Made {
        var mark: String?
        var at: Long
        /** Which session is of a sign-in that is not finished. */
        var entered: String?
    }

    /** A sign-in that the server has begun. */
    class Attempt(val secret: String, val id: String, private val until: Long) {
        /** The last session that was made in it: the page is then the new person's. */
        @Volatile var session: String? = null
        /** The server's answer to its end is stored, and only the page's session is missing. */
        @Volatile var isAdopted = false
        fun holds(now: Long) = now < until
        /** The server still knows it, though no other is begun with it. */
        fun isKnown(now: Long) = now < until + 5 * 60_000
    }

    /** The server is asked to end a sign-in, and then knows the credential before it no more. */
    private class Ending(val of: Attempt, val session: String, val isPages: Boolean, val turn: Int, val until: Long) {
        var isAsked = false
        /** What the server gave, where it could not be stored yet. */
        var given: Given? = null
    }
    private class Given(val device: String, val tokens: Account.Tokens)

    /** To the page: a session was put into its cookies, or it is about somebody else now. */
    interface Hearer {
        /** Whether small writes of a sign-in are the app's to send. */
        fun carries(carries: Boolean)
        fun changed(user: String?)
        /** Who is there now, perhaps the same as before. Null: it cannot be said. Called in order. */
        fun isThere(who: Who?)
        /** What somebody else has stored in the page goes, but for text that no server has. [by]: who it is now. Said again until [Account.cleared]. */
        fun clears(whose: String, by: Who)
        /** The page's session is another one of the same person's. Called at once, on whatever thread it is. */
        fun replaced(old: String?, new: String)
    }
    @Volatile var hearer: Hearer? = null
    /** Hears what [Hearer.isThere] does, also while there is no window. It must not wait for anything: it is called under the account's lock. */
    @Volatile var follower: ((Who?) -> Unit)? = null

    private fun tell(who: Who?) {
        hearer?.isThere(who)
        follower?.invoke(who)
    }

    @Volatile var attempt: Attempt? = null
        private set(value) {
            val was = field != null
            field = value
            if (was != (value != null)) hearer?.carries(value != null)
        }
    /** The last session that was made in a sign-in, also after the server forgot that. */
    private var entered: String?
        get() = made.entered
        set(value) { made.entered = SigningOut.markOf(value) }
    /** A session of the page's own whose place that took. It outlives the attempt: another may follow. */
    @Volatile private var former: String? = null
    @Volatile private var isLeaving = false
    private var lost: Ending? = null
    /** Why the server let no sign-in begin. */
    private var refusal: String? = null
    /** The server has no sign-in for apps: the page's own session is all there is. */
    @Volatile var isPlain = false
        private set
    @Volatile private var renewAt: Long? = null

    /** What is in the page's cookies is of a sign-in that is not finished, not this account's. */
    val isBetween get() = jar.session.let { it != null && SigningOut.markOf(it) == entered }
    /** And that can still go on. */
    private val isEntering get() = isBetween && attempt?.session == jar.session

    /** The page's session, where it is neither the app's nor of a sign-in: one from before the app had its own. */
    fun ownSession() = jar.session?.takeIf { session -> SigningOut.markOf(session).let { it != entered && it != made.mark } }

    /** The [Account.turn] whose credential the server did not take when it was asked last. */
    @Volatile private var refusedIn: Int? = null

    /** Without asking the server. Null: a sign-in is not finished, or the keystore does not answer. */
    private fun who(): Who? {
        if (isBetween) return null
        if (ownSession() != null) return Who(Who.OWN)
        val held = try { account.held() } catch (_: IOException) { return null }
        if (held.refresh == null) return if (held.isLost) null else Who(Who.NOBODY)
        return Who(held.device ?: return null, held.user, held.user != null && (held.leftover == null || held.leftover == held.user), account.turn, refusedIn == account.turn)
    }

    /** Not on the main thread: it reads the credential. */
    fun whoIsThere() = synchronized(account.lock) { who() }

    /**
     * Who may see what was shared with them. Unlike [whoIsThere] it tells one session of the page's own from another, and somebody whose
     * credential cannot be read from nobody. Null: a sign-in is not finished, and the page may be anybody's. Not on the main thread.
     */
    fun person(): Who? = synchronized(account.lock) { if (isBetween) null else holder(jar.session) }

    /** Whose it is what is shared now. In a sign-in that is not finished: of who was signed in before it, and still is if it is given up. */
    fun owner(): Who = synchronized(account.lock) { if (isBetween) former?.let(::ownOf) ?: holder(null) else holder(jar.session) }

    /** [session]: the page's, where it is not of a sign-in. */
    private fun holder(session: String?): Who {
        if (session != null && session == ownSession()) return ownOf(session)
        val mark = SigningOut.markOf(session)
        val unnamed = Who(mark?.let(Who::ofSession) ?: Who.UNKNOWN, session = mark)
        val held = try { account.held() } catch (_: IOException) { return unnamed }
        if (held.isLost) return unnamed
        // Ended by the server, they are still the last who was here: they did not sign out.
        val isEnded = held.refresh == null
        if (isEnded && (held.user == null && held.ended == null || held.ended?.reason == DELETED)) return Who(Who.NOBODY)
        return Who(held.device ?: return unnamed, held.user, turn = account.turn, isRefused = isEnded || refusedIn == account.turn, session = mark)
    }

    private fun ownOf(session: String) = SigningOut.markOf(session).let { mark -> Who(Who.ownOf(mark), noted?.takeIf { it.mark == mark }?.user, session = mark) }

    /** Whose account is no more, as the server said when it ended their sign-in here. Not on the main thread. */
    fun deleted(): Who? {
        val held = try { account.held() } catch (_: IOException) { return null }
        return if (held.refresh == null && held.ended?.reason == DELETED) Who(held.device ?: Who.UNKNOWN, held.user) else null
    }

    /** Says who is there. Not on the main thread: it reads the credential. */
    fun tellWho() = synchronized(account.lock) { tell(who()) }

    /** Says it before anything that follows from [work] is heard of. */
    private fun <T> telling(work: () -> T): T = try { work() } finally { tellWho() }

    @Volatile private var isBeginning = false

    /** One that the page can still go on with. */
    val isOpen get() = isBeginning || attempt?.let { it.isKnown(now()) && !it.isAdopted } == true

    /** Whether nobody is signed in, by what is known here: the server is not asked. False also where that cannot be said now. */
    fun isNobody(): Boolean {
        val held = try { account.held() } catch (_: IOException) { return false }
        // With a damaged file the page goes on while its session holds.
        return held.refresh == null && ownSession() == null && !(held.isLost && jar.session != null && !isBetween)
    }

    // ---- Beginning

    /** `account.signIn`. [again]: the server no longer knows the one that is open. */
    fun begin(again: Boolean): Map<String, Any?> {
        if (again) drop()
        return when (val begun = open()) {
            is Begun.Open -> result("ok")
            // The page goes on by itself, as it did before there was this.
            is Begun.Refused -> if (isPlain) result("ended") else begun.code?.let { mapOf("result" to "refused", "code" to it) } ?: result("offline")
        }
    }

    sealed interface Begun {
        class Open(val attempt: Attempt) : Begun
        /** [code]: null where the server did not answer, or may answer something else soon. */
        class Refused(val code: String?) : Begun
    }

    private fun drop() { attempt = null }

    private fun open(): Begun {
        attempt?.let { if (it.holds(now()) && !it.isAdopted) return Begun.Open(it) }
        val turn = account.turn
        isBeginning = true
        try { return opened(turn) } finally { isBeginning = false }
    }

    private fun opened(turn: Int): Begun {
        val begun = start(emptyMap(), null)
        refusal = (begun as? Begun.Refused)?.code
        isPlain = refusal == "not_found"
        if (begun is Begun.Open) account.during(turn) { attempt = begun.attempt } ?: return Begun.Refused(null)
        return begun
    }

    private fun start(more: Map<String, String>, token: String?): Begun {
        // The server gives it 30 minutes. One that ends while the person types is of no use.
        val until = now() + 25 * 60_000
        val body = mapOf("client" to "android", "os" to "android", "deviceName" to name) + more + (if (token == null) account.device else null)?.let { mapOf("device" to it) }.orEmpty()
        val answer = try { server.json("/api/app/signin", body, token?.let(Account::bearer).orEmpty()) } catch (_: IOException) { return Begun.Refused(null) }
        val secret = answer.text("secret")
        val id = answer.text("attempt")
        return if (answer.status == 200 && secret != null && id != null) Begun.Open(Attempt(secret, id, until)) else Begun.Refused(codeOf(answer))
    }

    /** What the server calls this device in the person's list. */
    var name = "Android"

    // ---- The page's requests while a sign-in is open

    /**
     * Sends a request of the page's that makes or needs a session of the sign-in, with the secret, which the page is not told.
     * Null: it is none of the app's business, and the web view sends it as any other. Never one that makes a session: without the
     * secret that would be a browser's, which belongs to no device. The page then begins once more, as it does when the server says this.
     */
    fun answer(method: String, path: String, query: String?, headers: Map<String, String>, body: ByteArray?): AppServer.Answer? {
        if (!Route.isSignIn(method, path)) return null
        val attempt = attempt
        val isRead = method == "GET"
        if (attempt == null || !isRead && body == null) return if (isRead || isPlain || path !in Route.makesSession) null else expired()
        val sent = headers.filterKeys { it.lowercase() !in own } + mapOf("Origin" to server.origin, SECRET to attempt.secret) + jar.session?.let { mapOf("Cookie" to "${Cookie.SESSION}=$it") }.orEmpty()
        val turn = account.turn
        val answer = server.send(method, path + query?.let { "?$it" }.orEmpty(), sent, body)
        // The server follows none here, and neither does the app.
        if (answer.status in 300..399) throw IOException("a redirect")
        if (answer.status == 409 && answer.error == "signin_expired") {
            // After its own restart, for one. A read is just made without the secret; the rest the page has to ask for again.
            forget(attempt)
            if (isRead) return null
        }
        synchronized(account.lock) {
            // Nobody is signed in by an answer that comes after a sign-out, or after this sign-in was left.
            if (account.turn != turn || this.attempt !== attempt && answer.cookies.isNotEmpty()) throw IOException("too late")
            val session = Cookie.session(answer.cookies)
            if (session != null) {
                // Before it is there: nothing of the one before may be asked for with it.
                tell(null)
                former = former ?: ownSession()
                attempt.session = session.value
                entered = session.value
            }
            answer.cookies.forEach(jar::set)
        }
        if (answer.cookies.isNotEmpty()) {
            jar.keep()
            tellWho()
        }
        return answer
    }

    private fun expired(): AppServer.Answer {
        val json = mapOf("error" to "signin_expired")
        return AppServer.Answer(409, json, headers = mapOf("Content-Type" to "application/json", API to "1"), body = server.write(json).toByteArray())
    }

    private fun forget(attempt: Attempt) = synchronized(account.lock) { if (this.attempt === attempt && !attempt.isAdopted) drop() }

    // ---- The end of it

    /** `signin.finish`. */
    fun finish(): Map<String, Any?> = telling { ends() }

    private fun ends(): Map<String, Any?> {
        if (!settled()) return failed(null)
        val now = attempt
        if (now == null || !now.isAdopted && (now.session == null || now.session != jar.session)) {
            // By itself, or the app has brought it to its end meanwhile.
            return if (jar.session != null && !isBetween && (isPlain || ownSession() == null && account.isSignedIn)) result("done") else failed(refusal ?: "signin_expired")
        }
        if (!now.isAdopted) take(Ending(now, now.session!!, true, account.turn, until()))?.let { return it }
        if (attempt !== now) return failed("signin_expired")
        // Asked for again when this fails: the page keeps the session of the sign-in until it has the other.
        val turn = account.turn
        val session = try { account.session() } catch (_: Account.Trouble) { return failed(null) }
        if (!show(session, turn) { attempt === now }) return failed("signin_expired")
        account.user?.let { hearer?.changed(it) }
        return result("done")
    }

    /** The page goes on with a session of the account's, and with nothing of somebody else. */
    private fun show(session: Cookie, turn: Int, isWanted: () -> Boolean): Boolean {
        account.during(turn) {
            if (isLeaving || !isWanted()) return@during null
            hearer?.replaced(jar.session, session.value)
            jar.set(session.set)
            entered = null
            // The page has what a sign-in that came only half to its end still lacked.
            if (attempt?.isAdopted == true) drop()
            made.mark = SigningOut.markOf(session.value)
            made.at = System.currentTimeMillis()
            plan(session.seconds)
        } ?: return false
        refusedIn = null
        jar.keep()
        clearLeftover()
        return account.turn == turn
    }

    /** The page's own session that the server was asked about, and whose it is. */
    private class Noted(val mark: String?, val user: String?)
    @Volatile private var noted: Noted? = null

    /** Remembers who the page's own session is of, so that what they have stored goes when somebody else signs in to the app. */
    fun noteOwn() {
        val session = ownSession() ?: return
        val mark = SigningOut.markOf(session)
        if (mark == noted?.mark) return
        try {
            // At once: later the session may be over, and nobody can say it any more.
            account.owned(null)
            val answer = server.send("GET", "/api/session", mapOf("Cookie" to "${Cookie.SESSION}=$session"))
            if (answer.status != 200) return
            val user = (answer.json?.get("user") as? Map<*, *>)?.get("id") as? String
            user?.let(account::owned)
            noted = Noted(mark, user)
        } catch (_: IOException) {}
    }

    /** Until it is done: the app may have been ended in the middle. */
    fun clearLeftover() {
        // Not of whoever the page is now.
        if (isBetween || ownSession() != null) return
        // While the end of a sign-in is open, the credential must not be used.
        if (lost == null && account.isSignedIn && account.user == null) account.identify()
        tellWho()
        val held = try { account.held() } catch (_: IOException) { return }
        if (held.refresh != null && held.device != null && held.user != null && held.leftover != null && held.leftover != held.user) hearer?.clears(held.leftover, Who(held.device, held.user, turn = account.turn))
    }

    private fun until() = now() + 55_000

    /** Nothing is open that makes the stored credential useless. Else that must not be tried: its refusal would look like the end. */
    private fun settled(): Boolean {
        val ending = lost ?: return true
        val isLate = now() >= ending.until
        if (!isLate || ending.given != null) take(ending) else lost = null
        val given = ending.given
        // Not to be kept, it seems. But of the device that is signed in, these are the only tokens that are still good.
        if (isLate && lost != null && given != null && ending.isPages && !(account.isSignedIn && given.device == account.device)) {
            lost = null
            forget(ending.of)
            account.refuse(given.tokens)
        }
        return lost == null
    }

    /**
     * Has the server end the sign-in, and stores what it gives before anything else. Null: that is done; else what the page is told.
     * The server says the same again within a minute, so an answer that was lost is asked for again before all else.
     */
    private fun take(ending: Ending): Map<String, Any?>? {
        ending.given?.let { return store(ending, it) }
        // The server makes a device with its answer: not for one that could not be kept.
        if (!ending.isAsked) try { account.checkKeeps() } catch (_: IOException) { return failed(null) }
        ending.isAsked = true
        val headers = mapOf(SECRET to ending.of.secret, "Cookie" to "${Cookie.SESSION}=${ending.session}", "Origin" to server.origin)
        fun ask() = try {
            // Anything but these is of something on the way, or will be another one later.
            server.json("/api/app/signin/finish", headers = headers).takeIf { if (it.status == 200) deviceOf(it) != null && Account.Tokens.of(it) != null else codeOf(it) != null }
        } catch (_: IOException) { null }
        val answer = ask() ?: ask()
        lost = if (answer == null) ending else null
        if (answer == null) return failed(null)
        if (answer.status == 200) return store(ending, Given(deviceOf(answer)!!, Account.Tokens.of(answer)!!))
        val needs = answer.text("needs")
        if (answer.status == 409 && answer.error == "signin_unfinished" && needs != null) {
            // Only what is named: the rest is not for the page.
            return mapOf("needs" to needs) + listOf("layer", "termsUrl", "privacyUrl", "version").mapNotNull { name -> (answer.json?.get(name) as? String)?.let { name to it } }
        }
        val code = codeOf(answer)
        return failed(if (code == "forbidden") "different_account" else code)
    }

    private fun store(ending: Ending, given: Given): Map<String, Any?>? {
        val isWanted = !ending.isPages || attempt === ending.of
        // Of the device that is signed in, these are the only tokens that are still good.
        val isTaken = (isWanted || account.isSignedIn && given.device == account.device) && try {
            adopt(ending, given.device, given.tokens)
        } catch (_: IOException) {
            ending.given = given
            lost = ending
            return failed(null)
        }
        lost = null
        if (isTaken) return null
        account.refuse(given.tokens)
        return failed("signin_expired")
    }

    /** In one step with what follows from it: a sign-out at this moment ends all of it, or none. */
    private fun adopt(ending: Ending, device: String, tokens: Account.Tokens) = synchronized(account.lock) {
        val isPages = ending.isPages && attempt === ending.of
        if (!account.adopt(ending.turn, device, tokens, former.takeIf { isPages })) return false
        if (isPages) {
            ending.of.isAdopted = true
            // The server has ended the session that the page still has. It is this account's now: a sign-out ends the account, and
            // whatever comes first, the page's next try or the app itself, puts the real one in its place.
            entered = null
            former = null
            made.mark = SigningOut.markOf(ending.session)
            made.at = 0
            renewAt = now()
        }
        // Before the page has a session of theirs: nothing of the one before may be asked for with that.
        tellWho()
        true
    }

    private fun deviceOf(answer: AppServer.Answer) = ((answer.json?.get("device") as? Map<*, *>)?.get("id") as? String)?.takeIf { it.isNotEmpty() }

    // ---- Renewing

    /** `account.renew`: `ok`, `ended` or `offline`. */
    fun renew(): String = telling { renews() }

    private fun renews(): String {
        if (!settled()) return "offline"
        if (isEntering || isLeaving) return "ended"
        val turn = account.turn
        val session = try { account.session() } catch (e: Account.Trouble) {
            if (e is Account.Trouble.Ended) refusedIn = turn
            return if (e is Account.Trouble.Ended && account.turn == turn) "ended" else if (account.turn != turn) "ended" else "offline"
        }
        return if (show(session, turn) { !isEntering }) "ok" else "ended"
    }

    /** Pictures and streams of events do not ask for a renewal, so the session never gets as old as it may. */
    private fun plan(seconds: Long?) {
        val life = (seconds ?: DAY).coerceIn(0, DAY) * 1000
        renewAt = now() + if (life > 8 * HOUR) life - 4 * HOUR else life / 2
    }

    /** By itself, when it is time. True: the server has ended the sign-in. */
    fun renewIfDue(): Boolean {
        // A session that the page got by itself is left as it is until the server ends it.
        if (!account.isSignedIn || isBetween || ownSession() != null) return false
        val at = renewAt ?: run {
            // From before this start. The clock may have been set since: rather once too often.
            val age = System.currentTimeMillis() - made.at
            if (jar.session != null && age in 0..20 * HOUR) (now() + 20 * HOUR - age).also { renewAt = it } else now()
        }
        if (now() < at) return false
        return when (renew()) {
            "ended" -> !account.isSignedIn
            "offline" -> { renewAt = now() + 5 * 60_000; false }
            else -> false
        }
    }

    /** For the engine of [person]. [refused]: one that the server did not take. */
    fun token(person: String, refused: String?): Engine.Token {
        // While the end of a sign-in is open the credential may be of no use, and its refusal would look like the end.
        if (!settled()) return Engine.Token.None
        val turn = account.turn
        val held = try { account.held() } catch (_: IOException) { return Engine.Token.None }
        if (held.user != person) return Engine.Token.None
        if (held.refresh == null) return held.ended?.let { Engine.Token.Ended(it) } ?: Engine.Token.None
        val answer = try { Engine.Token.Is(account.token(refused)) } catch (e: Account.Trouble) {
            if (e is Account.Trouble.Ended) {
                if (account.turn == turn) refusedIn = turn
                tellWho()
            }
            (e as? Account.Trouble.Ended)?.end?.let { Engine.Token.Ended(it) } ?: Engine.Token.None
        }
        return if (account.turn == turn) answer else Engine.Token.None
    }

    // ---- Signing out

    /** `account.signOut`: from any thread. [keep]: texts stay, and with them all that is stored. Throws where the person could still be signed in after it. What the page has is the caller's to clear. */
    fun leave(keep: Boolean = false) {
        synchronized(account.lock) {
            // Where the token cannot be read any more, at least the page's session ends.
            val isLost = try { account.held().isLost } catch (_: IOException) { false }
            account.signOut(if (isLost) jar.session else ownSession(), keep)
            drop()
            entered = null
            former = null
            made.mark = null
            renewAt = null
        }
        tellWho()
    }

    /** Holds back what would put a session into the page while it is being left. */
    fun leaves(leaving: Boolean) { isLeaving = leaving }

    /** Ends the sign-in that is not finished, and that alone. What to tell the server of it; null: there is none, so [leave]. */
    fun leaveUnfinished(remove: () -> Unit): (() -> Unit)? {
        val (left, session) = synchronized(account.lock) {
            if (!isBetween) return null
            // First, so that an end of it that is on its way is not taken.
            val left = attempt
            val session = jar.session
            drop()
            entered = null
            // Who was signed in by a session of the page's own is so again. How long it holds is the server's to say.
            val former = former
            this.former = null
            if (former != null) jar.set("${Cookie.SESSION}=$former; Path=/; Max-Age=${30 * DAY}; Secure; HttpOnly; SameSite=Lax") else remove()
            left to session
        }
        jar.keep()
        tellWho()
        return {
            if (session != null) try {
                server.json("/api/logout", headers = mapOf("Cookie" to "${Cookie.SESSION}=$session", "Origin" to server.origin) + left?.let { mapOf(SECRET to it.secret) }.orEmpty())
            } catch (_: IOException) {}
        }
    }

    /** Ends what the server could not be told of. */
    fun settle() = telling { settled(); Unit }

    // ---- A provider, in the system's browser

    /** [tenant] or [link]: of the device that is signed in. [isAgain]: the person who is signed in proves who they are. */
    data class Way(val provider: String, val address: String? = null, val invite: String? = null, val link: String? = null, val tenant: String? = null, val isAgain: Boolean = false) {
        val isOfDevice get() = isAgain || link != null
    }

    class Asked(val way: Way, val attempt: Attempt, val turn: Int, val request: ProviderRequest)

    /** What to open, or why not. */
    fun ask(way: Way): Pair<Asked?, String?> {
        val begun: Begun
        if (way.isOfDevice) {
            if (!settled()) return null to null
            begun = try { start(listOfNotNull(way.tenant?.let { "tenant" to it }, way.link?.let { "link" to it }).toMap(), account.token()) } catch (e: Account.Trouble) {
                Begun.Refused(if (e is Account.Trouble.Offline) null else "unauthenticated")
            }
        } else begun = open()
        return when (begun) {
            is Begun.Refused -> null to begun.code
            is Begun.Open -> Asked(way, begun.attempt, account.turn, ProviderRequest(server.origin, begun.attempt.id, way.provider, way.address, way.invite)) to null
        }
    }

    /**
     * The person closed it, or took too long. The server may have forgotten the attempt, and what it shows then looks like any
     * page that is closed: the next way in begins another, unless somebody is already in this one.
     */
    fun givesUp(asked: Asked, evenEntered: Boolean = false) = synchronized(account.lock) {
        if (!asked.way.isOfDevice && attempt === asked.attempt && (evenEntered || asked.attempt.session == null)) drop()
    }

    /** What came back, for the page. */
    fun back(asked: Asked, code: String, isOver: () -> Boolean): Map<String, Any?> {
        val way = asked.way
        if (!way.isOfDevice && attempt !== asked.attempt) return failed("expired")
        val answer = try {
            server.json("/api/app/signin/code", mapOf("code" to code, "verifier" to asked.request.verifier), mapOf(SECRET to asked.attempt.secret))
        } catch (_: IOException) { return failed(null) }
        if (isOver() || isLeaving || account.turn != asked.turn) return result("canceled")
        if (answer.status != 204) {
            val why = if (answer.error == "signin_failed") answer.text("code") else codeOf(answer)
            if (why != "signin_expired") return failed(why)
            givesUp(asked, evenEntered = true)
            return failed("expired")
        }
        if (way.link != null || way.tenant != null) return result("signedIn")
        val cookie = Cookie.session(answer.cookies) ?: return failed(null)
        if (way.isAgain) return proved(asked, cookie)
        account.during(asked.turn) {
            if (attempt !== asked.attempt) return@during null
            tell(null)
            former = former ?: ownSession()
            asked.attempt.session = cookie.value
            entered = cookie.value
            jar.set(cookie.set)
        } ?: return failed("expired")
        jar.keep()
        tellWho()
        return result("signedIn")
    }

    /** The same person on the same device. The page keeps its session until there is the new one. */
    private fun proved(asked: Asked, cookie: Cookie): Map<String, Any?> {
        take(Ending(asked.attempt, cookie.value, false, asked.turn, until()))?.let { return failed(it["code"] as? String ?: if ("needs" in it) "signin_unfinished" else null) }
        val turn = account.turn
        val session = try { account.session() } catch (_: Account.Trouble) { return failed(null) }
        return if (show(session, turn) { true }) result("signedIn") else result("canceled")
    }

    companion object {
        /** The header with the secret of a sign-in. The page is not told of it, and cannot set it. */
        const val SECRET = "PetalBook-Signin"
        /** Of the app's own script: which body belongs to a request. */
        const val BODY = "PetalBook-Body"
        /** What the page knows an answer of the API by. Any other says nothing to it, and it would not know whether something was made. */
        private const val API = "PetalBook-API"
        private const val DELETED = "account_deleted"
        private const val HOUR = 3_600_000L
        private const val DAY = 86_400L

        /** What the page says of these is not passed on. */
        private val own = setOf("origin", "cookie", "host", "authorization", "accept-encoding", "content-length", "connection", SECRET.lowercase(), BODY.lowercase())

        fun result(result: String): Map<String, Any?> = mapOf("result" to result)
        fun failed(code: String?): Map<String, Any?> = listOfNotNull("result" to "failed", code?.let { "code" to it }).toMap()

        /** Only a refusal that will stay one has a code. */
        private fun codeOf(answer: AppServer.Answer) = if (answer.status == 426) tooOld(answer.error) else answer.error.takeIf { answer.status in 400..499 && answer.status != 429 }
        /** Core's docs/api.md, "An app that is too old": a word that is not known yet means the app too. */
        private fun tooOld(code: String?) = if (code == "interface_too_old") code else "client_too_old"
    }
}
