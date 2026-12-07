package app.meshlink.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.meshlink.engine.FileProgress
import app.meshlink.engine.OutgoingFile
import app.meshlink.model.Attachment
import app.meshlink.ui.theme.MeshColors
import app.meshlink.ui.theme.MeshTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.decodeToImageBitmap

/**
 * What the screens need to show attachments.
 *
 * @property progress how much of each file this device holds, by file ID.
 * @property load the bytes of a complete file, for previews.
 * @property save asks where to save a complete file and writes it there.
 */
class AttachmentActions(
    val progress: Map<String, FileProgress>,
    val load: suspend (String) -> ByteArray?,
    val save: (Attachment) -> Unit,
) {
    companion object {
        /** No files: nothing loads and saving does nothing. */
        val None = AttachmentActions(emptyMap(), { null }, {})
    }
}

/**
 * A received or sent file inside a card or bubble: a preview for images, otherwise its name and
 * size, with download progress until it is complete and a Save button after.
 */
@Composable
fun AttachmentView(
    attachment: Attachment,
    actions: AttachmentActions,
    modifier: Modifier = Modifier,
    background: Color = MeshColors.Ground,
) {
    val progress = actions.progress[attachment.fileId]
    val complete = progress?.complete == true
    val shape = RoundedCornerShape(12.dp)
    Column(modifier.fillMaxWidth().clip(shape).background(background)) {
        if (attachment.isImage && complete) {
            val image by produceState<ImageBitmap?>(null, attachment.fileId) {
                value = withContext(Dispatchers.Default) {
                    actions.load(attachment.fileId)?.let { runCatching { it.decodeToImageBitmap() }.getOrNull() }
                }
            }
            image?.let {
                Image(
                    it,
                    contentDescription = attachment.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 240.dp),
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(MeshIcons.File, null, tint = MeshColors.InkSoft, modifier = Modifier.size(20.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(attachment.name, style = MeshTheme.type.label14, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    statusText(attachment, progress),
                    style = MeshTheme.type.caption12.copy(color = MeshColors.Muted),
                )
            }
            if (complete) {
                IconTapTarget(MeshIcons.Download, "Save ${attachment.name}", { actions.save(attachment) })
            }
        }
        if (progress != null && !complete) {
            LinearProgressIndicator(
                progress = { progress.received.toFloat() / progress.total.coerceAtLeast(1) },
                color = MeshColors.Primary,
                trackColor = MeshColors.BorderStrong,
                drawStopIndicator = {},
                gapSize = 0.dp,
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
            )
        }
    }
}

/** A file chosen to send, shown above the send button with a way to remove it. */
@Composable
fun PendingAttachment(file: OutgoingFile, onRemove: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MeshColors.PrimarySoft)
            .border(1.dp, MeshColors.Primary.copy(alpha = 0.25f), shape)
            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(MeshIcons.Paperclip, null, tint = MeshColors.Primary, modifier = Modifier.size(18.dp))
        Column(Modifier.weight(1f)) {
            Text(file.name, style = MeshTheme.type.label14, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(formatBytes(file.bytes.size), style = MeshTheme.type.caption12.copy(color = MeshColors.Muted))
        }
        Box(contentAlignment = Alignment.Center) {
            IconTapTarget(MeshIcons.Close, "Remove ${file.name}", onRemove)
        }
    }
}

private fun statusText(attachment: Attachment, progress: FileProgress?): String {
    val size = formatBytes(attachment.size)
    return when {
        progress == null -> "$size · not on this device"
        progress.complete -> size
        progress.received == 0 -> "$size · waiting for someone who has it"
        else -> "$size · receiving ${progress.received * 100 / progress.total}%"
    }
}

/** "820 B", "12 KB" or "1.2 MB". */
fun formatBytes(bytes: Int): String = when {
    bytes < KB -> "$bytes B"
    bytes < KB * KB -> "${bytes / KB} KB"
    else -> {
        val tenths = bytes * 10L / (KB * KB)
        "${tenths / 10}.${tenths % 10} MB"
    }
}

private const val KB = 1024
