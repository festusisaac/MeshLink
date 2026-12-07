package app.meshlink.transport

import android.content.Context
import app.meshlink.model.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionOptions
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionType
import com.google.android.gms.nearby.connection.ConnectionsClient
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.concurrent.ConcurrentHashMap

/**
 * Phone-to-phone transport over Google Nearby Connections (Bluetooth, BLE and Wi-Fi, chosen by
 * Nearby). Advertises and discovers at the same time and connects to every MeshLink device it
 * finds, with no user prompts.
 *
 * To avoid two connections between the same pair, only the device with the smaller node ID
 * requests the connection. Failed or dropped links are retried while the endpoint is visible.
 *
 * Requires the runtime permissions from `MeshPermissions` before [start].
 */
class NearbyTransport(
    context: Context,
    private val identity: Identity,
    private val scope: CoroutineScope,
) : Transport {

    private val client: ConnectionsClient = Nearby.getConnectionsClient(context.applicationContext)
    private val channel = Channel<TransportEvent>(Channel.UNLIMITED)
    private val endpointName = EndpointName.format(identity)

    /** Visible endpoints: endpoint ID to the remote node's identity. */
    private val discovered = ConcurrentHashMap<String, EndpointName>()

    /** Names learned from discovery or incoming connections. */
    private val names = ConcurrentHashMap<String, String>()
    private val connected: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val pending: MutableSet<String> = ConcurrentHashMap.newKeySet()

    @Volatile
    private var retryJob: Job? = null

    override val name: String = NAME

    override val events: Flow<TransportEvent> = channel.receiveAsFlow()

    private val payloadCallback = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            if (payload.type != Payload.Type.BYTES) return
            val bytes = payload.asBytes() ?: return
            channel.trySend(TransportEvent.Received(endpointId, bytes))
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) = Unit
    }

    private val connectionCallback = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            EndpointName.parse(info.endpointName)?.let { names[endpointId] = it.displayName }
            client.acceptConnection(endpointId, payloadCallback)
        }

        override fun onConnectionResult(endpointId: String, resolution: ConnectionResolution) {
            pending.remove(endpointId)
            if (resolution.status.isSuccess) {
                connected.add(endpointId)
                val peerName = names[endpointId] ?: endpointId
                channel.trySend(TransportEvent.PeerConnected(endpointId, peerName))
            } else {
                scheduleRetry(endpointId)
            }
        }

        override fun onDisconnected(endpointId: String) {
            if (connected.remove(endpointId)) {
                channel.trySend(TransportEvent.PeerDisconnected(endpointId))
            }
            scheduleRetry(endpointId)
        }
    }

    private val discoveryCallback = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            if (info.serviceId != SERVICE_ID) return
            val remote = EndpointName.parse(info.endpointName) ?: return
            if (remote.nodeId == identity.nodeId) return
            discovered[endpointId] = remote
            names[endpointId] = remote.displayName
            requestIfInitiator(endpointId)
        }

        override fun onEndpointLost(endpointId: String) {
            discovered.remove(endpointId)
        }
    }

    /**
     * Starts advertising and discovery. If Nearby refuses (for example, location is only allowed
     * while the app is open and it is in the background), this throws so the failure is logged,
     * and keeps retrying in the background until it succeeds or [stop] is called.
     */
    override suspend fun start() {
        retryJob?.cancel()
        try {
            startRadios()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            retryJob = scope.launch { retryStart() }
            throw e
        }
    }

    private suspend fun retryStart() {
        while (currentCoroutineContext().isActive) {
            delay(START_RETRY_MS)
            try {
                startRadios()
                return
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Still refused; try again later.
            }
        }
    }

    /** Starts both halves; one already running from an earlier attempt counts as success. */
    private suspend fun startRadios() {
        val advertising = AdvertisingOptions.Builder().setStrategy(STRATEGY).build()
        val discovery = DiscoveryOptions.Builder().setStrategy(STRATEGY).build()
        ignoring(ConnectionsStatusCodes.STATUS_ALREADY_ADVERTISING) {
            client.startAdvertising(endpointName, SERVICE_ID, connectionCallback, advertising).await()
        }
        ignoring(ConnectionsStatusCodes.STATUS_ALREADY_DISCOVERING) {
            client.startDiscovery(SERVICE_ID, discoveryCallback, discovery).await()
        }
    }

    private suspend fun ignoring(statusCode: Int, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: ApiException) {
            if (e.statusCode != statusCode) throw e
        }
    }

    override suspend fun send(peerId: String, bytes: ByteArray) {
        client.sendPayload(peerId, Payload.fromBytes(bytes)).await()
    }

    override suspend fun stop() {
        retryJob?.cancel()
        retryJob = null
        client.stopAdvertising()
        client.stopDiscovery()
        client.stopAllEndpoints()
        connected.forEach { channel.trySend(TransportEvent.PeerDisconnected(it)) }
        connected.clear()
        pending.clear()
        discovered.clear()
    }

    /** Collision rule: the smaller node ID initiates, so each pair gets one connection. */
    private fun requestIfInitiator(endpointId: String) {
        val remote = discovered[endpointId] ?: return
        if (identity.nodeId >= remote.nodeId) return
        if (endpointId in connected || !pending.add(endpointId)) return
        client.requestConnection(endpointName, endpointId, connectionCallback, CONNECTION_OPTIONS)
            .addOnFailureListener {
                pending.remove(endpointId)
                scheduleRetry(endpointId)
            }
    }

    private fun scheduleRetry(endpointId: String) {
        scope.launch {
            delay(RETRY_DELAY_MS)
            requestIfInitiator(endpointId)
        }
    }

    /** The advertised endpoint name, `"<nodeId>|<displayName>"`. */
    internal data class EndpointName(val nodeId: String, val displayName: String) {
        companion object {
            fun format(identity: Identity): String = "${identity.nodeId}|${identity.name}"

            fun parse(raw: String): EndpointName? {
                val nodeId = raw.substringBefore('|', missingDelimiterValue = "")
                if (nodeId.isEmpty()) return null
                return EndpointName(nodeId, raw.substringAfter('|').ifBlank { nodeId.take(SHORT_ID_LENGTH) })
            }
        }
    }

    companion object {
        /** Transport name for Nearby links. */
        const val NAME: String = "nearby"

        /** Nearby service ID shared by every MeshLink device. */
        const val SERVICE_ID: String = "app.meshlink.mesh"

        private val STRATEGY: Strategy = Strategy.P2P_CLUSTER
        private const val RETRY_DELAY_MS = 2_000L

        /**
         * Keep the Bluetooth link instead of tearing it down to switch to Wi-Fi: messages are
         * tiny, and a disruptive upgrade costs seconds and can drop the peer mid-handshake.
         */
        private val CONNECTION_OPTIONS: ConnectionOptions = ConnectionOptions.Builder()
            .setConnectionType(ConnectionType.NON_DISRUPTIVE)
            .build()
        private const val START_RETRY_MS = 10_000L
        private const val SHORT_ID_LENGTH = 6
    }
}
