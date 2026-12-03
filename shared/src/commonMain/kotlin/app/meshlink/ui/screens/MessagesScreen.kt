package app.meshlink.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.meshlink.model.MeshMessage
import app.meshlink.model.MessageType
import app.meshlink.model.Peer
import app.meshlink.ui.components.Avatar
import app.meshlink.ui.components.Tag
import app.meshlink.ui.components.meshCard
import app.meshlink.ui.relativeTime
import app.meshlink.ui.rememberNow
import app.meshlink.ui.theme.MeshColors
import app.meshlink.ui.theme.MeshTheme

/** Someone this phone can message: heard of, nearby, or already in a conversation. */
data class Contact(
    val nodeId: String,
    val name: String,
    val lastMessage: MeshMessage?,
    val nearby: Boolean,
)

/**
 * Everyone worth listing on the Messages tab: conversations first (newest on top), then people
 * nearby, then everyone else this phone has heard of.
 */
fun contactsOf(
    messages: List<MeshMessage>,
    myNodeId: String,
    knownNodes: Map<String, String>,
    peers: List<Peer>,
): List<Contact> {
    val directs = messages.filter { it.type == MessageType.DIRECT }
    val lastByContact = directs
        .groupBy { if (it.senderId == myNodeId) it.recipientId.orEmpty() else it.senderId }
        .filterKeys { it.isNotEmpty() }
        .mapValues { (_, list) -> list.maxBy { it.createdAt } }
    val nearbyIds = peers.mapNotNull { it.nodeId }.toSet()
    val names = buildMap {
        peers.forEach { peer -> peer.nodeId?.let { put(it, peer.name) } }
        putAll(knownNodes)
    }
    val ids = (lastByContact.keys + nearbyIds + knownNodes.keys) - myNodeId
    return ids
        .map { id ->
            val last = lastByContact[id]
            val fallbackName = last?.takeIf { it.senderId == id }?.senderName ?: id.take(SHORT_ID)
            Contact(id, names[id] ?: fallbackName, last, id in nearbyIds)
        }
        .sortedWith(
            compareByDescending<Contact> { it.lastMessage?.createdAt ?: Long.MIN_VALUE }
                .thenByDescending { it.nearby }
                .thenBy { it.name.lowercase() },
        )
}

/** The Messages tab: people to message, with the latest message of each conversation. */
@Composable
fun MessagesScreen(
    contacts: List<Contact>,
    myNodeId: String,
    onOpen: (Contact) -> Unit,
) {
    val now = rememberNow()
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        ContactList(contacts, myNodeId, now, onOpen)
    }
}

@Composable
private fun ContactList(contacts: List<Contact>, myNodeId: String, now: Long, onOpen: (Contact) -> Unit) {
    LazyColumn(
        Modifier.widthIn(max = CONTENT_MAX_WIDTH).fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 24.dp),
    ) {
        item {
            Column(Modifier.padding(horizontal = 4.dp).padding(bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Messages", style = MeshTheme.type.display28)
                Text(
                    "Notes that hop phone to phone until they reach one person. Phones on the way can read them.",
                    style = MeshTheme.type.body14.copy(color = MeshColors.Muted),
                )
            }
        }
        if (contacts.isEmpty()) {
            item {
                Column(Modifier.fillMaxWidth().meshCard().padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("No one yet", style = MeshTheme.type.label15)
                    Text(
                        "People show up here once your phone hears from them, directly or through others.",
                        style = MeshTheme.type.body14.copy(color = MeshColors.Muted),
                    )
                }
            }
        }
        if (contacts.isNotEmpty()) {
            item {
                Column(Modifier.fillMaxWidth().meshCard()) {
                    contacts.forEachIndexed { index, contact ->
                        ContactRow(contact, myNodeId, now, last = index == contacts.lastIndex) { onOpen(contact) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ContactRow(
    contact: Contact,
    myNodeId: String,
    now: Long,
    last: Boolean,
    onClick: () -> Unit,
) {
    Column(Modifier.clickable(role = Role.Button, onClick = onClick)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Avatar(contact.name, size = 40.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(contact.name, style = MeshTheme.type.label15, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val preview = contact.lastMessage?.let { message ->
                    if (message.senderId == myNodeId) "You: ${message.body}" else message.body
                } ?: if (contact.nearby) "Nearby now. Say hello." else "Heard through the mesh."
                Text(
                    preview,
                    style = MeshTheme.type.body13.copy(color = MeshColors.Muted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                contact.lastMessage?.let {
                    Text(relativeTime(it.createdAt, now), style = MeshTheme.type.caption12.copy(color = MeshColors.Muted))
                }
                if (contact.nearby) Tag("Nearby", MeshColors.Primary, MeshColors.PrimarySoft)
            }
        }
        if (!last) HorizontalDivider(color = MeshColors.Divider)
    }
}

private const val SHORT_ID = 6
