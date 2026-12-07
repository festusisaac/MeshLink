package app.meshlink.protocol

import app.meshlink.model.MeshMessage
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * Encodes and decodes [WireFrame]s as UTF-8 JSON and splits large frames into batches that fit
 * a transport's payload limit.
 */
object FrameCodec {

    /** Largest encoded frame we send. Nearby's byte payload limit is about 32 KB. */
    const val MAX_FRAME_BYTES: Int = 30_000

    /** One comma between list elements. */
    private const val SEPARATOR_BYTES = 1

    private val json = Json {
        classDiscriminator = "t"
        ignoreUnknownKeys = true
    }

    /** Encodes [frame] to UTF-8 JSON bytes. */
    fun encode(frame: WireFrame): ByteArray =
        json.encodeToString(WireFrame.serializer(), frame).encodeToByteArray()

    /** Decodes [bytes]; fails with the parsing exception if they are not a valid frame. */
    fun decode(bytes: ByteArray): Result<WireFrame> = runCatching {
        json.decodeFromString(WireFrame.serializer(), bytes.decodeToString())
    }

    /**
     * Splits [frame] into frames whose encoded size stays below [maxBytes].
     *
     * List frames are batched greedily, preserving order. A frame with an empty list yields no
     * frames. [WireFrame.Hello] and the attachment frames, which are sized to fit, are returned
     * unchanged. A single item larger than the limit is sent on its own.
     */
    fun split(frame: WireFrame, maxBytes: Int = MAX_FRAME_BYTES): List<WireFrame> = when (frame) {
        is WireFrame.Hello, is WireFrame.ChunkRequest, is WireFrame.Chunk -> listOf(frame)
        is WireFrame.Inventory -> splitIds(frame.messageIds, maxBytes, WireFrame::Inventory)
        is WireFrame.Request -> splitIds(frame.messageIds, maxBytes, WireFrame::Request)
        is WireFrame.Messages -> chunkBySize(
            items = frame.messages,
            envelopeBytes = encodedSize(WireFrame.Messages(emptyList())),
            maxBytes = maxBytes,
            sizeOf = ::messageSize,
        ).map(WireFrame::Messages)
    }

    private fun splitIds(
        ids: List<String>,
        maxBytes: Int,
        build: (List<String>) -> WireFrame,
    ): List<WireFrame> = chunkBySize(
        items = ids,
        envelopeBytes = encodedSize(build(emptyList())),
        maxBytes = maxBytes,
        sizeOf = ::idSize,
    ).map(build)

    private fun encodedSize(frame: WireFrame): Int = encode(frame).size

    private fun messageSize(message: MeshMessage): Int =
        json.encodeToString(MeshMessage.serializer(), message).encodeToByteArray().size

    private fun idSize(id: String): Int =
        json.encodeToString(String.serializer(), id).encodeToByteArray().size

    /**
     * Greedy batching. The encoded size of a batch is at most
     * `envelope + sum(items) + (n - 1)` separators, which this keeps strictly below [maxBytes].
     */
    private fun <T> chunkBySize(
        items: List<T>,
        envelopeBytes: Int,
        maxBytes: Int,
        sizeOf: (T) -> Int,
    ): List<List<T>> {
        val batches = mutableListOf<List<T>>()
        var current = mutableListOf<T>()
        var currentBytes = envelopeBytes
        for (item in items) {
            val itemBytes = sizeOf(item) + SEPARATOR_BYTES
            if (current.isNotEmpty() && currentBytes + itemBytes > maxBytes) {
                batches += current
                current = mutableListOf()
                currentBytes = envelopeBytes
            }
            current += item
            currentBytes += itemBytes
        }
        if (current.isNotEmpty()) batches += current
        return batches
    }
}
