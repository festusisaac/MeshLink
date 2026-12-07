package app.meshlink.protocol

import app.meshlink.model.MeshMessage
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * A unit of the MeshLink wire protocol. Every transport carries these as UTF-8 JSON
 * produced by [FrameCodec].
 *
 * Session flow when two nodes connect: both send [Hello] and [Inventory], each answers with a
 * [Request] for the IDs it lacks, and the other side replies with [Messages]. After that, new
 * and forwarded messages are pushed as [Messages].
 *
 * Attachments are pulled separately: a node holding a message whose file it lacks sends
 * [ChunkRequest]s to a peer, which answers with one [Chunk] per piece it has. Nodes running an
 * older protocol fail to decode these frames and ignore them, so messaging keeps working.
 */
@Serializable
sealed interface WireFrame {

    /** Introduces a node right after a link comes up. */
    @Serializable
    @SerialName("hello")
    data class Hello(
        val nodeId: String,
        val name: String,
        val protocolVersion: Int = PROTOCOL_VERSION,
    ) : WireFrame

    /** "Here are the message IDs I can give you." */
    @Serializable
    @SerialName("inventory")
    data class Inventory(val messageIds: List<String>) : WireFrame

    /** "Send me these messages." */
    @Serializable
    @SerialName("request")
    data class Request(val messageIds: List<String>) : WireFrame

    /** Delivery of messages, either answering a [Request] or pushing new ones. */
    @Serializable
    @SerialName("messages")
    data class Messages(val messages: List<MeshMessage>) : WireFrame

    /** "Send me these pieces of file [fileId]." */
    @Serializable
    @SerialName("chunk_request")
    data class ChunkRequest(val fileId: String, val indexes: List<Int>) : WireFrame

    /** One piece of an attachment, [data] being its bytes in Base64. */
    @Serializable
    @SerialName("chunk")
    data class Chunk(val fileId: String, val index: Int, val data: String) : WireFrame

    companion object {
        /** Current protocol version, sent in [Hello]. Version 2 added attachments. */
        const val PROTOCOL_VERSION: Int = 2
    }
}
