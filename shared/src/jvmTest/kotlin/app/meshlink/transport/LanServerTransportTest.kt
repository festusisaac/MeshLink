package app.meshlink.transport

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LanServerTransportTest {

    @Test
    fun startReturnsReportsRunningAndStopReleasesThePort() = runBlocking {
        val transport = LanServerTransport(port = TEST_PORT)

        withTimeout(TIMEOUT_MS) { transport.start() }
        assertTrue(transport.serverState.value.isRunning)
        assertEquals(TEST_PORT, transport.serverState.value.port)

        withTimeout(TIMEOUT_MS) { transport.stop() }
        assertFalse(transport.serverState.value.isRunning)

        // The port is free again, so a second hub can start on it.
        val again = LanServerTransport(port = TEST_PORT)
        withTimeout(TIMEOUT_MS) { again.start() }
        assertTrue(again.serverState.value.isRunning)
        withTimeout(TIMEOUT_MS) { again.stop() }
    }

    private companion object {
        const val TEST_PORT = 18_080
        const val TIMEOUT_MS = 15_000L
    }
}
