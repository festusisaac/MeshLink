@file:OptIn(ExperimentalCoroutinesApi::class)

package app.meshlink.runtime

import app.meshlink.data.KeyValueStorage
import app.meshlink.data.MessageArchive
import app.meshlink.engine.FakeTransport
import app.meshlink.model.AlertCategory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class MemoryStorage : KeyValueStorage {
    val files = mutableMapOf<String, String>()
    override fun read(name: String): String? = files[name]
    override fun write(name: String, content: String) {
        files[name] = content
    }

    override fun delete(name: String) {
        files.remove(name)
    }
}

class MeshRuntimeTest {

    private var idCounter = 0

    private fun TestScope.runtime(storage: KeyValueStorage) = MeshRuntime(
        storage = storage,
        createTransports = { listOf(FakeTransport()) },
        scope = backgroundScope,
        ioDispatcher = StandardTestDispatcher(testScheduler),
        clock = { START_TIME + testScheduler.currentTime },
        newId = { "id-${++idCounter}" },
        autosaveIntervalMs = AUTOSAVE_MS,
    )

    @Test
    fun startWithoutIdentityDoesNothing() = runTest {
        val runtime = runtime(MemoryStorage())

        assertFalse(runtime.start())
        assertNull(runtime.identity.value)
        assertNull(runtime.node.value)
    }

    @Test
    fun onboardingStartsTheNode() = runTest {
        val runtime = runtime(MemoryStorage())

        val identity = runtime.onboard("Ada").getOrThrow()

        assertEquals("Ada", identity.name)
        assertEquals(identity, assertNotNull(runtime.node.value).identity)
    }

    @Test
    fun identityAndMessagesSurviveARestart() = runTest {
        val storage = MemoryStorage()
        val first = runtime(storage)
        val identity = first.onboard("Ada").getOrThrow()
        val sent = assertNotNull(first.node.value).engine
            .sendAlert(AlertCategory.HEALTH, "Clinic open").getOrThrow()
        first.stop()

        val second = runtime(storage)
        assertTrue(second.start())

        assertEquals(identity, second.identity.value)
        assertEquals(listOf(sent), assertNotNull(second.node.value).engine.messages.value)
    }

    @Test
    fun autosaveWritesChangesAfterTheInterval() = runTest {
        val storage = MemoryStorage()
        val runtime = runtime(storage)
        runtime.onboard("Ada")
        val engine = assertNotNull(runtime.node.value).engine

        engine.sendAlert(AlertCategory.MARKET, "Fresh fish")
        runCurrent()
        assertTrue(MessageArchive(storage).load().isEmpty())

        advanceTimeBy(AUTOSAVE_MS + 1)
        runCurrent()
        assertEquals(1, MessageArchive(storage).load().size)
    }

    @Test
    fun renamingKeepsNodeIdAndRestartsNode() = runTest {
        val runtime = runtime(MemoryStorage())
        val before = runtime.onboard("Ada").getOrThrow()
        val firstNode = runtime.node.value

        val after = runtime.onboard("Ada L").getOrThrow()

        assertEquals(before.nodeId, after.nodeId)
        assertEquals("Ada L", assertNotNull(runtime.node.value).identity.name)
        assertTrue(firstNode !== runtime.node.value)
    }

    private companion object {
        const val START_TIME = 1_700_000_000_000L
        const val AUTOSAVE_MS = 5_000L
    }
}
