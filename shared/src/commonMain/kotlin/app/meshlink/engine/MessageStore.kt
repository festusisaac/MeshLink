package app.meshlink.engine

import app.meshlink.model.MeshMessage

/**
 * In-memory message store keyed by message ID, holding at most [capacity] messages.
 * When full, the messages with the oldest `createdAt` are evicted first.
 *
 * Not thread-safe; [MeshEngine] guards it with its mutex.
 */
class MessageStore(private val capacity: Int) {

    private val byId = LinkedHashMap<String, MeshMessage>()

    /** Number of stored messages. */
    val size: Int get() = byId.size

    /** Stores [message]; returns `false` if a message with the same ID is already stored. */
    fun add(message: MeshMessage): Boolean {
        if (message.id in byId) return false
        byId[message.id] = message
        trimToCapacity()
        return true
    }

    /** Returns the stored message with [id], or `null`. */
    operator fun get(id: String): MeshMessage? = byId[id]

    /** Returns `true` if a message with [id] is stored. */
    operator fun contains(id: String): Boolean = id in byId

    /** Returns every stored message in insertion order. */
    fun all(): List<MeshMessage> = byId.values.toList()

    /** Removes messages older than [maxAgeMs] at time [now]; returns how many were removed. */
    fun purgeExpired(now: Long, maxAgeMs: Long): Int {
        val expiredIds = byId.values.filter { now - it.createdAt > maxAgeMs }.map { it.id }
        expiredIds.forEach(byId::remove)
        return expiredIds.size
    }

    private fun trimToCapacity() {
        val excess = byId.size - capacity
        if (excess <= 0) return
        byId.values
            .sortedBy { it.createdAt }
            .take(excess)
            .forEach { byId.remove(it.id) }
    }
}
