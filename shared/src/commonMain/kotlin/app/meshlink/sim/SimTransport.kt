package app.meshlink.sim

import app.meshlink.transport.Transport
import app.meshlink.transport.TransportEvent
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

/**
 * [Transport] for one simulated node. Peer IDs are node IDs; bytes travel through [SimRadio]
 * and are only delivered while the two nodes are in range.
 */
class SimTransport internal constructor(
    val nodeId: String,
    private val radio: SimRadio,
) : Transport {

    private val channel = Channel<TransportEvent>(Channel.UNLIMITED)

    override val name: String = NAME

    override val events: Flow<TransportEvent> = channel.receiveAsFlow()

    override suspend fun start() = Unit

    override suspend fun send(peerId: String, bytes: ByteArray) {
        radio.deliver(from = nodeId, to = peerId, bytes = bytes)
    }

    override suspend fun stop() {
        channel.close()
    }

    internal fun emit(event: TransportEvent) {
        channel.trySend(event)
    }

    companion object {
        /** Transport name used for simulated links. */
        const val NAME: String = "sim"
    }
}
