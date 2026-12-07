package app.meshlink

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import app.meshlink.engine.OutgoingFile
import app.meshlink.platform.FileAccess
import app.meshlink.platform.PickResult
import app.meshlink.ui.components.formatBytes
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * [FileAccess] through the system document picker and "save as" screen. Photos larger than
 * [PHOTO_TARGET_BYTES] are shrunk to a JPEG so they cross Bluetooth quickly. Create it in
 * `onCreate`: it registers activity-result launchers.
 */
class AndroidFileAccess(private val activity: ComponentActivity) : FileAccess {

    private var pickAnswer: CompletableDeferred<Uri?>? = null
    private var saveAnswer: CompletableDeferred<Uri?>? = null

    private val openLauncher = activity.registerForActivityResult(ActivityResultContracts.OpenDocument()) {
        pickAnswer?.complete(it)
    }

    private val createLauncher = activity.registerForActivityResult(CreateDocument()) {
        saveAnswer?.complete(it)
    }

    override suspend fun pick(maxBytes: Int): PickResult {
        val answer = CompletableDeferred<Uri?>()
        pickAnswer?.cancel()
        pickAnswer = answer
        openLauncher.launch(arrayOf("*/*"))
        val uri = answer.await() ?: return PickResult.Cancelled
        return withContext(Dispatchers.IO) {
            runCatching { read(uri, maxBytes) }.getOrElse { PickResult.Failed("Could not read that file") }
        }
    }

    override suspend fun save(name: String, mimeType: String, bytes: ByteArray): Boolean {
        val answer = CompletableDeferred<Uri?>()
        saveAnswer?.cancel()
        saveAnswer = answer
        createLauncher.launch(name to mimeType)
        val uri = answer.await() ?: return false
        return withContext(Dispatchers.IO) {
            runCatching {
                activity.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } != null
            }.getOrDefault(false)
        }
    }

    private fun read(uri: Uri, maxBytes: Int): PickResult {
        val resolver = activity.contentResolver
        val (name, size) = describe(activity, uri)
        val mimeType = resolver.getType(uri) ?: "application/octet-stream"
        if (mimeType.startsWith("image/") && size > PHOTO_TARGET_BYTES) {
            val shrunk = shrinkPhoto(uri, minOf(PHOTO_TARGET_BYTES, maxBytes))
                ?: return PickResult.Failed("Could not shrink that photo enough to send")
            return PickResult.Picked(OutgoingFile(name.substringBeforeLast('.') + ".jpg", "image/jpeg", shrunk))
        }
        if (size > maxBytes) {
            return PickResult.Failed("Files can be up to ${formatBytes(maxBytes)}. This one is ${formatBytes(size)}.")
        }
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
            ?: return PickResult.Failed("Could not read that file")
        if (bytes.isEmpty()) return PickResult.Failed("That file is empty")
        if (bytes.size > maxBytes) {
            return PickResult.Failed("Files can be up to ${formatBytes(maxBytes)}.")
        }
        return PickResult.Picked(OutgoingFile(name, mimeType, bytes))
    }

    /** Scales the photo down and lowers JPEG quality until it fits in [limit] bytes. */
    private fun shrinkPhoto(uri: Uri, limit: Int): ByteArray? {
        val resolver = activity.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        if (longest <= 0) return null
        var sample = 1
        while (longest / (sample * 2) >= PHOTO_MAX_EDGE) sample *= 2
        val decoded = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        val scale = minOf(1f, PHOTO_MAX_EDGE.toFloat() / maxOf(decoded.width, decoded.height))
        val bitmap = if (scale < 1f) {
            Bitmap.createScaledBitmap(decoded, (decoded.width * scale).toInt(), (decoded.height * scale).toInt(), true)
        } else {
            decoded
        }
        for (quality in intArrayOf(80, 65, 50, 35)) {
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            if (out.size() <= limit) return out.toByteArray()
        }
        return null
    }

    /** "Save as" with the file's own name and type. */
    private class CreateDocument : ActivityResultContract<Pair<String, String>, Uri?>() {
        override fun createIntent(context: Context, input: Pair<String, String>): Intent =
            Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType(input.second)
                .putExtra(Intent.EXTRA_TITLE, input.first)

        override fun parseResult(resultCode: Int, intent: Intent?): Uri? = intent?.data
    }

    private companion object {
        /** Photos above this are shrunk before sending. */
        const val PHOTO_TARGET_BYTES = 300 * 1024

        /** Longest edge of a shrunk photo, in pixels. */
        const val PHOTO_MAX_EDGE = 1600

        fun describe(context: Context, uri: Uri): Pair<String, Int> {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    val name = if (nameIndex >= 0) cursor.getString(nameIndex) else null
                    val size = if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) cursor.getLong(sizeIndex) else -1L
                    return (name ?: "file") to size.coerceIn(-1L, Int.MAX_VALUE.toLong()).toInt()
                }
            }
            return "file" to -1
        }
    }
}
