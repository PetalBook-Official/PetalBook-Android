package app.petalbook.android

import java.io.File
import java.io.FilterInputStream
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
    data class Space(val id: String, val space: String, val state: String, val unsent: Int, val all: String = "", val name: String = "", val aside: Int = 0) {
        /** The server does not have all of it: changes, or texts that are kept beside it. */
        val isUnsent get() = unsent > 0 || aside > 0

        companion object {
            /** What `State` of `engine/bind` says. What cannot be read is a fault and not an empty list, which would say that nothing is unsent. */
            fun all(state: Map<String, Any?>?): List<Space> = (state?.get("spaces") as? List<*> ?: throw Fault("failed")).map { one ->
                val space = one as? Map<*, *>
                fun word(name: String) = space?.get(name) as? String ?: throw Fault("failed")
                fun number(name: String) = (space?.get(name) as? Number ?: throw Fault("failed")).toInt()
                Space(word("id"), word("space"), word("state"), number("unsent"), space?.get("all").toString(), word("name"), number("aside"))
            }
        }
    }

    /** An answer to the page. [body] is closed by whoever has it. */
    class Answer(val status: Int, val headers: Map<String, String>, val body: InputStream)

    /**
     * The body for a request with `Range`, as the web view wants it. It skips the bytes before the range by itself, as if it were always
     * given the whole, and a body that has only the part would lose its beginning, or end there. So they are said to be skipped, and stay.
     */
    class Part private constructor(body: InputStream) : FilterInputStream(body) {
        override fun skip(n: Long) = n.coerceAtLeast(0)
        /** 0 is "not known": of a length the web view would conclude that the range is not in it. */
        override fun available() = 0

        companion object {
            fun of(body: InputStream, asked: Map<String, String>) = if (asked.keys.any { it.equals("Range", ignoreCase = true) }) Part(body) else body
        }
    }

    /** [body]: all of it, null for none. After a fault something may have been written or not. */
    fun answer(method: String, path: String, headers: Map<String, String>, body: ByteArray? = null): Answer
    fun spaces(): List<Space>
    /** Does not wait for the copy. */
    fun keep(space: String)
    fun drop(id: String, sure: Boolean)
    /** Writes what of a copy is on this device alone to a new folder. Deletes nothing. */
    fun export(id: String, to: File)

    // None of these waits.
    fun metered(isMetered: Boolean)
    fun networkBack()
    fun signedInAgain()
    fun inFront()
    fun inBackground()

    /** Deletes what is kept of the person, and closes the engine. After `left` they are gone too, but for files that go with the next engine; after another fault all is as it was. [to]: a new folder for [Changes.EXPORT], which gets one for each copy, by its id. */
    fun signOut(changes: Changes?, to: File? = null)
    fun close()

    /** What a sign-out does with changes that the server does not have: `changes` of `account.signOut`. Without it, `unsent` is said where there are any. */
    enum class Changes {
        SEND, EXPORT,
        /** What the person was shown. `unsent` where that is not all that is here: then nothing was deleted. */
        DISCARD,
        /** From a person who was told that nothing can be shown: also an account that will never open again. For that one call, and never noted. */
        EVERYTHING,
        /** Everything stays as it is, for the next sign-in of the same account: of what [a newer version][Newer] made nothing goes. The engine is not asked, and knows no word for it. */
        LEAVE,
        ;
        /** The person has said "delete". */
        val isGivenUp get() = this == DISCARD || this == EVERYTHING
    }

    interface Maker {
        /** [token] and [changed] are called on threads of the engine's. */
        fun open(person: String, isMetered: Boolean, token: (isFresh: Boolean) -> Token, changed: () -> Unit): Engine
        /** [Engine.signOut] for somebody whose engine is not open, and never with [Changes.EXPORT]: what cannot be looked at first is not deleted. */
        fun forget(person: String, changes: Changes?)
    }
}
