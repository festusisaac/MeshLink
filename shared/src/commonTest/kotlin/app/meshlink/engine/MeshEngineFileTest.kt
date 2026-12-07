@file:OptIn(ExperimentalCoroutinesApi::class)

package app.meshlink.engine

import app.meshlink.model.AlertCategory
import app.meshlink.model.Attachment
import app.meshlink.model.Identity
import app.meshlink.model.MeshMessage
import app.meshlink.model.MessageType
import app.meshlink.protocol.WireFrame
import app.meshlink.sim.SimLink
import app.meshlink.sim.SimRadio
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MeshEngineFileTest {

    private var now = 1_000_000L
    private var idCounter = 0

    private fun engine(scope: CoroutineScope, radio: SimRadio, id: String) = MeshEngine(
        identity = Identity(id, id.uppercase()),
        transports = listOf(radio.createTransport(id, id.uppercase())),
        clock = { now },
        newId = { "msg-${++idCounter}" },
        scope = scope,
    ).also { it.start() }

    private fun photo(size: Int = Attachment.CHUNK_BYTES * 5 + 123) =
        OutgoingFile("photo.jpg", "image/jpeg", Random(7).nextBytes(size))

    @Test
    fun fileCrossesARelayAndArrivesIntact() = runTest {
        val radio = SimRadio()
        val a = engine(backgroundScope, radio, "a")
        val b = engine(backgroundScope, radio, "b")
        val c = engine(backgroundScope, radio, "c")
        radio.updateLinks(setOf(SimLink("a", "b"), SimLink("b", "c")))
        runCurrent()
        val file = photo()

        val sent = a.sendAlert(AlertCategory.MARKET, "", file).getOrThrow()
        runCurrent()

        val attachment = sent.attachment ?: error("no attachment")
        assertEquals("photo.jpg", sent.body, "a file without a caption is named in the text")
        assertContentEquals(file.bytes, b.fileBytes(attachment.fileId))
        assertContentEquals(file.bytes, c.fileBytes(attachment.fileId))
        assertTrue(c.files.value.getValue(attachment.fileId).complete)
    }

    @Test
    fun fileIsCarriedToSomeoneWhoArrivesLater() = runTest {
        val radio = SimRadio()
        val a = engine(backgroundScope, radio, "a")
        val b = engine(backgroundScope, radio, "b")
        val c = engine(backgroundScope, radio, "c")
        radio.updateLinks(setOf(SimLink("a", "b")))
        runCurrent()
        val sent = a.sendDirect("c", "Price list", photo()).getOrThrow()
        runCurrent()

        // A leaves; B walks over to C.
        radio.updateLinks(setOf(SimLink("b", "c")))
        runCurrent()

        val fileId = sent.attachment?.fileId ?: error("no attachment")
        assertEquals(listOf(sent.id), c.messages.value.map(MeshMessage::id))
        assertContentEquals(b.fileBytes(fileId), c.fileBytes(fileId))
    }

    @Test
    fun messagesStillFlowWhileAFileIsTransferring() = runTest {
        val radio = SimRadio()
        val a = engine(backgroundScope, radio, "a")
        val b = engine(backgroundScope, radio, "b")
        radio.updateLinks(setOf(SimLink("a", "b")))
        runCurrent()

        a.sendAlert(AlertCategory.GENERAL, "Big file", photo(size = 900_000)).getOrThrow()
        val urgent = a.sendAlert(AlertCategory.EMERGENCY, "Flood warning").getOrThrow()
        runCurrent()

        assertTrue(b.messages.value.any { it.id == urgent.id })
    }

    @Test
    fun oversizedOrEmptyFilesAreRefusedOnSend() = runTest {
        val radio = SimRadio()
        val a = engine(backgroundScope, radio, "a")

        val tooBig = OutgoingFile("big.bin", "application/octet-stream", ByteArray(EngineConfig().maxAttachmentBytes + 1))
        val empty = OutgoingFile("empty.txt", "text/plain", ByteArray(0))

        assertTrue(a.sendAlert(AlertCategory.GENERAL, "x", tooBig).isFailure)
        assertTrue(a.sendAlert(AlertCategory.GENERAL, "x", empty).isFailure)
        assertTrue(a.messages.value.isEmpty())
    }

    @Test
    fun fileNameIsStrippedOfDirectories() = runTest {
        val radio = SimRadio()
        val a = engine(backgroundScope, radio, "a")

        val sent = a.sendAlert(
            AlertCategory.GENERAL,
            "",
            OutgoingFile("C:\\Users\\me\\..\\notes.txt", "text/plain", "hello".encodeToByteArray()),
        ).getOrThrow()

        assertEquals("notes.txt", sent.attachment?.name)
    }

    @Test
    fun messageWithAMalformedAttachmentIsDropped() = runTest {
        val transport = FakeTransport()
        val engine = MeshEngine(
            identity = Identity("me", "Me"),
            transports = listOf(transport),
            clock = { now },
            newId = { "id" },
            scope = backgroundScope,
        ).also { it.start() }
        transport.connect("a")
        runCurrent()

        val bad = listOf(
            Attachment("not-a-hash", "x.jpg", "image/jpeg", 10),
            Attachment("a".repeat(64), "../../x.jpg", "image/jpeg", 10),
            Attachment("a".repeat(64), "x.jpg", "image/jpeg", 50_000_000),
            Attachment("a".repeat(64), "x.jpg", "image/jpeg", 0),
        )
        bad.forEachIndexed { index, attachment ->
            transport.receive("a", WireFrame.Messages(listOf(alertWith("bad-$index", attachment))))
        }
        runCurrent()

        assertTrue(engine.messages.value.isEmpty())
        assertTrue(engine.files.value.isEmpty())
    }

    @Test
    fun chunksThatDoNotMatchTheFingerprintAreNeverAccepted() = runTest {
        val transport = FakeTransport()
        val engine = MeshEngine(
            identity = Identity("me", "Me"),
            transports = listOf(transport),
            clock = { now },
            newId = { "id" },
            scope = backgroundScope,
        ).also { it.start() }
        transport.connect("a")
        runCurrent()
        val attachment = Attachment("a".repeat(64), "x.txt", "text/plain", 5)
        transport.receive("a", WireFrame.Messages(listOf(alertWith("m1", attachment))))
        runCurrent()

        transport.receive("a", WireFrame.Chunk(attachment.fileId, 0, "aGVsbG8=")) // "hello"
        transport.receive("a", WireFrame.Chunk(attachment.fileId, 0, "%%not base64%%"))
        runCurrent()

        assertNull(engine.fileBytes(attachment.fileId))
        assertEquals(0, engine.files.value.getValue(attachment.fileId).received)
        assertEquals(1, engine.messages.value.size, "the message itself is still shown")
    }

    @Test
    fun chunkRequestsForUnknownFilesGetNoAnswer() = runTest {
        val transport = FakeTransport()
        MeshEngine(
            identity = Identity("me", "Me"),
            transports = listOf(transport),
            clock = { now },
            newId = { "id" },
            scope = backgroundScope,
        ).start()
        transport.connect("a")
        runCurrent()
        transport.clearSent()

        transport.receive("a", WireFrame.ChunkRequest("b".repeat(64), listOf(0, 1, 2)))
        runCurrent()

        assertTrue(transport.framesSentTo("a").isEmpty())
    }

    @Test
    fun restoredFilesAreServedWithoutRefetching() = runTest {
        val radio = SimRadio()
        val a = engine(backgroundScope, radio, "a")
        val file = photo()
        val sent = a.sendAlert(AlertCategory.GENERAL, "Map", file).getOrThrow()
        val fileId = sent.attachment?.fileId ?: error("no attachment")

        val restarted = MeshEngine(
            identity = Identity("a", "A"),
            transports = emptyList(),
            clock = { now },
            newId = { "x" },
            scope = backgroundScope,
        )
        restarted.restore(listOf(sent), mapOf(fileId to file.bytes))

        assertContentEquals(file.bytes, restarted.fileBytes(fileId))
    }

    private fun alertWith(id: String, attachment: Attachment) = MeshMessage(
        id = id,
        type = MessageType.ALERT,
        category = AlertCategory.GENERAL,
        senderId = "ada",
        senderName = "Ada",
        body = "See file",
        createdAt = now,
        ttl = 5,
        path = listOf("Ada"),
        attachment = attachment,
    )
}
