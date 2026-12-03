package app.meshlink.transport

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.readBytes
import io.ktor.websocket.readText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Phone-to-hub transport: a WebSocket client to the desktop hub over Wi-Fi or a hotspot.
 * The hub appears as a single peer. After [connect], it reconnects with exponential backoff
 * (2 s up to 30 s) until [disconnect].
 */
class LanClientTransport(
    private val scope: CoroutineScope,
) : Transport, HubClient {

    private val httpClient = HttpClient(OkHttp) {
        engine {
            config { pingInterval(PING_INTERVAL_SECONDS, TimeUnit.SECONDS) }
        }
        install(WebSockets)
    }

    private val channel = Channel<TransportEvent>(Channel.UNLIMITED)
    private val session = AtomicReference<DefaultClientWebSocketSession?>(null)
    private val mutableConnectionState = MutableStateFlow<HubConnectionState>(HubConnectionState.Disconnected)
    private var connectionJob: Job? = null

    override val name: String = NAME

    override val events: Flow<TransportEvent> = channel.receiveAsFlow()

    override val connectionState: StateFlow<HubConnectionState> = mutableConnectionState.asStateFlow()

    /** Nothing to start: the link opens when the user calls [connect]. */
    override suspend fun start() = Unit

    override suspend fun send(peerId: String, bytes: ByteArray) {
        val current = session.get() ?: error("Not connected to the hub")
        current.send(Frame.Binary(true, bytes))
    }

    override suspend fun stop() {
        disconnect()
        httpClient.close()
    }

    override fun connect(address: String): Result<Unit> {
        val url = HubAddress.parse(address)
            ?: return Result.failure(IllegalArgumentException("\"$address\" is not a valid hub address"))
        disconnect()
        connectionJob = scope.launch { keepConnected(url) }
        return Result.success(Unit)
    }

    override fun disconnect() {
        connectionJob?.cancel()
        connectionJob = null
        mutableConnectionState.value = HubConnectionState.Disconnected
    }

    private suspend fun keepConnected(url: String) {
        var backoffMs = INITIAL_BACKOFF_MS
        while (true) {
            mutableConnectionState.value = HubConnectionState.Connecting(url)
            val failure = try {
                httpClient.webSocket(urlString = url) {
                    backoffMs = INITIAL_BACKOFF_MS
                    runSession(this, url)
                }
                "Hub closed the connection"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.message ?: e::class.simpleName ?: "Connection failed"
            }
            mutableConnectionState.value = HubConnectionState.WaitingToRetry(url, backoffMs, failure)
            delay(backoffMs)
            backoffMs = (backoffMs * 2).coerceAtMost(MAX_BACKOFF_MS)
        }
    }

    private suspend fun runSession(current: DefaultClientWebSocketSession, url: String) {
        session.set(current)
        mutableConnectionState.value = HubConnectionState.Connected(url)
        channel.trySend(TransportEvent.PeerConnected(HUB_PEER_ID, "Hub"))
        try {
            for (frame in current.incoming) {
                val bytes = when (frame) {
                    is Frame.Binary -> frame.readBytes()
                    is Frame.Text -> frame.readText().encodeToByteArray()
                    else -> null
                }
                if (bytes != null) channel.trySend(TransportEvent.Received(HUB_PEER_ID, bytes))
            }
        } finally {
            session.set(null)
            channel.trySend(TransportEvent.PeerDisconnected(HUB_PEER_ID))
        }
    }

    companion object {
        /** Transport name for LAN links. */
        const val NAME: String = "lan"

        private const val HUB_PEER_ID = "hub"
        private const val INITIAL_BACKOFF_MS = 2_000L
        private const val MAX_BACKOFF_MS = 30_000L
        private const val PING_INTERVAL_SECONDS = 15L
    }
}
