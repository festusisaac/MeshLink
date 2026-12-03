package app.meshlink.sim

import app.meshlink.transport.TransportEvent
import kotlin.concurrent.Volatile

/** An undirected radio link between two simulated nodes. */
class SimLink(nodeA: String, nodeB: String) {
    val first: String = minOf(nodeA, nodeB)
    val second: String = maxOf(nodeA, nodeB)

    override fun equals(other: Any?): Boolean =
        other is SimLink && other.first == first && other.second == second

    override fun hashCode(): Int = 31 * first.hashCode() + second.hashCode()
}

/**
 * In-memory radio medium shared by every [SimTransport]. The simulator tells it which nodes are
 * in range on each tick; it emits connect/disconnect events for links that change and only
 * delivers bytes over links that currently exist.
 */
class SimRadio {

    private class Station(val transport: SimTransport, val name: String)

    private val stations = LinkedHashMap<String, Station>()

    @Volatile
    private var links: Set<SimLink> = emptySet()

    /** Links that are currently up. */
    val currentLinks: Set<SimLink> get() = links

    /** Registers a node and returns its transport. Call before the simulation starts. */
    fun createTransport(nodeId: String, name: String): SimTransport {
        val transport = SimTransport(nodeId, this)
        stations[nodeId] = Station(transport, name)
        return transport
    }

    /** Replaces the set of live links, notifying both ends of every link that came or went. */
    fun updateLinks(newLinks: Set<SimLink>) {
        val old = links
        links = newLinks
        (old - newLinks).forEach { link ->
            notify(link.first, TransportEvent.PeerDisconnected(link.second))
            notify(link.second, TransportEvent.PeerDisconnected(link.first))
        }
        (newLinks - old).forEach { link ->
            notify(link.first, TransportEvent.PeerConnected(link.second, nameOf(link.second)))
            notify(link.second, TransportEvent.PeerConnected(link.first, nameOf(link.first)))
        }
    }

    internal fun deliver(from: String, to: String, bytes: ByteArray) {
        if (SimLink(from, to) !in links) return
        notify(to, TransportEvent.Received(from, bytes))
    }

    private fun notify(nodeId: String, event: TransportEvent) {
        stations[nodeId]?.transport?.emit(event)
    }

    private fun nameOf(nodeId: String): String = stations[nodeId]?.name ?: nodeId
}
