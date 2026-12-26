package app.petalbook.android

import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Who is signed in to the server on this device: Core's docs/api.md, "The sign-in of an app". The page never sees any of it.
 * What asks the server is called on one thread, one after the other ([AppSignIn]); a sign-out may come at any time from another.
 */
class Account(private val server: AppServer, private val vault: Vault, private val now: () -> Long) {
    sealed class Trouble : Exception() {
        /** No answer of the server's, or none that says anything of the sign-in. Nobody is signed out for it. */
        class Offline : Trouble()
        /** Sign in again. [end]: null where the server does not know the token, or nobody is signed in. */
        class Ended(val end: Engine.End?) : Trouble() {
            val reason get() = end?.reason
        }
    }

    class Tokens(val access: String, val refresh: String, val seconds: Long) {
        companion object {
            fun of(answer: AppServer.Answer): Tokens? {
                return Tokens(answer.text("access_token") ?: return null, answer.text("refresh_token") ?: return null, (answer.json?.get("expires_in") as? Number)?.toLong() ?: return null)
            }
        }
    }

    /** Another sign-in, or none: what was asked for the one before is not taken any more. Changes under [lock] only. */
    @Volatile var turn = 0
        private set
    val lock = Any()
    private var access: String? = null
    private var accessUntil = 0L
    /** The server does not know this one. It is kept, and tried again at the next start. */
    private var unknown: String? = null

    val client get() = "${server.origin}/oauth/clients/android"

    /** Throws an [IOException] where it cannot be said now, which is not "nobody". */
    fun held() = vault.read()
    private fun heldOrNull() = try { held() } catch (_: IOException) { null }
    val device get() = heldOrNull()?.device
    val user get() = heldOrNull()?.user
    val isSignedIn get() = heldOrNull()?.refresh != null

    /** Does [work] unless there was another sign-in, or a sign-out, since [turn]. */
    fun <T> during(turn: Int, work: () -> T): T? = synchronized(lock) { if (this.turn == turn) work() else null }

    // ---- The access token

    /** Good for some time yet. [refused]: one that the server did not take. */
    fun token(refused: String? = null): String {
        synchronized(lock) { access?.takeIf { it != refused && now() < accessUntil }?.let { return it } }
        return refresh()
    }

    private fun refresh(): String {
        val mine = turn
        val old = try { held().refresh } catch (_: IOException) { throw Trouble.Offline() }
        if (old == null || synchronized(lock) { old == unknown }) throw Trouble.Ended(null)
        val answer = try {
            server.form("/oauth/token", listOf("grant_type" to "refresh_token", "refresh_token" to old, "client_id" to client))
        } catch (_: IOException) { throw Trouble.Offline() }
        val tokens = if (answer.status == 200) Tokens.of(answer) else null
        synchronized(lock) {
            if (turn != mine) {
                // Signed out meanwhile: these are the newest of what is to be ended.
                if (tokens != null) refuse(tokens)
                throw Trouble.Offline()
            }
            if (tokens != null) {
                // Written first. The one before stays good until this one is used, so it does no harm when the app is ended before.
                try { vault.change { it.with(refresh = tokens.refresh) } } catch (_: IOException) { throw Trouble.Offline() }
                take(tokens)
                return tokens.access
            }
            if (answer.status != 400 || answer.error != "invalid_grant") throw Trouble.Offline()
            val reason = answer.text("petalbook_reason")
            access = null
            val end = reason?.let { Engine.End(it, answer.text("copies"), (answer.json?.get("remove") as? List<*>).orEmpty().filterIsInstance<String>()) }
            // What was said of the copies is kept with it: the engine may hear of it only after the next start.
            if (reason in final) try { vault.change { it.with(refresh = null, ended = end, leftover = if (it.user == null) Vault.UNKNOWN else it.leftover) } } catch (_: IOException) {}
            if (reason == null) unknown = old
            throw Trouble.Ended(end)
        }
    }

    private fun take(tokens: Tokens) {
        access = tokens.access
        // A little less, for the way to the server. By a clock that nobody sets.
        accessUntil = now() + (tokens.seconds - 30).coerceAtLeast(0) * 1000
    }

    // ---- The page's session

    /** A new session for the page, as the server sets the cookie. */
    fun session(): Cookie {
        var refused: String? = null
        repeat(2) {
            val token = token(refused)
            val answer = try { server.json("/api/app/session", headers = bearer(token)) } catch (_: IOException) { throw Trouble.Offline() }
            if (answer.status == 204) Cookie.session(answer.cookies)?.let { return it }
            if (answer.status == 403 && answer.error == "app_refused") throw Trouble.Ended(Engine.End("app_refused"))
            // Whether the sign-in is over is the refresh's to say.
            if (answer.status != 401 || answer.error?.startsWith("token_") != true) throw Trouble.Offline()
            refused = token
        }
        throw Trouble.Offline()
    }

    /** Asks the server whose sign-in this is, where it is not known yet. */
    fun identify(): String? {
        val mine = turn
        user?.let { return it }
        val answer = try { server.send("GET", "/api/session", bearer(token())) } catch (_: IOException) { return null } catch (_: Trouble) { return null }
        val id = (answer.json?.get("user") as? Map<*, *>)?.get("id") as? String ?: return null
        if (answer.status != 200) return null
        // The same person can come back as another device.
        during(mine) { try { vault.change { it.with(user = id, leftover = it.leftover.takeIf { of -> of != id }) } } catch (_: IOException) {} } ?: return null
        return id
    }

    // ---- Another sign-in, or none

    /** Throws an [IOException] where nothing could be kept now. */
    fun checkKeeps() = vault.change { it }

