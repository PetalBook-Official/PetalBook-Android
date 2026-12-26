package app.petalbook.android

import android.content.Context
import android.util.Log
import app.petalbook.go.bind.Answer
import app.petalbook.go.bind.App
import app.petalbook.go.bind.Bind
import app.petalbook.go.bind.Body
import app.petalbook.go.bind.Exchange
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.URL
import java.net.URLConnection

/** The engine as Core's library, which scripts/engine.sh builds. It is loaded with the first call. */
class GoEngine private constructor(private val engine: app.petalbook.go.bind.Engine) : Engine {
    override fun answer(method: String, path: String, headers: Map<String, String>): Engine.Answer = trying {
        val answer = engine.handle(method, path, Json.text(headers))
        Engine.Answer(answer.status.toInt(), words(Json.map(answer.header)), Stream(answer))
    }

    override fun spaces(): List<Engine.Space> = (Json.map(engine.state())?.get("spaces") as? List<*>).orEmpty().mapNotNull { one ->
        val space = one as? Map<*, *> ?: return@mapNotNull null
        Engine.Space(space["id"] as? String ?: return@mapNotNull null, space["space"] as? String ?: return@mapNotNull null, space["state"] as? String ?: return@mapNotNull null, (space["unsent"] as? Number)?.toInt() ?: 0, space.toString())
    }

    override fun keep(space: String) = trying { engine.keep(space) }
    override fun drop(id: String, sure: Boolean) = trying { engine.drop(id, sure) }
    override fun metered(isMetered: Boolean) = engine.metered(isMetered)
    override fun networkBack() = engine.networkBack()
    override fun signedInAgain() = engine.signedInAgain()
    override fun inFront() = engine.inFront()
    override fun inBackground() = engine.inBackground()
    override fun signOut(changes: Engine.Changes?) = trying { engine.signOut(word(changes)) }
    override fun close() = trying { engine.close() }

    /** The web view closes it, also when it does not want the rest. */
    private class Stream(private val answer: Answer) : InputStream() {
        private var piece = ByteArray(0)
        private var at = 0
        private var isOver = false

        private fun fill(most: Int): Boolean {
            if (at < piece.size) return true
            if (isOver) return false
            piece = try { answer.read(most.coerceIn(PIECE, MOST).toLong()) ?: ByteArray(0) } catch (_: Exception) { throw IOException("the answer broke off") }
            at = 0
            isOver = piece.isEmpty()
            return !isOver
        }

        override fun read() = if (fill(1)) piece[at++].toInt() and 0xff else -1
        override fun read(into: ByteArray, from: Int, count: Int): Int {
            if (count == 0) return 0
            if (!fill(count)) return -1
            val some = minOf(count, piece.size - at)
            piece.copyInto(into, from, at, at + some)
            at += some
            return some
        }
        override fun close() = answer.close()
    }

    /** What Go calls. Nothing may be thrown from what has no error to give back: that would end the app. */
    private class Host(private val connect: (URL) -> URLConnection, private val token: (Boolean) -> Engine.Token, private val changed: () -> Unit) : App {
        override fun token(isFresh: Boolean): String = when (val token = token.invoke(isFresh)) {
            is Engine.Token.Is -> Json.text(mapOf("token" to token.token))
            is Engine.Token.Ended -> Json.text(mapOf("ended" to mapOf("code" to token.end.reason, "copies" to token.end.copies.orEmpty(), "remove" to token.end.remove)))
            Engine.Token.None -> "{}"
        }
        override fun changed() = changed.invoke()
        override fun log(isError: Boolean, line: String) { Log.println(if (isError) Log.ERROR else Log.WARN, TAG, line) }
        override fun exchange(method: String, url: String, header: String, length: Long): Exchange {
            val request = EngineRequest(connect, method, url, words(Json.map(header)), length)
            return object : Exchange {
                override fun begin(body: Body): String = request.begin { body.read(PIECE.toLong()) ?: ByteArray(0) }.let { Json.text(mapOf("status" to it.status, "header" to it.headers)) }
                override fun read() = request.read()
                override fun stop() = request.stop()
            }
        }
    }

    class Maker(context: Context, private val origin: String, private val device: String, private val connect: (URL) -> URLConnection) : Engine.Maker {
        /** For all persons, each with a folder of their own in it. In no backup, and never taken to another device. */
        private val folder = File(context.noBackupFilesDir, "engine")
        private val temp = context.cacheDir

        private fun made() = folder.apply { if (!isDirectory && !mkdirs()) throw Engine.Fault("no folder") }.path

        override fun open(person: String, isMetered: Boolean, token: (isFresh: Boolean) -> Engine.Token, changed: () -> Unit): Engine {
            val options = mapOf(
                "dir" to made(), "origin" to origin, "person" to person, "device" to device, "version" to BuildConfig.VERSION_NAME, "engine" to BuildConfig.ENGINE,
                "bridge" to BRIDGE, "metered" to isMetered, "temp" to temp.path,
            )
            return trying { GoEngine(Bind.open(Json.text(options), Host(connect, token, changed))) }
        }

        override fun forget(person: String, changes: Engine.Changes?) = trying { Bind.forget(made(), origin, person, word(changes)) }
    }

    companion object {
        /** The version of the contract with the page: `shell.info`. */
        const val BRIDGE = 1
        const val TAG = "PetalBookEngine"
        private const val PIECE = 64 * 1024
        private const val MOST = 256 * 1024

        /** Whether this build keeps spaces. Then the library is in it, and Android installs it only on a device that the library is made for. */
        val isHere get() = BuildConfig.KEEPS_SPACES

        private fun word(changes: Engine.Changes?) = changes?.name?.lowercase().orEmpty()
        private fun words(map: Map<String, Any?>?) = map.orEmpty().entries.mapNotNull { (name, value) -> (value as? String)?.let { name to it } }.toMap()
        private fun <T> trying(work: () -> T): T = try { work() } catch (e: RuntimeException) { throw e } catch (e: Exception) { throw e as? Engine.Fault ?: Engine.Fault(e.message ?: "failed") }
    }
}
