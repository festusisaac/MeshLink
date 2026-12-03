package app.meshlink.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.meshlink.engine.EngineStats
import app.meshlink.model.Identity
import app.meshlink.model.Peer
import app.meshlink.platform.SetupStatus
import app.meshlink.transport.HubConnectionState
import app.meshlink.ui.components.Avatar
import app.meshlink.ui.components.ButtonKind
import app.meshlink.ui.components.MeshButton
import app.meshlink.ui.components.MeshIcons
import app.meshlink.ui.components.MeshSwitch
import app.meshlink.ui.components.MeshTextField
import app.meshlink.ui.components.SectionLabel
import app.meshlink.ui.components.StatTile
import app.meshlink.ui.components.Tag
import app.meshlink.ui.components.meshCard
import app.meshlink.ui.theme.MeshColors
import app.meshlink.ui.theme.MeshTheme

/** Hub link controls for phones; `null` on devices that host the hub instead. */
class HubLinkControls(
    val state: HubConnectionState,
    val connect: (String) -> Result<Unit>,
    val disconnect: () -> Unit,
)

/**
 * Network: relaying switch and counters, who is in range, and (on phones) the hub link.
 *
 * @param peersAreHubClients `true` on the hub computer, where Wi-Fi peers are phones.
 */
@Composable
fun NetworkScreen(
    identity: Identity,
    relaying: Boolean,
    peers: List<Peer>,
    stats: EngineStats,
    setup: SetupStatus,
    permissionActions: PermissionActions,
    hub: HubLinkControls?,
    peersAreHubClients: Boolean,
    onRelayingChange: (Boolean) -> Unit,
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Network", style = MeshTheme.type.display28, modifier = Modifier.padding(horizontal = 4.dp))
            RelayCard(identity, relaying, peers.size, stats, onRelayingChange)
            if (relaying && !setup.radiosReady) RadioWarning(setup, permissionActions)

            SectionLabel("Nearby now", Modifier.padding(top = 4.dp))
            PeerList(peers, relaying, peersAreHubClients)

            hub?.let {
                SectionLabel("Connect to a hub", Modifier.padding(top = 4.dp))
                HubLinkCard(it, hubName = peers.firstOrNull { peer -> peer.transport == LAN }?.name)
            }
        }
    }
}

@Composable
private fun RelayCard(
    identity: Identity,
    relaying: Boolean,
    nearby: Int,
    stats: EngineStats,
    onRelayingChange: (Boolean) -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MeshColors.Night).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        Modifier.size(10.dp).clip(CircleShape)
                            .background(if (relaying) MeshColors.NightAccent else MeshColors.NightBorder),
                    )
                    Text(
                        if (relaying) "Relaying" else "Not relaying",
                        style = MeshTheme.type.label16.copy(color = MeshColors.Surface, fontWeight = FontWeight.SemiBold),
                    )
                }
                Text(
                    "You are ${identity.name} · ID ${identity.nodeId.take(ID_CHARS).uppercase()}",
                    style = MeshTheme.type.body13.copy(color = MeshColors.NightMuted),
                )
            }
            MeshSwitch(checked = relaying, onCheckedChange = onRelayingChange, label = "Relaying")
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val valueStyle = MeshTheme.type.stat22.copy(color = MeshColors.Surface)
            listOf(
                nearby.toString() to "nearby",
                stats.stored.toString() to "carrying",
                stats.relayed.toString() to "passed on",
            ).forEach { (value, caption) ->
                StatTile(
                    value = value,
                    caption = caption,
                    background = MeshColors.NightTile,
                    valueStyle = valueStyle,
                    captionColor = MeshColors.NightMuted,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun RadioWarning(setup: SetupStatus, actions: PermissionActions) {
    val (title, detail, action) = when {
        !setup.nearbyAllowed -> Triple(
            "Nearby devices not allowed",
            "MeshLink can't look for phones until you allow it.",
            "Allow" to actions.allowNearby,
        )
        !setup.bluetoothOn -> Triple(
            "Bluetooth is off",
            "Phones nearby can't be reached. Wi-Fi hubs still work.",
            "Turn on" to actions.turnOnBluetooth,
        )
        else -> Triple(
            "Location is off",
            "Android needs it on to scan for phones. Your location is never used.",
            "Turn on" to actions.turnOnLocation,
        )
    }
    Row(
        Modifier.fillMaxWidth().meshCard(background = MeshColors.DangerSoft).padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MeshTheme.type.label15.copy(color = MeshColors.Danger))
            Text(detail, style = MeshTheme.type.body13.copy(color = MeshColors.InkSoft))
        }
        MeshButton(
            text = action.first,
            onClick = action.second,
            height = 40.dp,
            radius = 10.dp,
            textStyle = MeshTheme.type.label13,
            contentPadding = PaddingValues(horizontal = 14.dp),
        )
    }
}

