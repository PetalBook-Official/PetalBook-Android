package app.petalbook.android

import java.util.concurrent.Executor
import java.util.concurrent.Executors
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalKeeperTest {
    private val log = mutableListOf<String>()
    private var isUsed = false
    private var fails: String? = null
    private var tries = 0
    private val engine = object : LocalEngine {
        override fun answer(method: String, path: String, headers: Map<String, String>, body: ByteArray?): Engine.Answer {
            fails?.let { throw Engine.Fault(it) }
            log += "$method $path"
            return Engine.Answer(200, emptyMap(), "".byteInputStream())
        }
        override fun pause() { log += "pause" }
        override fun resume() { log += "resume" }
    }
    private val maker = object : LocalEngine.Maker {
        override val isUsed get() = this@LocalKeeperTest.isUsed
        override fun open(): LocalEngine {
            tries++
            fails?.let { throw Engine.Fault(it) }
            log += "open"
            this@LocalKeeperTest.isUsed = true
            return engine
        }
    }
    private val steps = Executors.newSingleThreadExecutor()
    private val keeper = LocalKeeper(maker, steps, Executor { it.run() }) { what, word -> log += "$what: $word" }
    private fun settled() { steps.submit {}.get() }
    private fun did() = log.toList().also { log.clear() }

    @After fun ends() { steps.shutdown() }

    private fun reads(ofAccount: Boolean) = keeper.answer("GET", "/device/api/spaces", emptyMap(), ofAccount)?.status
    private fun writes(ofAccount: Boolean): Any? {
        var said: Any? = null
        keeper.write("PUT", "/device/api/x", emptyMap(), ByteArray(3), ofAccount) { result -> said = result.fold({ it.status }, { (it as Refusal).code }) }
        return said
    }

    @Test fun `an account's page makes nothing here before the person has`() {
        assertNull(reads(ofAccount = true))
        assertEquals("failed", writes(ofAccount = true))
        assertEquals(emptyList<String>(), did())
        assertEquals(200, reads(ofAccount = false))
        assertEquals(listOf("open", "GET /device/api/spaces"), did())
        assertEquals(200, reads(ofAccount = true))
        assertEquals(200, writes(ofAccount = true))
    }

    @Test fun `an account's page finds what was typed last, also of an app that was ended`() {
        isUsed = true
        keeper.seen(this, true)
        assertEquals(200, reads(ofAccount = true))
        assertEquals(listOf("open", "pause", "resume", "GET /device/api/spaces"), did())
        keeper.fold()
        assertEquals(200, reads(ofAccount = true))
        assertEquals(listOf("pause", "resume", "GET /device/api/spaces"), did())
    }

    @Test fun `it is paused while the app is not in front`() {
        keeper.seen(this, true)
        keeper.open {}
        settled()
        keeper.seen(this, false)
        settled()
        assertEquals(listOf("open", "pause"), did())
        // Another window comes before this one has gone.
        keeper.seen("other", true)
        keeper.seen(this, true)
        keeper.seen("other", false)
        settled()
        assertEquals(listOf("resume"), did())
    }

    @Test fun `one that does not open is said, and tried again`() {
        fails = "disk_full"
        var said: Result<Unit>? = null
        keeper.open { said = it }
        settled()
        assertEquals("disk_full", (said!!.exceptionOrNull() as Engine.Fault).word)
        assertNull(reads(ofAccount = false))
        assertEquals("failed", writes(ofAccount = false))
        log.clear()
        fails = null
        assertEquals(200, reads(ofAccount = false))
        assertEquals("open", did().first())
    }

    @Test fun `what a newer version of the app made is not tried again, and is said where the app starts in it`() {
        isUsed = true
        fails = "newer"
        var said = 0
        keeper.newer.hearer = { said++ }
        // An account's page only looks whether there is something.
        assertNull(reads(ofAccount = true))
        assertEquals(listOf(0, false), listOf(said, keeper.newer.take()))
        repeat(3) { assertNull(reads(ofAccount = false)) }
        assertEquals("failed", writes(ofAccount = false))
        assertEquals(listOf(1, true, false), listOf(said, keeper.newer.take(), keeper.newer.take()))
        var opens: Result<Unit>? = null
        keeper.open { opens = it }
        settled()
        assertEquals("newer", (opens!!.exceptionOrNull() as Engine.Fault).word)
        // The page that asked for them says it.
        assertEquals(listOf(1, false), listOf(said, keeper.newer.take()))
        assertEquals(1, tries)
        assertEquals(true, keeper.isNewer)
    }

    @Test fun `a request that fails is no answer, and the next one is`() {
        assertEquals(200, reads(ofAccount = false))
        fails = "closed"
        repeat(40) { assertEquals("failed", writes(ofAccount = false)) }
        fails = null
        assertEquals(200, writes(ofAccount = false))
    }
}
