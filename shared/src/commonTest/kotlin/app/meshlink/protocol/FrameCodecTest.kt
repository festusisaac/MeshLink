package app.meshlink.protocol

import app.meshlink.model.AlertCategory
import app.meshlink.model.MeshMessage
import app.meshlink.model.MessageType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FrameCodecTest {

    private val message = MeshMessage(
        id = "m1",
        type = MessageType.ALERT,
        category = AlertCategory.EMERGENCY,
        senderId = "n1",
        senderName = "Ada",
        body = "Flood — move to high ground ✅",
        createdAt = 1_700_000_000_000L,
        ttl = 7,
        path = listOf("Ada", "Tunde"),
    )

    @Test
    fun everyFrameTypeRoundTrips() {
        val frames = listOf(
            WireFrame.Hello("n1", "Ada"),
            WireFrame.Inventory(listOf("a", "b")),
            WireFrame.Request(listOf("c")),
            WireFrame.Messages(listOf(message, message.copy(id = "d1", type = MessageType.DIRECT, category = null, recipientId = "n2"))),
        )
        frames.forEach { frame ->
            assertEquals(frame, FrameCodec.decode(FrameCodec.encode(frame)).getOrThrow())
        }
    }

    @Test
    fun usesShortDiscriminator() {
        val json = FrameCodec.encode(WireFrame.Request(listOf("x"))).decodeToString()
        assertTrue(json.contains("\"t\":\"request\""), json)
    }

    @Test
    fun unknownFieldsAreIgnored() {
        val json = """{"t":"hello","nodeId":"n1","name":"Ada","protocolVersion":2,"extra":true}"""
        assertEquals(
            WireFrame.Hello("n1", "Ada", protocolVersion = 2),
            FrameCodec.decode(json.encodeToByteArray()).getOrThrow(),
        )
    }

    @Test
    fun garbageFailsWithoutThrowing() {
        assertTrue(FrameCodec.decode("{".encodeToByteArray()).isFailure)
        assertTrue(FrameCodec.decode("""{"t":"nope"}""".encodeToByteArray()).isFailure)
    }

    @Test
    fun splitKeepsEveryBatchUnderLimitAndPreservesOrder() {
        val messages = List(300) { message.copy(id = "m$it", body = "y".repeat(500)) }
        val batches = FrameCodec.split(WireFrame.Messages(messages))

        assertTrue(batches.size > 1)
        batches.forEach { assertTrue(FrameCodec.encode(it).size < FrameCodec.MAX_FRAME_BYTES) }
        assertEquals(messages, batches.flatMap { (it as WireFrame.Messages).messages })
    }

    @Test
    fun splitBatchesLargeInventories() {
        val ids = List(5_000) { "id-with-some-length-$it" }
        val batches = FrameCodec.split(WireFrame.Inventory(ids))

        assertTrue(batches.size > 1)
        batches.forEach { assertTrue(FrameCodec.encode(it).size < FrameCodec.MAX_FRAME_BYTES) }
        assertEquals(ids, batches.flatMap { (it as WireFrame.Inventory).messageIds })
    }

    @Test
    fun splitOfEmptyListYieldsNothing() {
        assertTrue(FrameCodec.split(WireFrame.Messages(emptyList())).isEmpty())
    }
}
