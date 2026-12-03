package app.meshlink.transport

import kotlinx.coroutines.flow.StateFlow

/** Port and path the desktop hub listens on. */
object HubAddress {

    /** TCP port of the hub's WebSocket server. */
    const val DEFAULT_PORT: Int = 8080

    /** WebSocket route of the hub. */
    const val PATH: String = "/mesh"

    private val hostPattern = Regex("^[A-Za-z0-9.-]+$")
    private const val MAX_PORT = 65_535

    /** Builds the WebSocket URL for [host] and [port]. */
    fun urlFor(host: String, port: Int = DEFAULT_PORT): String = "ws://$host:$port$PATH"

    /**
     * Turns what a user typed into a hub URL. Accepts `192.168.43.120`, `192.168.43.120:9000`
     * or a full `ws://host:port/mesh` URL. Returns `null` if the input is not a usable address.
     */
    fun parse(input: String): String? {
        val withoutScheme = input.trim()
            .removePrefix("ws://")
            .removePrefix("http://")
            .substringBefore('/')
        if (withoutScheme.isEmpty()) return null
        val host = withoutScheme.substringBefore(':')
        val portText = withoutScheme.substringAfter(':', missingDelimiterValue = "")
        val port = if (portText.isEmpty()) DEFAULT_PORT else portText.toIntOrNull()
        val validPort = port != null && port in 1..MAX_PORT
        if (!hostPattern.matches(host) || !validPort) return null
        return urlFor(host, port)
    }
}

/** Connection state of a phone's link to the desktop hub. */
sealed interface HubConnectionState {

    /** Not connected and not trying. */
    data object Disconnected : HubConnectionState

    /** Opening a connection to [url]. */
    data class Connecting(val url: String) : HubConnectionState

    /** Linked to the hub at [url]. */
    data class Connected(val url: String) : HubConnectionState

    /** The last attempt failed with [reason]; the next one starts in [retryInMs]. */
    data class WaitingToRetry(val url: String, val retryInMs: Long, val reason: String) : HubConnectionState
}

/** A transport that can join a desktop hub over the local network (Android). */
interface HubClient {

    /** Current link state, for the Connect-to-Hub screen. */
    val connectionState: StateFlow<HubConnectionState>

    /**
     * Connects to the hub at [address] (see [HubAddress.parse]) and keeps reconnecting with
     * backoff until [disconnect]. Fails if the address is not valid.
     */
    fun connect(address: String): Result<Unit>

    /** Drops the hub link and stops reconnecting. */
    fun disconnect()
}

/**
 * Status of the desktop hub server.
 *
 * @property urls addresses phones can type to connect, one per local network interface.
 * @property connectedClients number of phones linked right now.
 */
data class HubServerState(
    val isRunning: Boolean = false,
    val port: Int = HubAddress.DEFAULT_PORT,
    val urls: List<String> = emptyList(),
    val connectedClients: Int = 0,
    val error: String? = null,
)

/** A transport that hosts the hub phones connect to (desktop). */
interface HubServer {

    /** Current server status, for the Hub screen. */
    val serverState: StateFlow<HubServerState>
}
