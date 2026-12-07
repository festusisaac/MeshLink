package app.meshlink.data

import app.meshlink.model.AlertCategory
import app.meshlink.model.MeshMessage
import app.meshlink.model.MessageType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class InMemoryStorage : KeyValueStorage {
    val files = mutableMapOf<String, String>()
    override fun read(name: String): String? = files[name]
    override fun write(name: String, content: String) {
        files[name] = content
    }

    override fun delete(name: String) {
        files.remove(name)
    }
}

class RepositoryTest {

    @Test
    fun identityIsCreatedOnceAndKeepsItsNodeIdWhenRenamed() {
        val storage = InMemoryStorage()
        var generated = 0
        val repository = IdentityRepository(storage) { "node-${++generated}" }

        assertNull(repository.load())
        val first = repository.create("  Ada | Lovelace  ").getOrThrow()
        val renamed = repository.create("Ada").getOrThrow()

        assertEquals("Ada  Lovelace", first.name)
        assertEquals(first.nodeId, renamed.nodeId)
        assertEquals(renamed, repository.load())
        assertEquals(1, generated)
    }

    @Test
    fun blankNameIsRejected() {
        val repository = IdentityRepository(InMemoryStorage()) { "node" }
        assertTrue(repository.create(" | ").isFailure)
    }

    @Test
    fun messagesRoundTripAndCorruptFileYieldsEmptyList() {
        val storage = InMemoryStorage()
        val archive = MessageArchive(storage)
        val messages = listOf(
            MeshMessage(
                id = "m1",
                type = MessageType.ALERT,
                category = AlertCategory.MARKET,
                senderId = "n1",
                senderName = "Ada",
                body = "Yam prices down",
                createdAt = 1L,
                ttl = 3,
                path = listOf("Ada"),
            ),
        )

        archive.save(messages)
        assertEquals(messages, archive.load())

        storage.files["messages.json"] = "{broken"
        assertTrue(archive.load().isEmpty())
    }
}
