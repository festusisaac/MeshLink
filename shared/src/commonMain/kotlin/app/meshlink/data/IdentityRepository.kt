package app.meshlink.data

import app.meshlink.model.Identity
import kotlinx.serialization.json.Json

/** Loads and creates this device's persistent [Identity]. The node ID is generated only once. */
class IdentityRepository(
    private val storage: KeyValueStorage,
    private val newNodeId: () -> String,
) {

    private val json = Json { ignoreUnknownKeys = true }

    /** Returns the saved identity, or `null` if onboarding hasn't happened yet. */
    fun load(): Identity? {
        val content = storage.read(FILE_NAME) ?: return null
        return runCatching { json.decodeFromString(Identity.serializer(), content) }.getOrNull()
    }

    /**
     * Creates and saves an identity with a display name. Keeps the existing node ID if there is
     * one, so renaming doesn't change who you are in the mesh.
     */
    fun create(displayName: String): Result<Identity> {
        val name = sanitizeName(displayName)
        if (name.isEmpty()) {
            return Result.failure(IllegalArgumentException("Please enter a name"))
        }
        val identity = Identity(nodeId = load()?.nodeId ?: newNodeId(), name = name)
        storage.write(FILE_NAME, json.encodeToString(Identity.serializer(), identity))
        return Result.success(identity)
    }

    companion object {
        private const val FILE_NAME = "identity.json"

        /** Longest display name accepted. */
        const val MAX_NAME_LENGTH: Int = 30

        /**
         * Trims [raw], removes `|` (the Nearby endpoint name separator) and control characters,
         * and caps the length at [MAX_NAME_LENGTH].
         */
        fun sanitizeName(raw: String): String =
            raw.filterNot { it == '|' || it.isISOControl() }
                .trim()
                .take(MAX_NAME_LENGTH)
    }
}
