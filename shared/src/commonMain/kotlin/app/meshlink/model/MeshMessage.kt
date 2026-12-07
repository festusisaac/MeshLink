package app.meshlink.model

import kotlinx.serialization.Serializable

/** What kind of payload a [MeshMessage] carries. */
@Serializable
enum class MessageType {
    /** Broadcast to everyone in the mesh. */
    ALERT,

    /** Addressed to a single node, relayed by everyone else. */
    DIRECT,
}

/** Topic of an [MessageType.ALERT] broadcast. */
@Serializable
enum class AlertCategory {
    HEALTH,
    EMERGENCY,
    MARKET,
    GENERAL,
}

/**
 * A message travelling through the mesh.
 *
 * Messages are immutable. Relays forward a copy with [ttl] decremented and their own name
 * appended to [path].
 *
 * @property id globally unique ID; used for duplicate detection.
 * @property category required when [type] is [MessageType.ALERT].
 * @property recipientId `null` for broadcasts; the target node ID for [MessageType.DIRECT].
 * @property createdAt epoch milliseconds on the sender's clock.
 * @property ttl hops this copy may still travel.
 * @property path display names of the sender and every relay, in order. Excludes the receiver.
 * @property attachment optional small file; its bytes travel separately in chunks.
 */
@Serializable
data class MeshMessage(
    val id: String,
    val type: MessageType,
    val category: AlertCategory? = null,
    val senderId: String,
    val senderName: String,
    val recipientId: String? = null,
    val body: String,
    val createdAt: Long,
    val ttl: Int,
    val path: List<String> = emptyList(),
    val attachment: Attachment? = null,
)
