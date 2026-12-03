package app.meshlink.engine

/**
 * Bounded set of message IDs this node has already handled. Once full, the oldest IDs are
 * forgotten first. Not thread-safe; [MeshEngine] guards it with its mutex.
 */
internal class SeenIds(private val capacity: Int) {

    private val ids = LinkedHashSet<String>()

    /** Number of IDs currently remembered. */
    val size: Int get() = ids.size

    operator fun contains(id: String): Boolean = id in ids

    /** Records [id]; returns `false` if it was already present. */
    fun add(id: String): Boolean {
        if (!ids.add(id)) return false
        if (ids.size > capacity) ids.remove(ids.first())
        return true
    }
}