@Composable
private fun PeerList(peers: List<Peer>, relaying: Boolean, peersAreHubClients: Boolean) {
    Column(Modifier.fillMaxWidth().meshCard()) {
        if (peers.isEmpty()) {
            Text(
                if (relaying) {
                    "No one in range yet. Keep MeshLink open near other phones running it."
                } else {
                    "Turn on relaying to find phones nearby."
                },
                style = MeshTheme.type.body14.copy(color = MeshColors.Muted),
                modifier = Modifier.padding(16.dp),
            )
        }
        peers.forEachIndexed { index, peer ->
            PeerRow(peer, peersAreHubClients)
            if (index != peers.lastIndex) HorizontalDivider(color = MeshColors.Divider)
        }
    }
}

@Composable
private fun PeerRow(peer: Peer, peersAreHubClients: Boolean) {
    val isHub = peer.transport == LAN && !peersAreHubClients
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isHub) {
            Avatar(peer.name, background = MeshColors.Sand, foreground = MeshColors.Ink, icon = MeshIcons.Monitor)
        } else {
            Avatar(peer.name)
        }
        Text(peer.name, style = MeshTheme.type.body15.copy(fontWeight = FontWeight.Medium), modifier = Modifier.weight(1f))
        when (peer.transport) {
            LAN -> Tag(if (isHub) "Wi-Fi hub" else "Wi-Fi", MeshColors.InkSoft, MeshColors.Sand)
            else -> Tag("Nearby", MeshColors.Primary, MeshColors.PrimarySoft)
        }
    }
}

@Composable
private fun HubLinkCard(hub: HubLinkControls, hubName: String?) {
    val state = hub.state
    val address = rememberTextFieldState(hostOf(state).orEmpty())
    var inputError by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(address) { snapshotFlow { address.text.toString() }.collect { inputError = null } }
    val linked = state !is HubConnectionState.Disconnected
    val connect = {
        inputError = hub.connect(address.text.toString().trim()).exceptionOrNull()
            ?.let { "That doesn't look like an address. Try 192.168.1.20" }
    }

    Column(
        Modifier.fillMaxWidth().meshCard().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            "Type the address shown on the hub computer",
            style = MeshTheme.type.body13.copy(color = MeshColors.InkSoft),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            MeshTextField(
                state = address,
                placeholder = "192.168.1.20",
                minHeight = 46.dp,
                background = MeshColors.Ground,
                textStyle = MeshTheme.type.body15.copy(fontWeight = FontWeight.Medium),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                accessibleLabel = "Hub address",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                onSubmit = { if (!linked) connect() },
                modifier = Modifier.weight(1f),
            )
            if (linked) {
                MeshButton(
                    "Disconnect",
                    onClick = hub.disconnect,
                    kind = ButtonKind.Danger,
                    height = 46.dp,
                    radius = 12.dp,
                    textStyle = MeshTheme.type.label14,
                )
            } else {
                MeshButton(
                    "Connect",
                    onClick = connect,
                    enabled = address.text.isNotBlank(),
                    height = 46.dp,
                    radius = 12.dp,
                    textStyle = MeshTheme.type.label14,
                )
            }
        }
        val (text, color) = when {
            inputError != null -> inputError.orEmpty() to MeshColors.Danger
            state is HubConnectionState.Connected -> "Connected to ${hubName ?: "the hub"}" to MeshColors.Primary
            state is HubConnectionState.Connecting -> "Connecting…" to MeshColors.Muted
            state is HubConnectionState.WaitingToRetry ->
                "Can't reach the hub. Trying again in ${(state.retryInMs + MS_ROUND) / MS_PER_S} s." to MeshColors.Amber
            else -> "Phones on the same Wi-Fi or hotspot can share alerts through a computer." to MeshColors.Muted
        }
        StatusLine(text, color, showDot = state is HubConnectionState.Connected)
    }
}

@Composable
private fun StatusLine(text: String, color: Color, showDot: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (showDot) Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(text, style = MeshTheme.type.body13.copy(color = color, fontWeight = FontWeight.Medium))
    }
}

private fun hostOf(state: HubConnectionState): String? {
    val url = when (state) {
        is HubConnectionState.Connected -> state.url
        is HubConnectionState.Connecting -> state.url
        is HubConnectionState.WaitingToRetry -> state.url
        HubConnectionState.Disconnected -> return null
    }
    return url.removePrefix("ws://").substringBefore('/').removeSuffix(":8080")
}

private const val LAN = "lan"
private const val ID_CHARS = 4
private const val MS_PER_S = 1000
private const val MS_ROUND = 999
