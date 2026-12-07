package app.meshlink.data

/** Minimal named-blob storage. Android uses the app's files directory; desktop uses `~/.meshlink/`. */
interface KeyValueStorage {

    /** Returns the content stored under [name], or `null` if there is none. */
    fun read(name: String): String?

    /** Replaces the content stored under [name]. */
    fun write(name: String, content: String)

    /** Removes whatever is stored under [name]; does nothing if there is none. */
    fun delete(name: String)
}
