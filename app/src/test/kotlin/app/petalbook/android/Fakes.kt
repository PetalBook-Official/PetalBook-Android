package app.petalbook.android

import java.io.IOException

const val OURS = "https://app.petalbook.test"

/** Memory in place of the file, and what can go wrong with that. */
class Memory(var bytes: ByteArray? = null) : Sealed {
    var isBusy = false
    var refusesWrites = false
    var isUseless = false
    var isStuck = false
    var refusesWord = false
    override var left: Sealed.Left? = null
        set(value) { if (refusesWord) throw IOException("full"); field = value }
    val setAside = mutableListOf<ByteArray>()
    override fun aside(take: (ByteArray) -> Unit) { while (setAside.isNotEmpty()) { take(setAside.first()); setAside.removeAt(0) } }
    var onWrite: (() -> Unit)? = null
    /** What the file was after each write, as an app that is ended finds it. */
    val history = mutableListOf<ByteArray?>()
    override fun read(): ByteArray? {
        if (isBusy) throw IOException("busy")
        if (isUseless) throw Sealed.Useless()
        return bytes
    }
    override fun write(bytes: ByteArray) {
        if (isBusy || refusesWrites) throw IOException("busy")
        isUseless = false
        this.bytes = bytes
        history += bytes
        onWrite?.invoke()
    }
    override fun delete() {
        if (isStuck) throw IOException("stuck")
        bytes = null
        isUseless = false
    }
}

class Request(val method: String, val path: String, val headers: Map<String, String>, val body: String) {
    fun field(name: String) = Regex("\"$name\":\"([^\"]*)\"").find(body)?.groupValues?.get(1) ?: body.split('&').firstOrNull { it.startsWith("$name=") }?.substringAfter('=')?.let { java.net.URLDecoder.decode(it, "UTF-8") }
}

/** Answers as it is told, and notes what it was asked. */
class FakeServer : AppServer {
    override val origin = OURS
    val asked = mutableListOf<Request>()
    private val answers = mutableMapOf<String, ArrayDeque<(Request) -> AppServer.Answer>>()
    var refreshes = 0

    /** The last one that is given for a path is the answer from then on. */
    fun on(path: String, answer: (Request) -> AppServer.Answer) = apply { answers.getOrPut(path) { ArrayDeque() }.add(answer) }
    fun off(path: String) = apply { answers.remove(path) }
    fun to(path: String) = asked.filter { it.path.substringBefore('?') == path }

    override fun write(body: Map<String, String>) = body.entries.joinToString(",", "{", "}") { "\"${it.key}\":\"${it.value}\"" }
    override fun send(method: String, path: String, headers: Map<String, String>, body: ByteArray?): AppServer.Answer {
        val request = Request(method, path, headers, body?.decodeToString().orEmpty())
        asked += request
        val all = answers[path.substringBefore('?')] ?: throw IOException("no network")
        return (if (all.size > 1) all.removeFirst() else all.first())(request)
    }

    /** A server on which everything goes well. */
    fun works(user: String = "u1", device: String = "d1") = apply {
        for (path in listOf("/api/app/signin", "/api/app/signin/finish", "/oauth/token", "/api/app/session", "/api/session", "/oauth/revoke", "/api/logout", "/api/login")) off(path)
        on("/api/app/signin") { ok("secret" to "pbs_${asked.size}", "attempt" to "a${asked.size}") }
        on("/api/login") { ok(set = "signin-$user") }
        on("/api/app/signin/finish") { tokens(0, "device" to mapOf("id" to device, "name" to "Phone")) }
        on("/oauth/token") { tokens(++refreshes) }
        on("/api/app/session") { AppServer.Answer(204, null, listOf(cookie("page-$user-${to("/api/app/session").size}"))) }
        on("/api/session") { ok("user" to mapOf("id" to user)) }
        on("/oauth/revoke") { ok() }
        on("/api/logout") { AppServer.Answer(204) }
    }

    companion object {
        fun cookie(value: String) = "${Cookie.SESSION}=$value; Path=/; Max-Age=86400; HttpOnly; Secure; SameSite=Lax"
        fun ok(vararg json: Pair<String, Any?>, set: String? = null) = AppServer.Answer(200, mapOf(*json), listOfNotNull(set?.let(::cookie)))
        fun no(status: Int, error: String, vararg more: Pair<String, Any?>) = AppServer.Answer(status, mapOf("error" to error, *more))
        fun tokens(n: Int, vararg more: Pair<String, Any?>) = ok("access_token" to "access-$n", "refresh_token" to "pbr_$n", "expires_in" to 600, *more)
        fun refused(reason: String?) = no(400, "invalid_grant", *listOfNotNull(reason?.let { "petalbook_reason" to it }).toTypedArray())
    }
}

class FakeJar : Jar {
    override var session: String? = null
    val sets = mutableListOf<String>()
    var sees: () -> Unit = {}
    override fun set(cookie: String) {
        sees()
        sets += cookie
        session = cookie.substringAfter('=').substringBefore(';').ifEmpty { null }
    }
    override fun keep() {}
}

class FakeMade : AppSignIn.Made {
    override var mark: String? = null
    override var at = 0L
    override var entered: String? = null
}
