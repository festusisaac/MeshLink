package app.meshlink.engine

import app.meshlink.model.Attachment
import app.meshlink.util.Sha256
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FileTransfersTest {

    private val config = EngineConfig()

    private fun file(size: Int, seed: Int = 1): Pair<Attachment, ByteArray> {
        val bytes = Random(seed).nextBytes(size)
        return Attachment(Sha256.hex(bytes), "photo.jpg", "image/jpeg", size) to bytes
    }

    private fun chunkOf(bytes: ByteArray, index: Int): ByteArray {
        val start = index * Attachment.CHUNK_BYTES
        return bytes.copyOfRange(start, minOf(bytes.size, start + Attachment.CHUNK_BYTES))
    }

    @Test
    fun completeFileIsSplitIntoChunksAndReassembled() {
        val transfers = FileTransfers(config)
        val (attachment, bytes) = file(Attachment.CHUNK_BYTES * 2 + 100)

        assertTrue(transfers.addComplete(attachment, bytes))

        assertEquals(3, attachment.chunkCount)
        assertEquals(100, transfers.chunk(attachment.fileId, 2)?.size)
        assertContentEquals(bytes, transfers.bytes(attachment.fileId))
        assertTrue(transfers.progress().getValue(attachment.fileId).complete)
    }

    @Test
    fun bytesThatDoNotMatchTheFingerprintAreRefused() {
        val transfers = FileTransfers(config)
        val (attachment, bytes) = file(1000)
        bytes[0] = (bytes[0] + 1).toByte()

        assertFalse(transfers.addComplete(attachment, bytes))
        assertNull(transfers.bytes(attachment.fileId))
    }

    @Test
    fun downloadAsksItsSourceForOneWindowAtATime() {
        val transfers = FileTransfers(config)
        val (attachment, _) = file(Attachment.CHUNK_BYTES * 10)
        transfers.want(attachment, sourceKey = "b")

        val first = transfers.nextRequests(now = 0, connectedKeys = listOf("a", "b"))
        val again = transfers.nextRequests(now = 1, connectedKeys = listOf("a", "b"))

        assertEquals(1, first.size)
        assertEquals("b", first.single().first)
        assertEquals(listOf(0, 1, 2, 3), first.single().second.indexes)
        assertTrue(again.isEmpty(), "the window is full until chunks arrive")
    }

    @Test
    fun everyChunkArrivingCompletesTheFile() {
        val transfers = FileTransfers(config)
        val (attachment, bytes) = file(Attachment.CHUNK_BYTES + 5)
        transfers.want(attachment, sourceKey = "b")

        assertIs<ChunkOutcome.Stored>(transfers.onChunk(attachment.fileId, 1, chunkOf(bytes, 1)))
        val outcome = transfers.onChunk(attachment.fileId, 0, chunkOf(bytes, 0))

        assertIs<ChunkOutcome.Completed>(outcome)
        assertContentEquals(bytes, transfers.bytes(attachment.fileId))
        assertFalse(transfers.hasDownloads)
    }

    @Test
    fun wrongSizedDuplicateOrUnknownChunksAreIgnored() {
        val transfers = FileTransfers(config)
        val (attachment, bytes) = file(Attachment.CHUNK_BYTES * 2)
        transfers.want(attachment, sourceKey = "b")
        transfers.onChunk(attachment.fileId, 0, chunkOf(bytes, 0))

        assertIs<ChunkOutcome.Ignored>(transfers.onChunk(attachment.fileId, 1, ByteArray(10)))
        assertIs<ChunkOutcome.Ignored>(transfers.onChunk(attachment.fileId, 0, chunkOf(bytes, 0)))
        assertIs<ChunkOutcome.Ignored>(transfers.onChunk(attachment.fileId, 7, chunkOf(bytes, 1)))
        assertIs<ChunkOutcome.Ignored>(transfers.onChunk("f".repeat(64), 0, chunkOf(bytes, 0)))
        assertEquals(1, transfers.progress().getValue(attachment.fileId).received)
    }

    @Test
    fun corruptFileIsDiscardedAndFetchedAgain() {
        val transfers = FileTransfers(config)
        val (attachment, bytes) = file(Attachment.CHUNK_BYTES * 2)
        transfers.want(attachment, sourceKey = "b")
        transfers.onChunk(attachment.fileId, 0, chunkOf(bytes, 0))

        val tampered = chunkOf(bytes, 1).also { it[0] = (it[0] + 1).toByte() }
        val outcome = transfers.onChunk(attachment.fileId, 1, tampered)

        assertIs<ChunkOutcome.Corrupt>(outcome)
        assertNull(transfers.bytes(attachment.fileId))
        assertEquals(0, transfers.progress().getValue(attachment.fileId).received)
        assertEquals(listOf(0, 1), transfers.nextRequests(0, listOf("b")).single().second.indexes)
    }

    @Test
    fun unansweredRequestsMoveToTheNextPeer() {
        val transfers = FileTransfers(config)
        val (attachment, _) = file(Attachment.CHUNK_BYTES * 2)
        transfers.want(attachment, sourceKey = "a")
        transfers.nextRequests(now = 0, connectedKeys = listOf("a", "b"))

        val retry = transfers.nextRequests(now = config.chunkTimeoutMs, connectedKeys = listOf("a", "b"))

        assertEquals("b", retry.single().first)
        assertEquals(listOf(0, 1), retry.single().second.indexes)
    }

    @Test
    fun peerLeavingRetriesItsChunksElsewhereAtOnce() {
        val transfers = FileTransfers(config)
        val (attachment, _) = file(Attachment.CHUNK_BYTES * 2)
        transfers.want(attachment, sourceKey = "a")
        transfers.nextRequests(now = 0, connectedKeys = listOf("a", "b"))

        transfers.onPeerGone("a")
        val retry = transfers.nextRequests(now = 1, connectedKeys = listOf("b"))

        assertEquals("b", retry.single().first)
    }

    @Test
    fun onlyALimitedNumberOfFilesDownloadAtOnce() {
        val transfers = FileTransfers(config)
        repeat(4) { seed -> transfers.want(file(1000, seed).first, sourceKey = "b") }

        val requests = transfers.nextRequests(now = 0, connectedKeys = listOf("b"))

        assertEquals(config.maxActiveDownloads, requests.size)
    }

    @Test
    fun filesBeyondTheStorageLimitAreNotFetched() {
        val transfers = FileTransfers(config.copy(maxFileStoreBytes = 1500))
        val (first, _) = file(1000, seed = 1)
        val (second, _) = file(1000, seed = 2)

        assertTrue(transfers.want(first, sourceKey = "b"))
        assertFalse(transfers.want(second, sourceKey = "b"))
    }

    @Test
    fun filesNoMessageRefersToAreDropped() {
        val transfers = FileTransfers(config)
        val (kept, keptBytes) = file(1000, seed = 1)
        val (dropped, droppedBytes) = file(1000, seed = 2)
        transfers.addComplete(kept, keptBytes)
        transfers.addComplete(dropped, droppedBytes)

        assertEquals(listOf(dropped.fileId), transfers.retainOnly(setOf(kept.fileId)))
        assertEquals(setOf(kept.fileId), transfers.progress().keys)
    }

    @Test
    fun noRequestsWithoutPeers() {
        val transfers = FileTransfers(config)
        transfers.want(file(1000).first, sourceKey = null)

        assertTrue(transfers.nextRequests(now = 0, connectedKeys = emptyList()).isEmpty())
    }

    @Test
    fun relayRemembersRequestsForChunksStillOnTheirWay() {
        val transfers = FileTransfers(config)
        val (attachment, bytes) = file(Attachment.CHUNK_BYTES * 2)
        transfers.want(attachment, sourceKey = "a")

        val now = transfers.serve(attachment.fileId, listOf(0, 1), peerKey = "c")
        transfers.onChunk(attachment.fileId, 1, chunkOf(bytes, 1))

        assertTrue(now.isEmpty())
        assertEquals(listOf("c"), transfers.takeWaiting(attachment.fileId, 1))
        assertTrue(transfers.takeWaiting(attachment.fileId, 1).isEmpty(), "each wait is answered once")
    }

    @Test
    fun requestsForUnknownFilesAreNotRemembered() {
        val transfers = FileTransfers(config)

        assertTrue(transfers.serve("f".repeat(64), listOf(0), peerKey = "c").isEmpty())
        assertTrue(transfers.takeWaiting("f".repeat(64), 0).isEmpty())
    }
}