    /**
     * The end of a sign-in. The one before on this device ends, unless it is the same device that signed in again: the server
     * gives one id to one person only. [former]: a session of the page's own from before, which ends too. False: there was a
     * sign-out since [turn].
     */
    fun adopt(turn: Int, device: String, tokens: Tokens, former: String? = null): Boolean = during(turn) {
        vault.change { before ->
            val isSame = before.device == device
            val old = before.refresh.takeIf { !isSame }?.let { listOf(Vault.TOKEN + it) }.orEmpty()
            val replaced = if (isSame) null else before.user ?: Vault.UNKNOWN.takeIf { before.refresh != null }
            Vault.Held(device, before.user.takeIf { isSame }, tokens.refresh, Vault.both(before.leftover, replaced), before.revoke + old + listOfNotNull(former?.let { Vault.SESSION + it }))
        }
        changeTurn()
        take(tokens)
        true
    } ?: false

    /**
     * Nothing of what [whose] had stored is here any more. [by]: only if that is still the device that is signed in. Whoever left
     * meanwhile may have left something after it was cleared.
     */
    fun cleared(whose: String, by: String? = null) {
        fun Vault.Held.isIt() = leftover == whose && (by == null || refresh != null && device == by)
        try {
            // What only cannot be read now is not written over for this.
            if (held().run { isIt() && !isLost }) vault.change { if (it.isIt()) it.with(leftover = null) else it }
        } catch (_: IOException) {}
    }

    /** The end of a sign-in that nobody waits for any more: the server is told to forget it. */
    fun refuse(tokens: Tokens) {
        val token = Vault.TOKEN + tokens.refresh
        try { vault.change { it.with(revoke = it.revoke + token) } } catch (_: IOException) { untold.addIfAbsent(token) }
    }

    /** The page has a session of its own. [id]: whose, where the server has said it. */
    fun owned(id: String?) = vault.change {
        val whose = when (it.leftover) {
            null, Vault.OWN -> (id ?: Vault.OWN).takeIf { of -> of != it.user }
            else -> if (id == null || id == it.leftover) it.leftover else Vault.UNKNOWN
        }
        it.with(leftover = whose)
    }

    /**
     * Nobody is signed in here from now on, with a network or without. [revokeWaiting] tells the server. [session]: one
     * of the page's own, which no device has. [keep]: what the person has stored stays until somebody else signs in. Throws where the person could still be signed in after it.
     */
    fun signOut(session: String?, keep: Boolean = false) = synchronized(lock) {
        val ends = listOfNotNull(session?.let { Vault.SESSION + it })
        var known: Vault.Held? = null
        try {
            val held = held().also { known = it }
            // What cannot be read may be there again one day, and must not sign anybody in then.
            if (ends.isNotEmpty() || held.user != null || held.refresh != null || held.isLost) vault.change { it.left(keep).run { with(revoke = revoke + ends) } }
        } catch (_: IOException) {
            // The keystore does not answer. Out all the same: the server is told of the token once it does, of the session now or not at all.
            if (!vault.leave(keep)) known?.let { untold.addAllAbsent(it.left(keep).revoke) }
            untold.addAllAbsent(ends)
        }
        changeTurn()
    }

    private fun changeTurn() {
        turn++
        access = null
        unknown = null
    }

    /** What could not be written down to be ended. */
    private val untold = CopyOnWriteArrayList<String>()

    /** Tells the server of the sign-ins that ended here. Those it did not hear of stay for the next time. On a thread of its own. */
    @Synchronized fun revokeWaiting() {
        try {
            for (one in untold) if (isEnded(one)) untold -= one
            vault.recover()
            // One that the server says nothing of is not in the way of the others.
            for (one in held().revoke) if (isEnded(one)) vault.change { it.with(revoke = it.revoke - one) }
        } catch (_: IOException) {
            // Another time.
        }
    }

    private fun isEnded(one: String): Boolean {
        if (one.startsWith(Vault.TOKEN)) {
            val answer = server.form("/oauth/revoke", listOf("token" to one.removePrefix(Vault.TOKEN), "token_type_hint" to "refresh_token", "client_id" to client))
            // It says so whatever the token was.
            return answer.status == 200 && answer.json != null
        }
        val answer = server.json("/api/logout", headers = mapOf("Cookie" to "${Cookie.SESSION}=${one.removePrefix(Vault.SESSION)}", "Origin" to server.origin))
        // Or there is no such session.
        return answer.status == 204 || answer.status == 401 && answer.error != null
    }

    companion object {
        /** After these the token is of no use. After any other it is kept: the account or the app may be let in again. */
        private val final = setOf("device_signed_out", "expired", "reuse_detected", "replaced", "account_deleted", "device_wipe")

        fun bearer(token: String) = mapOf("Authorization" to "Bearer $token")
    }
}

/** A cookie as the server sets it. [seconds]: how long it holds. */
class Cookie(val value: String, val set: String, val seconds: Long?) {
    companion object {
        /** With https its name has the prefix that ties it to the one host. */
        const val SESSION = "__Host-petalbook_session"

        /** Null: none of them is a session, or it is one that ends. */
        fun session(all: List<String>): Cookie? {
            val set = all.lastOrNull { it.substringBefore('=').trim() == SESSION } ?: return null
            val value = set.substringBefore(';').substringAfter('=').trim().takeIf { it.isNotEmpty() } ?: return null
            val seconds = set.split(';').drop(1).firstOrNull { it.substringBefore('=').trim().equals("Max-Age", ignoreCase = true) }?.substringAfter('=')?.trim()?.toLongOrNull()
            return if (seconds != null && seconds <= 0) null else Cookie(value, set, seconds)
        }
    }
}
