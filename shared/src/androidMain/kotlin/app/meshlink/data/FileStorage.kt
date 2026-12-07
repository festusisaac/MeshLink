package app.meshlink.data

import java.io.File

/** [KeyValueStorage] backed by files in [directory], normally `context.filesDir`. */
class FileStorage(private val directory: File) : KeyValueStorage {

    override fun read(name: String): String? =
        File(directory, name).takeIf { it.isFile }?.readText()

    /** Writes through a temporary file; rename replaces the target atomically on Android. */
    override fun write(name: String, content: String) {
        directory.mkdirs()
        val temp = File(directory, "$name.tmp")
        temp.writeText(content)
        check(temp.renameTo(File(directory, name))) { "Could not save $name" }
    }

    override fun delete(name: String) {
        File(directory, name).delete()
    }
}
