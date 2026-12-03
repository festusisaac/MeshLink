package app.meshlink.transport

import kotlinx.coroutines.flow.Flow

/** Something that happened on a [Transport]. Peer IDs are unique only within one transport. */
sealed interface TransportEvent {

    /** A link to [peerId] is up and ready for [Transport.send]. */
    data class PeerConnected(val peerId: String, val name: String) : TransportEvent

    /** The link to [peerId] is gone. */
    data class PeerDisconnected(val peerId: String) : TransportEvent

    /** [peerId] sent us an encoded frame. */
    class Received(val peerId: String, val bytes: ByteArray) : TransportEvent
}

/**
 * Moves opaque byte frames between this device and directly linked peers.
 *
 * The mesh engine doesn't know or care how bytes move. Nearby, LAN WebSockets and the simulator
 * all implement this interface.
 *
 * Implementations must buffer [events] until they are collected, so that no event is lost
 * between [start] and the first collection.
 */
interface Transport {

    /** Short transport name: "nearby", "lan" or "sim". */
    val name: String

    /** Link and data events. Collected by a single engine. */
    val events: Flow<TransportEvent>

    /** Starts discovery, advertising or listening. */
    suspend fun start()

    /** Sends one encoded frame to [peerId]. May throw if the link is gone. */
    suspend fun send(peerId: String, bytes: ByteArray)

    /** Stops the transport and drops every link. */
    suspend fun stop()
}
