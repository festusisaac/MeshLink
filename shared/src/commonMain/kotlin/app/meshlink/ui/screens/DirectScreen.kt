package app.meshlink.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.meshlink.engine.OutgoingFile
import app.meshlink.model.MeshMessage
import app.meshlink.model.MessageType
import app.meshlink.ui.components.AttachmentActions
import app.meshlink.ui.components.AttachmentView
import app.meshlink.ui.components.Avatar
import app.meshlink.ui.components.IconTapTarget
import app.meshlink.ui.components.InfoNote
import app.meshlink.ui.components.MeshIcons
import app.meshlink.ui.components.MeshTextField
import app.meshlink.ui.components.PendingAttachment
import app.meshlink.ui.dayLabel
import app.meshlink.ui.hops
import app.meshlink.ui.phones
import app.meshlink.ui.relativeTime
import app.meshlink.ui.relays
import app.meshlink.ui.rememberNow
import app.meshlink.ui.theme.MeshColors
import app.meshlink.ui.theme.MeshTheme
import app.meshlink.util.formatClockTime
import app.meshlink.util.localDayNumber

/**
 * One conversation: bubbles with how each message travelled, and a reply box.
 *
 * @param deliveries for messages this phone sent: how many phones each was handed to.
 * @param canSend `false` while relaying is off.
 * @param attachment the file chosen to go with the next message, if any.
 * @param error why picking or sending a file failed, if it did.
 */
@Composable
fun DirectScreen(
    contact: Contact,
    messages: List<MeshMessage>,
    myNodeId: String,
    deliveries: Map<String, Int>,
    canSend: Boolean,
    onBack: () -> Unit,
    onSend: (String) -> Unit,
    attachments: AttachmentActions = AttachmentActions.None,
    attachment: OutgoingFile? = null,
    error: String? = null,
    onAttach: () -> Unit = {},
    onRemoveAttachment: () -> Unit = {},
) {
    val now = rememberNow()
    val thread = messages
        .filter { it.type == MessageType.DIRECT }
        .filter {
            (it.senderId == contact.nodeId && it.recipientId == myNodeId) ||
                (it.senderId == myNodeId && it.recipientId == contact.nodeId)
        }
        .sortedBy { it.createdAt }
    val listState = rememberLazyListState()
    LaunchedEffect(thread.size) {
        if (thread.isNotEmpty()) listState.animateScrollToItem(listState.layoutInfo.totalItemsCount)
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        Header(contact, thread.lastOrNull { it.senderId == contact.nodeId }, now, onBack)

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (thread.isEmpty()) {
                item {
                    Text(
                        "No messages yet. Write the first one below.",
                        style = MeshTheme.type.body14.copy(color = MeshColors.Muted),
                        modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
                    )
                }
            }
            var previousDay: Long? = null
            thread.forEach { message ->
                val day = localDayNumber(message.createdAt)
                if (day != previousDay) {
                    previousDay = day
                    item(key = "day-$day") { DayChip(dayLabel(message.createdAt, now)) }
                }
                item(key = message.id) {
                    if (message.senderId == myNodeId) {
                        OutgoingBubble(message, deliveries[message.id] ?: 0, attachments)
                    } else {
                        IncomingBubble(message, attachments)
                    }
                }
            }
        }

        InfoNote(
            "Messages travel through other people’s phones. Don’t share passwords or private details in v1.",
            showIcon = false,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
        )
        error?.let {
            Text(
                it,
                style = MeshTheme.type.body13.copy(color = MeshColors.Danger),
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
            )
        }
        ReplyBar(contact.name, canSend, attachment, onAttach, onRemoveAttachment, onSend)
    }
}

@Composable
private fun Header(contact: Contact, lastIncoming: MeshMessage?, now: Long, onBack: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(MeshColors.Surface)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        IconTapTarget(MeshIcons.Back, "Back", onBack)
        Avatar(contact.name, size = 40.dp)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(contact.name, style = MeshTheme.type.label16)
            val subtitle = when {
                contact.nearby -> "Nearby now"
                lastIncoming != null -> {
                    val hops = lastIncoming.hops
                    "Last heard ${relativeTime(lastIncoming.createdAt, now).lowercase()} · " +
                        if (hops == 1) "1 hop away" else "$hops hops away"
                }
                else -> "Not heard from directly yet"
            }
            Text(subtitle, style = MeshTheme.type.caption12.copy(color = MeshColors.Muted))
        }
    }
    Box(Modifier.fillMaxWidth().size(1.dp).background(MeshColors.Border))
}

