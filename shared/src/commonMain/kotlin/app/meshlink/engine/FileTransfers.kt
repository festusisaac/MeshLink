package app.meshlink.engine

import app.meshlink.model.Attachment
import app.meshlink.protocol.WireFrame
import app.meshlink.util.Sha256

/** A file the user picked to send with a message. */
class OutgoingFile(val name: String, val mimeType: String, val bytes: ByteArray)

/** How much of an attachment this node holds. */
data class FileProgress(val received: Int, val total: Int) {
    /** `true` once every chunk has arrived and the file matched its fingerprint. */
    val complete: Boolean get() = received == total
}

/** What happened to an incoming chunk. */
internal sealed interface ChunkOutcome {
    /** Unknown file, bad index, wrong size or a duplicate: nothing changed. */
    data object Ignored : ChunkOutcome

    /** Stored; more chunks are still missing. */
    data object Stored : ChunkOutcome

    /** The last chunk arrived and the file matched its fingerprint. */
    data class Completed(val attachment: Attachment) : ChunkOutcome

    /** Every chunk arrived but the file did not match its fingerprint; it starts over. */
    data class Corrupt(val attachment: Attachment) : ChunkOutcome
}

/**
 * Attachment bytes this node holds and the chunk downloads in progress.
 *
 * Downloads are pulled: [nextRequests] asks one peer at a time for a small window of missing
 * chunks. A relay asked for chunks it is still downloading remembers the request and passes
 * each chunk on as it arrives, so a file streams through relays instead of stopping at each. Requests that go unanswered for [EngineConfig.chunkTimeoutMs] are retried with the next
 * connected peer, so a file still arrives if its first source leaves. Limits keep files from
 * crowding out messages: at most [EngineConfig.maxActiveDownloads] files and
 * [EngineConfig.chunkWindow] chunks per file are in flight, and all files together stay under
 * [EngineConfig.maxFileStoreBytes].
 *
 * Not thread-safe; [MeshEngine] guards it with its mutex.
 */
internal class FileTransfers(private val config: EngineConfig) {

    private class Entry(val attachment: Attachment, var sourceKey: String?) {
        val chunks = arrayOfNulls<ByteArray>(attachment.chunkCount)
        var received = 0
        val inFlight = HashMap<Int, Long>()
        val complete: Boolean get() = received == chunks.size
    }

    private val entries = LinkedHashMap<String, Entry>()

    /** Chunks peers asked for before this node had them: file ID to (peer key, index). */
    private val waiting = HashMap<String, MutableSet<Pair<String, Int>>>()

    /** Bytes reserved by every held or downloading file. */
    private val reservedBytes: Long get() = entries.values.sumOf { it.attachment.size.toLong() }

    /** Progress of every file this node holds or is fetching. */
    fun progress(): Map<String, FileProgress> =
        entries.mapValues { (_, entry) -> FileProgress(entry.received, entry.chunks.size) }

    /** `true` if any download still has chunks missing. */
    val hasDownloads: Boolean get() = entries.values.any { !it.complete }

    /** The complete file's bytes, or `null` while it is missing or incomplete. */
    fun bytes(fileId: String): ByteArray? {
        val entry = entries[fileId]?.takeIf { it.complete } ?: return null
        val out = ByteArray(entry.attachment.size)
        var offset = 0
        entry.chunks.forEach { chunk ->
            val piece = chunk ?: return null
            piece.copyInto(out, offset)
            offset += piece.size
        }
        return out
    }

    /**
     * Adds a complete file whose bytes this node already has (sent from here, or loaded from
     * disk). Returns `false` if [bytes] do not match [attachment] or there is no room.
     */
    fun addComplete(attachment: Attachment, bytes: ByteArray): Boolean {
        if (attachment.fileId in entries) return entries.getValue(attachment.fileId).complete
        if (bytes.size != attachment.size || Sha256.hex(bytes) != attachment.fileId) return false
        if (!hasRoomFor(attachment)) return false
        val entry = Entry(attachment, sourceKey = null)
        for (index in entry.chunks.indices) {
            val start = index * Attachment.CHUNK_BYTES
            entry.chunks[index] = bytes.copyOfRange(start, start + attachment.chunkSize(index))
        }
        entry.received = entry.chunks.size
        entries[attachment.fileId] = entry
        return true
    }

    /**
     * Starts fetching [attachment], preferring the peer it came from. Returns `false` if it is
     * already known or there is no room.
     */
    fun want(attachment: Attachment, sourceKey: String?): Boolean {
        if (attachment.fileId in entries || !hasRoomFor(attachment)) return false
        entries[attachment.fileId] = Entry(attachment, sourceKey)
        return true
    }

    /** The bytes of chunk [index] of [fileId] if this node has that chunk, for serving a peer. */
    fun chunk(fileId: String, index: Int): ByteArray? = entries[fileId]?.chunks?.getOrNull(index)

