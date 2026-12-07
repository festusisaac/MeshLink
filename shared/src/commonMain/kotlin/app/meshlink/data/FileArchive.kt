package app.meshlink.data

import kotlin.io.encoding.Base64

/**
 * Saves complete attachments so they survive a restart, one Base64 entry per file, named by the
 * file's SHA-256. The engine checks loaded bytes against that hash, so a damaged entry is fetched
 * again from peers instead of being shown.
 */
class FileArchive(private val storage: KeyValueStorage) {

    /** The saved bytes of [fileId], or `null` if missing or unreadable. */
    fun load(fileId: String): ByteArray? {
        val content = storage.read(nameOf(fileId)) ?: return null
        return runCatching { Base64.decode(content) }.getOrNull()
    }

    /** Saves [bytes] as [fileId]. */
    fun save(fileId: String, bytes: ByteArray) {
        storage.write(nameOf(fileId), Base64.encode(bytes))
    }

    /** Removes [fileId]. */
    fun delete(fileId: String) {
        storage.delete(nameOf(fileId))
    }

    private fun nameOf(fileId: String): String {
        require(SAFE_ID.matches(fileId)) { "Not a file ID: $fileId" }
        return "file-$fileId.b64"
    }

    private companion object {
        val SAFE_ID = Regex("[0-9a-f]{64}")
    }
}