@Composable
private fun DayChip(text: String) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Text(
            text,
            style = MeshTheme.type.caption12.copy(color = MeshColors.InkSoft),
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(MeshColors.Sand)
                .padding(horizontal = 12.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun IncomingBubble(message: MeshMessage, attachments: AttachmentActions) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
        Column(Modifier.widthIn(max = 300.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val shape = RoundedCornerShape(16.dp, 16.dp, 16.dp, 4.dp)
            message.attachment?.let { AttachmentView(it, attachments, background = MeshColors.Surface) }
            if (message.attachment?.name != message.body) Text(
                message.body,
                style = MeshTheme.type.body15,
                modifier = Modifier
                    .clip(shape)
                    .background(MeshColors.Surface)
                    .border(1.dp, MeshColors.Border, shape)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            )
            val route = message.relays?.let { "via $it" } ?: "direct"
            Text(
                "${formatClockTime(message.createdAt)} · $route",
                style = MeshTheme.type.caption12.copy(color = MeshColors.Muted),
            )
        }
    }
}

@Composable
private fun OutgoingBubble(message: MeshMessage, handedTo: Int, attachments: AttachmentActions) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        Column(
            Modifier.widthIn(max = 300.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            message.attachment?.let { AttachmentView(it, attachments, background = MeshColors.PrimarySoft) }
            if (message.attachment?.name != message.body) Text(
                message.body,
                style = MeshTheme.type.body15.copy(color = MeshColors.Surface),
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp))
                    .background(MeshColors.Primary)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            )
            val passedOn = handedTo > 0
            val color = if (passedOn) MeshColors.Primary else MeshColors.Amber
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(
                    if (passedOn) MeshIcons.Check else MeshIcons.Clock,
                    null,
                    tint = color,
                    modifier = Modifier.size(14.dp),
                )
                val time = formatClockTime(message.createdAt)
                Text(
                    if (passedOn) "$time · Passed on to ${phones(handedTo)}" else "Carrying · will send when someone is nearby",
                    style = MeshTheme.type.caption12.copy(color = color, fontWeight = FontWeight.Medium),
                )
            }
        }
    }
}

@Composable
private fun ReplyBar(
    name: String,
    canSend: Boolean,
    attachment: OutgoingFile?,
    onAttach: () -> Unit,
    onRemoveAttachment: () -> Unit,
    onSend: (String) -> Unit,
) {
    val text = rememberTextFieldState()
    val ready = canSend && (text.text.isNotBlank() || attachment != null)
    val send = {
        if (ready) {
            onSend(text.text.toString())
            text.clearText()
        }
    }
    Column(Modifier.fillMaxWidth().background(MeshColors.Surface)) {
        Box(Modifier.fillMaxWidth().size(1.dp).background(MeshColors.Border))
        attachment?.let {
            PendingAttachment(it, onRemoveAttachment, Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp))
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconTapTarget(MeshIcons.Paperclip, "Attach a photo or file", onAttach, tint = MeshColors.InkSoft)
            MeshTextField(
                state = text,
                maxLength = MAX_LENGTH,
                placeholder = if (canSend) "Write a message" else "Turn on relaying to send",
                minHeight = 48.dp,
                radius = 999.dp,
                background = MeshColors.Ground,
                textStyle = MeshTheme.type.body15,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                accessibleLabel = "Message to $name",
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Send,
                ),
                onSubmit = send,
                modifier = Modifier.weight(1f),
            )
            Box(
                Modifier
                    .size(48.dp)
                    .alpha(if (ready) 1f else 0.45f)
                    .clip(CircleShape)
                    .background(MeshColors.Primary)
                    .clickable(enabled = ready, role = Role.Button, onClick = send)
                    .semantics { contentDescription = "Send" },
                contentAlignment = Alignment.Center,
            ) {
                Icon(MeshIcons.Send, null, tint = MeshColors.Surface, modifier = Modifier.size(20.dp))
            }
        }
    }
}

private const val MAX_LENGTH = 500
