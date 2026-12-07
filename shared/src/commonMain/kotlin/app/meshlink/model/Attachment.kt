package app.meshlink.model

import kotlinx.serialization.Serializable

/**
 * A small file carried by a [MeshMessage]. Only this description travels with the message; the
 * bytes follow separately in chunks that receivers pull on demand (see
 * [app.meshlink.protocol.WireFrame.ChunkRequest]).
 *
 * @property fileId SHA-256 of the file's bytes as 64 lowercase hex characters. Receivers check the
 *   assembled file against it, so a corrupted or altered chunk is never accepted.
 * @property name original file name, without any directory.
 * @property mimeType media type, e.g. `image/jpeg`, used to decide whether to preview it.
 * @property size length in bytes.
 */
@Serializable
data class Attachment(
    val fileId: String,
    val name: String,
    val mimeType: String,
    val size: Int,
) {
    /** Number of [CHUNK_BYTES]-sized pieces the file travels in. */
    val chunkCount: Int get() = (size + CHUNK_BYTES - 1) / CHUNK_BYTES

    /** `true` for images the UI can preview. */
    val isImage: Boolean get() = mimeType.startsWith("image/")

    /** Expected length of chunk [index]: full chunks, then whatever is left. */
    fun chunkSize(index: Int): Int = minOf(CHUNK_BYTES, size - index * CHUNK_BYTES)

    companion object {
        /** Raw bytes per chunk. Base64 plus the JSON envelope stays well under Nearby's ~32 KB limit. */
        const val CHUNK_BYTES: Int = 16 * 1024

        /** Longest accepted file name. */
        const val MAX_NAME_LENGTH: Int = 120
    }
}
