package app.meshlink.engine

import app.meshlink.protocol.FrameCodec

private const val DAY_MS: Long = 24L * 60 * 60 * 1000
private const val MINUTE_MS: Long = 60_000

/**
 * Tunables for [MeshEngine].
 *
 * @property defaultTtl hops a newly sent message may travel.
 * @property maxAgeMs messages older than this are dropped and never forwarded.
 * @property maxStoredMessages store capacity; the oldest messages are evicted first.
 * @property maxBodyLength longest accepted message body, in characters.
 * @property seenIdsCapacity size of the bounded duplicate-detection set.
 * @property maxFrameBytes encoded frames are batched to stay below this size.
 * @property cleanupIntervalMs how often expired messages are purged.
 * @property logCapacity number of log lines kept for the UI.
 * @property maxAttachmentBytes largest file a message may carry.
 * @property maxFileStoreBytes total size of every file held or being fetched.
 * @property maxActiveDownloads files fetched at the same time; the rest wait their turn.
 * @property chunkWindow chunks of one file requested at a time, so messages never queue behind a file.
 * @property chunkTimeoutMs unanswered chunk requests are retried, with another peer, after this long.
 * @property transferTickMs how often downloads are checked for timeouts.
 */
data class EngineConfig(
    val defaultTtl: Int = 10,
    val maxAgeMs: Long = DAY_MS,
    val maxStoredMessages: Int = 500,
    val maxBodyLength: Int = 500,
    val seenIdsCapacity: Int = 5_000,
    val maxFrameBytes: Int = FrameCodec.MAX_FRAME_BYTES,
    val cleanupIntervalMs: Long = MINUTE_MS,
    val logCapacity: Int = 200,
    val maxAttachmentBytes: Int = 1024 * 1024,
    val maxFileStoreBytes: Long = 24L * 1024 * 1024,
    val maxActiveDownloads: Int = 2,
    val chunkWindow: Int = 4,
    val chunkTimeoutMs: Long = 10_000,
    val transferTickMs: Long = 2_000,
)
