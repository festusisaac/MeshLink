package app.meshlink.engine

/**
 * Counters for the network screens.
 *
 * @property stored messages this node is carrying, including relayed direct messages it cannot read.
 * @property relayed distinct messages from other nodes this node has passed on to at least one peer.
 */
data class EngineStats(
    val stored: Int = 0,
    val relayed: Int = 0,
)
