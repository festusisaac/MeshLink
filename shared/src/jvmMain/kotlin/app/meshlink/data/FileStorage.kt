package app.meshlink.data

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** [KeyValueStorage] backed by files in [directory], `~/.meshlink/` by default. */
class FileStorage(
    private val directory: File = File(System.getProperty("user.home"), ".meshlink"),
) : KeyValueStorage {

    override fun read(name: String): String? =
        File(directory, name).takeIf { it.isFile }?.readText()

    /** Writes through a temporary file so a crash never leaves a half-written file behind. */
    override fun write(name: String, content: String) {
        directory.mkdirs()
        val temp = File(directory, "$name.tmp")
        temp.writeText(content)
        Files.move(temp.toPath(), File(directory, name).toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    override fun delete(name: String) {
        File(directory, name).delete()
    }
}
