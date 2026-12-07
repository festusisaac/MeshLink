package app.meshlink.platform

import app.meshlink.engine.OutgoingFile
import app.meshlink.ui.components.formatBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.nio.file.Files

/** [FileAccess] through the operating system's open and save dialogs. */
class DesktopFileAccess : FileAccess {

    override suspend fun pick(maxBytes: Int): PickResult = withContext(Dispatchers.IO) {
        // A modal AWT dialog blocks only this worker thread; the UI keeps running.
        val file = choose("Attach a file", FileDialog.LOAD, suggestedName = null)
            ?: return@withContext PickResult.Cancelled
        val size = file.length()
        when {
            size == 0L -> PickResult.Failed("That file is empty")
            size > maxBytes -> PickResult.Failed(
                "Files can be up to ${formatBytes(maxBytes)}. This one is ${formatBytes(size.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())}.",
            )
            else -> runCatching { PickResult.Picked(OutgoingFile(file.name, mimeTypeOf(file), file.readBytes())) }
                .getOrElse { PickResult.Failed("Could not read that file") }
        }
    }

    override suspend fun save(name: String, mimeType: String, bytes: ByteArray): Boolean =
        withContext(Dispatchers.IO) {
            val file = choose("Save file", FileDialog.SAVE, suggestedName = name) ?: return@withContext false
            runCatching { file.writeBytes(bytes) }.isSuccess
        }

    private fun choose(title: String, mode: Int, suggestedName: String?): File? {
        val dialog = FileDialog(null as Frame?, title, mode)
        suggestedName?.let { dialog.file = it }
        dialog.isVisible = true
        val directory = dialog.directory ?: return null
        val name = dialog.file ?: return null
        return File(directory, name)
    }

    private fun mimeTypeOf(file: File): String =
        runCatching { Files.probeContentType(file.toPath()) }.getOrNull()
            ?: when (file.extension.lowercase()) {
                "jpg", "jpeg" -> "image/jpeg"
                "png" -> "image/png"
                "gif" -> "image/gif"
                "webp" -> "image/webp"
                "pdf" -> "application/pdf"
                "txt" -> "text/plain"
                else -> "application/octet-stream"
            }
}
