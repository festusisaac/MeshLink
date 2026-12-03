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
)
