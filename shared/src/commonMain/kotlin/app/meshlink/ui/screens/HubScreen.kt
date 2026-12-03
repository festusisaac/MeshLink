package app.meshlink.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.meshlink.engine.EngineStats
import app.meshlink.engine.LogEntry
import app.meshlink.model.AlertCategory
import app.meshlink.model.Peer
import app.meshlink.transport.HubServerState
import app.meshlink.ui.components.Avatar
import app.meshlink.ui.components.ButtonKind
import app.meshlink.ui.components.MeshButton
import app.meshlink.ui.components.StatusPill
import app.meshlink.ui.components.Tag
import app.meshlink.ui.components.meshCard
import app.meshlink.ui.durationSince
import app.meshlink.ui.rememberNow
import app.meshlink.ui.theme.MeshColors
import app.meshlink.ui.theme.MeshTheme
import app.meshlink.ui.theme.colors
import app.meshlink.util.formatClockTime
import kotlinx.coroutines.delay

/**
 * The desktop hub: the address phones type, live counters, connected phones and activity.
 *
 * @param onCopy copies text to the clipboard.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HubScreen(
    server: HubServerState,
    relaying: Boolean,
    peers: List<Peer>,
    stats: EngineStats,
    log: List<LogEntry>,
    onCopy: (String) -> Unit,
    onStartRelaying: () -> Unit,
) {
    val addresses = server.urls.map(::hostFromUrl)
    val phones = peers.filter { it.transport == "lan" }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            itemVerticalAlignment = Alignment.Bottom,
        ) {
            Column {
                Text("Community hub", style = MeshTheme.type.display30.copy(letterSpacing = MeshTheme.type.display28.letterSpacing))
                Text(
                    "Phones on this Wi-Fi join the mesh through this computer.",
                    style = MeshTheme.type.body15.copy(color = MeshColors.Muted),
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            when {
                server.isRunning -> StatusPill("Hub running · port ${server.port}")
                relaying -> StatusPill("Hub starting…", foreground = MeshColors.InkSoft, background = MeshColors.Sand)
                else -> StatusPill("Hub stopped", foreground = MeshColors.InkSoft, background = MeshColors.Sand)
            }
        }

        AddressCard(server, addresses, relaying, onCopy, onStartRelaying)

        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            maxItemsInEachRow = 3,
        ) {
            listOf(
                "Phones connected" to server.connectedClients.toString(),
                "Messages stored" to stats.stored.toString(),
                "Passed on" to stats.relayed.toString(),
            ).forEach { (caption, value) ->
                Column(
                    Modifier.weight(1f).widthIn(min = 180.dp).meshCard(radius = 14.dp)
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                ) {
                    Text(caption, style = MeshTheme.type.body13.copy(color = MeshColors.Muted))
                    Text(value, style = MeshTheme.type.stat30)
                }
            }
        }

        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            maxItemsInEachRow = 2,
        ) {
            ConnectedPhones(phones, Modifier.weight(1f).widthIn(min = 320.dp))
            LiveActivity(log, Modifier.weight(1f).widthIn(min = 320.dp))
        }
    }
}

@Composable
private fun AddressCard(
    server: HubServerState,
    addresses: List<String>,
    relaying: Boolean,
    onCopy: (String) -> Unit,
    onStartRelaying: () -> Unit,
) {
    val night = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MeshColors.Night).padding(24.dp)
    val muted = MeshTheme.type.body14.copy(color = MeshColors.NightMuted)
    val primary = addresses.firstOrNull()
    Row(night, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            when {
                !relaying -> {
                    Text("The hub is off", style = MeshTheme.type.title18.copy(color = MeshColors.Surface))
                    Text("Turn on relaying so phones on this Wi-Fi can connect.", style = muted)
                }
                server.error != null -> {
                    Text("The hub couldn't start", style = MeshTheme.type.title18.copy(color = MeshColors.Surface))
                    Text(server.error, style = muted)
                }
                primary == null -> {
                    Text("Waiting for a network", style = MeshTheme.type.title18.copy(color = MeshColors.Surface))
                    Text("Connect this computer to Wi-Fi or turn on a hotspot.", style = muted)
                }
                else -> {
                    Text("On each phone, open Network › Connect to a hub and type:", style = muted)
                    Text(primary, style = MeshTheme.type.mono36)
                    val others = addresses.drop(1)
                    Text(
                        if (others.isEmpty()) {
                            "Phones must be on the same Wi-Fi or hotspot. No internet needed."
                        } else {
                            "On another network? Try ${others.joinToString()}."
                        },
                        style = MeshTheme.type.body13.copy(color = MeshColors.NightMuted),
                    )
                }
            }
        }
        when {
            !relaying -> MeshButton("Start hub", onClick = onStartRelaying, height = 44.dp, radius = 12.dp, textStyle = MeshTheme.type.label14)
            primary != null -> CopyButton(primary, onCopy)
        }
    }
}

@Composable
private fun CopyButton(address: String, onCopy: (String) -> Unit) {
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(COPIED_MS)
            copied = false
        }
    }
    MeshButton(
        text = if (copied) "Copied" else "Copy address",
        onClick = {
            onCopy(address)
            copied = true
        },
        kind = ButtonKind.Night,
        height = 44.dp,
        radius = 12.dp,
        textStyle = MeshTheme.type.label14,
    )
}

@Composable
private fun ConnectedPhones(phones: List<Peer>, modifier: Modifier) {
    val now = rememberNow()
    Column(modifier.meshCard().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Connected phones", style = MeshTheme.type.label15)
        if (phones.isEmpty()) {
            Text(
                "No phones yet. They appear here as soon as they connect.",
                style = MeshTheme.type.body14.copy(color = MeshColors.Muted),
            )
        }
        phones.forEachIndexed { index, peer ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(peer.name, size = 34.dp)
                Column(Modifier.weight(1f)) {
                    Text(peer.name, style = MeshTheme.type.body14.copy(fontWeight = FontWeight.Medium))
                    Text(
                        "Connected ${durationSince(peer.connectedAt, now)}",
                        style = MeshTheme.type.caption12.copy(color = MeshColors.Muted),
                    )
                }
                Tag("Wi-Fi", MeshColors.InkSoft, MeshColors.Sand)
            }
            if (index != phones.lastIndex) HorizontalDivider(color = MeshColors.Divider)
        }
    }
}

@Composable
private fun LiveActivity(log: List<LogEntry>, modifier: Modifier) {
    Column(modifier.meshCard().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Live activity", style = MeshTheme.type.label15)
        val recent = log.asReversed().take(ACTIVITY_LINES)
        if (recent.isEmpty()) {
            Text("Nothing yet.", style = MeshTheme.type.body14.copy(color = MeshColors.Muted))
        }
        Column(Modifier.horizontalScroll(rememberScrollState())) {
            recent.forEach { entry -> Text(activityLine(entry), style = MeshTheme.type.monoLog, softWrap = false) }
        }
    }
}

/** "10:42:07  received HEALTH alert…" with the time muted and category words coloured. */
private fun activityLine(entry: LogEntry): AnnotatedString = buildAnnotatedString {
    withStyle(SpanStyle(color = MeshColors.Muted)) { append(formatClockTime(entry.timeMs, withSeconds = true)) }
    append("  ")
    var rest = entry.text
    while (rest.isNotEmpty()) {
        val match = AlertCategory.entries
            .mapNotNull { category -> rest.indexOf(category.name).takeIf { it >= 0 }?.let { it to category } }
            .minByOrNull { it.first }
        if (match == null) {
            append(rest)
            break
        }
        val (index, category) = match
        append(rest.substring(0, index))
        withStyle(SpanStyle(color = category.colors().foreground)) { append(category.name) }
        rest = rest.substring(index + category.name.length)
    }
}

private fun hostFromUrl(url: String): String = url.removePrefix("ws://").substringBefore('/').substringBefore(':')

private const val ACTIVITY_LINES = 40
private const val COPIED_MS = 1_500L