    /**
     * Answers a peer's request: returns the chunks held now, and remembers the ones still on
     * their way here so [takeWaiting] can pass them on later. Unknown files get nothing.
     */
    fun serve(fileId: String, indexes: List<Int>, peerKey: String): List<Pair<Int, ByteArray>> {
        val entry = entries[fileId] ?: return emptyList()
        val wanted = indexes.distinct().filter { it in entry.chunks.indices }.take(config.chunkWindow * 2)
        val (held, missing) = wanted.partition { entry.chunks[it] != null }
        if (missing.isNotEmpty()) {
            val queue = waiting.getOrPut(fileId) { HashSet() }
            missing.forEach { index ->
                if (queue.size < entry.chunks.size * MAX_WAITING_PER_CHUNK) queue += peerKey to index
            }
        }
        return held.mapNotNull { index -> entry.chunks[index]?.let { index to it } }
    }

    /** Peers that asked for chunk [index] of [fileId] before it arrived; they are forgotten. */
    fun takeWaiting(fileId: String, index: Int): List<String> {
        val queue = waiting[fileId] ?: return emptyList()
        val keys = queue.filter { it.second == index }
        queue.removeAll(keys.toSet())
        if (queue.isEmpty()) waiting.remove(fileId)
        return keys.map { it.first }
    }

    /** Stores an incoming chunk after checking its index and length. */
    fun onChunk(fileId: String, index: Int, data: ByteArray): ChunkOutcome {
        val entry = entries[fileId] ?: return ChunkOutcome.Ignored
        val attachment = entry.attachment
        if (index !in entry.chunks.indices || entry.chunks[index] != null) return ChunkOutcome.Ignored
        if (data.size != attachment.chunkSize(index)) return ChunkOutcome.Ignored
        entry.chunks[index] = data
        entry.received++
        entry.inFlight.remove(index)
        if (!entry.complete) return ChunkOutcome.Stored
        val assembled = bytes(fileId)
        if (assembled != null && Sha256.hex(assembled) == attachment.fileId) {
            return ChunkOutcome.Completed(attachment)
        }
        entry.chunks.fill(null)
        entry.received = 0
        entry.inFlight.clear()
        entry.sourceKey = null
        return ChunkOutcome.Corrupt(attachment)
    }

    /**
     * Chunk requests to send now, as (peer key, frame) pairs. Each active download asks one peer
     * for up to [EngineConfig.chunkWindow] chunks that are neither held nor awaiting an answer.
     * A download whose requests timed out moves on to the next connected peer.
     */
    fun nextRequests(now: Long, connectedKeys: List<String>): List<Pair<String, WireFrame.ChunkRequest>> {
        if (connectedKeys.isEmpty()) return emptyList()
        return entries.values
            .filter { !it.complete }
            .take(config.maxActiveDownloads)
            .mapNotNull { entry -> requestFor(entry, now, connectedKeys) }
    }

    private fun requestFor(
        entry: Entry,
        now: Long,
        connectedKeys: List<String>,
    ): Pair<String, WireFrame.ChunkRequest>? {
        val expired = entry.inFlight.filterValues { now - it >= config.chunkTimeoutMs }.keys
        if (expired.isNotEmpty()) {
            expired.forEach(entry.inFlight::remove)
            // The current source did not answer: try the next connected peer.
            entry.sourceKey = nextPeer(entry.sourceKey, connectedKeys)
        }
        val target = entry.sourceKey?.takeIf { it in connectedKeys } ?: connectedKeys.first()
        entry.sourceKey = target
        val room = config.chunkWindow - entry.inFlight.size
        if (room <= 0) return null
        val indexes = entry.chunks.indices
            .filter { entry.chunks[it] == null && it !in entry.inFlight }
            .take(room)
        if (indexes.isEmpty()) return null
        indexes.forEach { entry.inFlight[it] = now }
        return target to WireFrame.ChunkRequest(entry.attachment.fileId, indexes)
    }

    private fun nextPeer(current: String?, connectedKeys: List<String>): String {
        val index = connectedKeys.indexOf(current)
        return connectedKeys[(index + 1) % connectedKeys.size]
    }

    /** Forgets a peer that disconnected so its unanswered requests are retried elsewhere at once. */
    fun onPeerGone(key: String) {
        entries.values.filter { it.sourceKey == key }.forEach { entry ->
            entry.inFlight.clear()
            entry.sourceKey = null
        }
        waiting.values.forEach { queue -> queue.removeAll { it.first == key } }
        waiting.values.removeAll { it.isEmpty() }
    }

    /** Drops every file no stored message refers to any more; returns the dropped IDs. */
    fun retainOnly(referenced: Set<String>): List<String> {
        val dropped = entries.keys.filter { it !in referenced }
        dropped.forEach { id ->
            entries.remove(id)
            waiting.remove(id)
        }
        return dropped
    }

    private fun hasRoomFor(attachment: Attachment): Boolean =
        reservedBytes + attachment.size <= config.maxFileStoreBytes

    private companion object {
        /** Bounds remembered requests so a misbehaving peer cannot grow them without limit. */
        const val MAX_WAITING_PER_CHUNK = 4
    }
}
