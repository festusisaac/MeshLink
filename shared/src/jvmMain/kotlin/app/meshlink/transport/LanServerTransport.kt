package app.meshlink.transport

import app.meshlink.net.NetworkInfo
import app.meshlink.util.randomId
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.origin
import io.ktor.server.routing.routing
import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.pingPeriod
import io.ktor.server.websocket.timeout
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.readBytes
import io.ktor.websocket.readText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.seconds

/**
 * Desktop hub: a WebSocket server phones connect to over Wi-Fi or a hotspot.
 * Each WebSocket session is one peer. Frames may arrive as binary or text.
 */
class LanServerTransport(
    private val port: Int = HubAddress.DEFAULT_PORT,
) : Transport, HubServer {

    private val channel = Channel<TransportEvent>(Channel.UNLIMITED)
    private val sessions = ConcurrentHashMap<String, DefaultWebSocketServerSession>()
    private val mutableServerState = MutableStateFlow(HubServerState(port = port))
    private var server: EmbeddedServer<*, *>? = null

    override val name: String = NAME

    override val events: Flow<TransportEvent> = channel.receiveAsFlow()

    override val serverState: StateFlow<HubServerState> = mutableServerState.asStateFlow()

    override suspend fun start() {
        if (server != null) return
        try {
            // Built outside any CoroutineScope lambda: inside one, `embeddedServer` resolves to the
            // CoroutineScope extension, the server becomes a child job and `withContext` never returns.
            val created = embeddedServer(CIO, port = port) {
                install(WebSockets) {
                    pingPeriod = PING_PERIOD
                    timeout = PING_TIMEOUT
                }
                routing {
                    webSocket(HubAddress.PATH) { serveSession(this) }
                }
            }
            withContext(Dispatchers.IO) { created.startSuspend(wait = false) }
            server = created
            mutableServerState.update {
                it.copy(
                    isRunning = true,
                    urls = NetworkInfo.localIpv4Addresses().map { host -> HubAddress.urlFor(host, port) },
                    error = null,
                )
            }
        } catch (e: Exception) {
            mutableServerState.update { it.copy(isRunning = false, error = "Port $port unavailable: ${e.message}") }
            throw e
        }
    }

    override suspend fun send(peerId: String, bytes: ByteArray) {
        val session = sessions[peerId] ?: error("Phone $peerId is not connected")
        session.send(Frame.Binary(true, bytes))
    }

    override suspend fun stop() {
        val running = server ?: return
        server = null
        withContext(Dispatchers.IO) { running.stop(STOP_GRACE_MS, STOP_TIMEOUT_MS) }
        sessions.clear()
        mutableServerState.update { it.copy(isRunning = false, connectedClients = 0) }
    }

    /** Refreshes the list of hub URLs, e.g. after the user switches Wi-Fi or starts a hotspot. */
    fun refreshAddresses() {
        mutableServerState.update {
            it.copy(urls = NetworkInfo.localIpv4Addresses().map { host -> HubAddress.urlFor(host, port) })
        }
    }

    private suspend fun serveSession(session: DefaultWebSocketServerSession) {
        val peerId = randomId(byteCount = PEER_ID_BYTES)
        val remoteHost = session.call.request.origin.remoteHost
        sessions[peerId] = session
        updateClientCount()
        channel.trySend(TransportEvent.PeerConnected(peerId, "Phone at $remoteHost"))
        try {
            for (frame in session.incoming) {
                val bytes = when (frame) {
                    is Frame.Binary -> frame.readBytes()
                    is Frame.Text -> frame.readText().encodeToByteArray()
                    else -> null
                }
                if (bytes != null) channel.trySend(TransportEvent.Received(peerId, bytes))
            }
        } finally {
            sessions.remove(peerId)
            updateClientCount()
            channel.trySend(TransportEvent.PeerDisconnected(peerId))
        }
    }

    private fun updateClientCount() {
        mutableServerState.update { it.copy(connectedClients = sessions.size) }
    }

    companion object {
        /** Transport name for LAN links. */
        const val NAME: String = "lan"

        private const val PEER_ID_BYTES = 8
        private const val STOP_GRACE_MS = 500L
        private const val STOP_TIMEOUT_MS = 2_000L
        private val PING_PERIOD = 15.seconds
        private val PING_TIMEOUT = 30.seconds
    }
}
