package app.petalbook.android

import java.io.InputStream

/** Core's engine for one person of the server: spaces that are kept on this device. What each does is said in `engine/bind`. A call waits until it is done. */
interface Engine {
    /** A word of `engine/bind`, and nothing of what it was about. */
    class Fault(val word: String) : Exception(word)

    /** What the app says when the engine asks for a token. */
    sealed interface Token {
        class Is(val token: String) : Token
        /** The server refused the sign-in for good. What it said of the copies is acted on, so nothing else may be passed on as this. */
        class Ended(val end: End) : Token
        /** Not now, for whatever other reason. */
        data object None : Token
    }

    /** What the server says as it ends a sign-in. [copies]: `keep`, `release` or `remove`, null where it does not say; [remove]: spaces that go in any case. */
    data class End(val reason: String, val copies: String? = null, val remove: List<String> = emptyList())

    /** [id]: on this device; [space]: on the server. [all]: everything that is said of it, to see whether that changed. */
    data class Space(val id: String, val space: String, val state: String, val unsent: Int, val all: String = "")

    /** An answer to the page. [body] is closed by whoever has it. */
    class Answer(val status: Int, val headers: Map<String, String>, val body: InputStream)

    fun answer(method: String, path: String, headers: Map<String, String>): Answer
    fun spaces(): List<Space>
    /** Does not wait for the copy. */
    fun keep(space: String)
    fun drop(id: String, sure: Boolean)

    // None of these waits.
    fun metered(isMetered: Boolean)
    fun networkBack()
    fun signedInAgain()
    fun inFront()
    fun inBackground()

    /** Deletes what is kept of the person, and closes the engine. After `left` they are gone too, but for files that go with the next engine; after another fault all is as it was. */
    fun signOut(changes: Changes?)
    fun close()

    /** What a sign-out does with changes that the server does not have: `changes` of `account.signOut`. Without it, `unsent` is said where there are any. */
    enum class Changes { SEND, DISCARD }

    interface Maker {
        /** [token] and [changed] are called on threads of the engine's. */
        fun open(person: String, isMetered: Boolean, token: (isFresh: Boolean) -> Token, changed: () -> Unit): Engine
        /** [Engine.signOut] for somebody whose engine is not open. */
        fun forget(person: String, changes: Changes?)
    }
}
