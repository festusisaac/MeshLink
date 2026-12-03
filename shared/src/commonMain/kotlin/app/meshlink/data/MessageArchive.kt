package app.meshlink.data

import app.meshlink.model.MeshMessage
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** Saves and loads the engine's stored messages so they survive a restart. */
class MessageArchive(private val storage: KeyValueStorage) {

    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(MeshMessage.serializer())

    /** Returns the saved messages; an unreadable file yields an empty list. */
    fun load(): List<MeshMessage> {
        val content = storage.read(FILE_NAME) ?: return emptyList()
        return runCatching { json.decodeFromString(serializer, content) }.getOrDefault(emptyList())
    }

    /** Replaces the saved messages with [messages]. */
    fun save(messages: List<MeshMessage>) {
        storage.write(FILE_NAME, json.encodeToString(serializer, messages))
    }

    private companion object {
        const val FILE_NAME = "messages.json"
    }
}
