package app.meshlink.model

/**
 * A device we currently have a live link to.
 *
 * @property peerId transport-level ID, e.g. a Nearby endpoint ID. Unique only within [transport].
 * @property nodeId MeshLink node ID, known once the peer's Hello frame arrives.
 * @property transport name of the transport the link runs over: "nearby", "lan" or "sim".
 * @property connectedAt epoch milliseconds when the link came up.
 */
data class Peer(
    val peerId: String,
    val nodeId: String?,
    val name: String,
    val transport: String,
    val connectedAt: Long = 0,
)
