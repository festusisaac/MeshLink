package app.meshlink

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import app.meshlink.engine.EngineConfig
import app.meshlink.engine.EngineStats
import app.meshlink.engine.OutgoingFile
import app.meshlink.model.Identity
import app.meshlink.platform.DeviceSetup
import app.meshlink.platform.FileAccess
import app.meshlink.platform.PickResult
import app.meshlink.platform.PlatformCapabilities
import app.meshlink.platform.SetupStatus
import app.meshlink.runtime.MeshNode
import app.meshlink.runtime.MeshRuntime
import app.meshlink.transport.HubConnectionState
import app.meshlink.transport.HubServerState
import app.meshlink.ui.components.AttachmentActions
import app.meshlink.ui.components.MeshIcons
import app.meshlink.ui.components.MeshWordmark
import app.meshlink.ui.screens.AlertDetailScreen
import app.meshlink.ui.screens.AlertsScreen
import app.meshlink.ui.screens.ComposeAlertScreen
import app.meshlink.ui.screens.Contact
import app.meshlink.ui.screens.DirectScreen
import app.meshlink.ui.screens.HubLinkControls
import app.meshlink.ui.screens.HubScreen
import app.meshlink.ui.screens.MeshStatus
import app.meshlink.ui.screens.MessagesScreen
import app.meshlink.ui.screens.NetworkScreen
import app.meshlink.ui.screens.OnboardingScreen
import app.meshlink.ui.screens.PermissionActions
import app.meshlink.ui.screens.PermissionsScreen
import app.meshlink.ui.screens.SimulatorScreen
import app.meshlink.ui.screens.contactsOf
import app.meshlink.ui.theme.MeshColors
import app.meshlink.ui.theme.MeshTheme
import kotlinx.coroutines.launch

/** Top-level destinations. Hub and Simulator exist only where the platform offers them. */
private enum class Tab(val label: String) { Alerts("Alerts"), Messages("Messages"), Network("Network"), Hub("Hub"), Simulator("Simulator") }

/** Full-screen pages opened on top of a tab. */
private sealed interface Overlay {
    data object NewAlert : Overlay
    data class Alert(val messageId: String) : Overlay
    data class Conversation(val nodeId: String, val name: String) : Overlay
}

private val WideLayoutMinWidth = 840.dp

/**
 * Root composable shared by Android and desktop: onboarding, then the alerts, messages and
 * network screens (plus hub and simulator on desktop).
 *
 * @param setup permission prompts, radio settings and relaying control for this platform.
 * @param files file dialogs for attaching and saving files.
 */
@Composable
fun App(
    runtime: MeshRuntime,
    capabilities: PlatformCapabilities,
    setup: DeviceSetup,
    files: FileAccess,
) {
    MeshTheme {
        Box(
            Modifier
                .fillMaxSize()
                .background(MeshColors.Ground)
                .windowInsetsPadding(WindowInsets.systemBars),
        ) {
            val identity by runtime.identity.collectAsState()
            val status by setup.status.collectAsState()
            var loaded by remember { mutableStateOf(false) }
            var editingName by rememberSaveable { mutableStateOf(false) }
            var inSetupFlow by rememberSaveable { mutableStateOf(false) }
            var nameError by remember { mutableStateOf<String?>(null) }
            val scope = rememberCoroutineScope()
            LaunchedEffect(runtime) {
                runtime.loadIdentity()
                loaded = true
            }

            val currentIdentity = identity
            val askPermissions = capabilities.needsRuntimePermissions && (inSetupFlow || !status.nearbyAllowed)
            when {
                !loaded -> Unit
                currentIdentity == null || editingName -> OnboardingScreen(
                    initialName = currentIdentity?.name.orEmpty(),
                    stepText = if (capabilities.needsRuntimePermissions) "Step 1 of 2" else null,
                    error = nameError,
                    onContinue = { name ->
                        scope.launch {
                            runtime.onboard(name)
                                .onSuccess {
                                    nameError = null
                                    editingName = false
                                    inSetupFlow = capabilities.needsRuntimePermissions
                                }
                                .onFailure { nameError = it.message ?: "Could not save your name" }
                        }
                    },
                )
                askPermissions -> PermissionsScreen(
                    status = status,
                    actions = permissionActions(setup),
                    onBack = if (inSetupFlow) ({ editingName = true }) else null,
                    onStart = {
                        inSetupFlow = false
                        setup.startRelaying()
                    },
                )
                else -> MainShell(runtime, currentIdentity, capabilities, setup, files, status)
            }
        }
    }
}

private fun permissionActions(setup: DeviceSetup) = PermissionActions(
    allowNearby = setup::requestNearbyPermissions,
    turnOnBluetooth = setup::turnOnBluetooth,
    turnOnLocation = setup::turnOnLocation,
    allowNotifications = setup::requestNotifications,
)

@Composable
private fun MainShell(
    runtime: MeshRuntime,
    identity: Identity,
    capabilities: PlatformCapabilities,
    setup: DeviceSetup,
    files: FileAccess,
    status: SetupStatus,
) {
    val node by runtime.node.collectAsState()
    var tab by rememberSaveable { mutableStateOf(Tab.Alerts) }
    var overlay by remember { mutableStateOf<Overlay?>(null) }
    val tabs = buildList {
        add(Tab.Alerts)
        add(Tab.Messages)
        add(Tab.Network)
        if (capabilities.hostsHub) add(Tab.Hub)
        if (capabilities.hasSimulator) add(Tab.Simulator)
    }

    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = overlay != null || tab != Tab.Alerts,
        onBackCompleted = { if (overlay != null) overlay = null else tab = Tab.Alerts },
    )

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= WideLayoutMinWidth
        val content = @Composable {
            ScreenContent(
                tab = tab,
                overlay = overlay,
                node = node,
                identity = identity,
                capabilities = capabilities,
                setup = setup,
                files = files,
                status = status,
                showBrand = !wide,
                onTab = { tab = it },
                onOverlay = { overlay = it },
            )
        }
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                Sidebar(tabs, tab, identity, capabilities) {
                    tab = it
                    overlay = null
                }
                Box(Modifier.weight(1f).fillMaxHeight()) { content() }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxWidth()) { content() }
                if (overlay == null) {
                    BottomBar(tabs, tab) { tab = it }
                }
            }
        }
    }
}

@Composable
private fun ScreenContent(
    tab: Tab,
    overlay: Overlay?,
    node: MeshNode?,
    identity: Identity,
    capabilities: PlatformCapabilities,
    setup: DeviceSetup,
    files: FileAccess,
    status: SetupStatus,
    showBrand: Boolean,
    onTab: (Tab) -> Unit,
    onOverlay: (Overlay?) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val engine = node?.engine
    val messages = engine?.messages?.collectAsState()?.value.orEmpty()
    val peers = engine?.peers?.collectAsState()?.value.orEmpty()
    val knownNodes = engine?.knownNodes?.collectAsState()?.value.orEmpty()
    val stats = engine?.stats?.collectAsState()?.value ?: EngineStats()
    val config = EngineConfig()
    val relaying = node != null
    val fileProgress = engine?.files?.collectAsState()?.value.orEmpty()
    val attachments = AttachmentActions(
        progress = fileProgress,
        load = { fileId -> engine?.fileBytes(fileId) },
        save = { attachment ->
            scope.launch {
                val bytes = engine?.fileBytes(attachment.fileId) ?: return@launch
                files.save(attachment.name, attachment.mimeType, bytes)
            }
        },
    )
    // The file being attached belongs to the screen it was picked on.
    var pendingFile by remember(overlay) { mutableStateOf<OutgoingFile?>(null) }
    var fileError by remember(overlay) { mutableStateOf<String?>(null) }
    val attach: () -> Unit = {
        scope.launch {
            when (val result = files.pick(config.maxAttachmentBytes)) {
                is PickResult.Picked -> {
                    pendingFile = result.file
                    fileError = null
                }
                is PickResult.Failed -> fileError = result.reason
                PickResult.Cancelled -> Unit
            }
        }
    }

    when (overlay) {
        Overlay.NewAlert -> {
            var error by remember { mutableStateOf<String?>(null) }
            ComposeAlertScreen(
                nearby = peers.size,
                hopLimit = config.defaultTtl,
                maxLength = config.maxBodyLength,
                canSend = engine != null,
                error = error ?: fileError,
                attachment = pendingFile,
                onAttach = attach,
                onRemoveAttachment = { pendingFile = null },
                onClose = { onOverlay(null) },
                onSend = { category, body ->
                    val target = engine ?: return@ComposeAlertScreen
                    scope.launch {
                        target.sendAlert(category, body, pendingFile)
                            .onSuccess { onOverlay(null) }
                            .onFailure { error = it.message }
                    }
                },
            )
            return
        }
        is Overlay.Alert -> {
            val message = messages.firstOrNull { it.id == overlay.messageId }
            if (message != null) {
                val deliveries = engine?.deliveries?.collectAsState()?.value.orEmpty()
                AlertDetailScreen(
                    message = message,
                    myNodeId = identity.nodeId,
                    handedTo = deliveries[message.id] ?: 0,
                    hopLimit = config.defaultTtl,
                    onBack = { onOverlay(null) },
                    attachments = attachments,
                )
                return
            }
            // The alert expired from the store while open: fall back to the tab.
            LaunchedEffect(overlay) { onOverlay(null) }
        }
        is Overlay.Conversation -> {
            val contacts = contactsOf(messages, identity.nodeId, knownNodes, peers)
            val contact = contacts.firstOrNull { it.nodeId == overlay.nodeId }
                ?: Contact(overlay.nodeId, overlay.name, lastMessage = null, nearby = false)
            val deliveries = engine?.deliveries?.collectAsState()?.value.orEmpty()
            DirectScreen(
                contact = contact,
                messages = messages,
                myNodeId = identity.nodeId,
                deliveries = deliveries,
                canSend = engine != null,
                onBack = { onOverlay(null) },
                onSend = { text ->
                    val target = engine ?: return@DirectScreen
                    val file = pendingFile
                    pendingFile = null
                    scope.launch {
                        target.sendDirect(contact.nodeId, text, file).onFailure { fileError = it.message }
                    }
                },
                attachments = attachments,
                attachment = pendingFile,
                error = fileError,
                onAttach = attach,
                onRemoveAttachment = { pendingFile = null },
            )
            return
        }
        null -> Unit
    }

    when (tab) {
        Tab.Alerts -> AlertsScreen(
            messages = messages,
            myNodeId = identity.nodeId,
            status = MeshStatus(relaying = relaying, nearby = peers.size, setup = status),
            showBrand = showBrand,
            onOpenNetwork = { onTab(Tab.Network) },
            onNewAlert = { onOverlay(Overlay.NewAlert) },
            onOpenAlert = { onOverlay(Overlay.Alert(it.id)) },
            attachments = attachments,
        )
        Tab.Messages -> MessagesScreen(
            contacts = contactsOf(messages, identity.nodeId, knownNodes, peers),
            myNodeId = identity.nodeId,
            onOpen = { onOverlay(Overlay.Conversation(it.nodeId, it.name)) },
        )
        Tab.Network -> {
            val hubClient = node?.hubClient
            val hubState = hubClient?.connectionState?.collectAsState()?.value ?: HubConnectionState.Disconnected
            NetworkScreen(
                identity = identity,
                relaying = relaying,
                peers = peers,
                stats = stats,
                setup = status,
                permissionActions = permissionActions(setup),
                hub = if (capabilities.joinsHub && hubClient != null) {
                    HubLinkControls(hubState, hubClient::connect, hubClient::disconnect)
                } else {
                    null
                },
                peersAreHubClients = capabilities.hostsHub,
                onRelayingChange = { on -> if (on) setup.startRelaying() else setup.stopRelaying() },
            )
        }
        Tab.Hub -> {
            @Suppress("DEPRECATION")
            val clipboard = LocalClipboardManager.current
            val server = node?.hubServer?.serverState?.collectAsState()?.value ?: HubServerState()
            val log = engine?.log?.collectAsState()?.value.orEmpty()
            HubScreen(
                server = server,
                relaying = relaying,
                peers = peers,
                stats = stats,
                log = log,
                onCopy = { clipboard.setText(AnnotatedString(it)) },
                onStartRelaying = setup::startRelaying,
            )
        }
        Tab.Simulator -> SimulatorScreen()
    }
}

@Composable
private fun Sidebar(
    tabs: List<Tab>,
    selected: Tab,
    identity: Identity,
    capabilities: PlatformCapabilities,
    onSelect: (Tab) -> Unit,
) {
    Row(Modifier.fillMaxHeight()) {
        Column(
            Modifier
                .width(220.dp)
                .fillMaxHeight()
                .background(MeshColors.Surface)
                .padding(horizontal = 16.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            MeshWordmark(Modifier.padding(horizontal = 8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                tabs.forEach { tab ->
                    val active = tab == selected
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (active) MeshColors.PrimarySoft else MeshColors.Surface)
                            .clickable(role = Role.Tab) { onSelect(tab) }
                            .semantics { this.selected = active }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(
                            tab.label,
                            style = MeshTheme.type.body14.copy(
                                color = if (active) MeshColors.Primary else MeshColors.InkSoft,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            ),
                        )
                    }
                }
            }
            Box(Modifier.weight(1f))
            Text(
                buildAnnotatedString {
                    append(if (capabilities.hostsHub) "This computer: " else "This device: ")
                    withStyle(SpanStyle(color = MeshColors.Ink, fontWeight = FontWeight.SemiBold)) { append(identity.name) }
                },
                style = MeshTheme.type.body13.copy(color = MeshColors.InkSoft),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MeshColors.Ground)
                    .padding(12.dp),
            )
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(MeshColors.Border))
    }
}

@Composable
private fun BottomBar(tabs: List<Tab>, selected: Tab, onSelect: (Tab) -> Unit) {
    Column(Modifier.fillMaxWidth().background(MeshColors.Surface)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(MeshColors.Border))
        Row(Modifier.fillMaxWidth().height(72.dp)) {
            tabs.filter { it.icon != null }.forEach { tab ->
                val active = tab == selected
                val color = if (active) MeshColors.Primary else MeshColors.Muted
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(role = Role.Tab) { onSelect(tab) }
                        .semantics { this.selected = active },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                ) {
                    tab.icon?.let { Icon(it, null, tint = color, modifier = Modifier.size(22.dp)) }
                    Text(
                        tab.label,
                        style = MeshTheme.type.caption12.copy(
                            color = color,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                    )
                }
            }
        }
    }
}

/** Bottom-bar icon; desktop-only tabs have none and live in the sidebar. */
private val Tab.icon: ImageVector?
    get() = when (this) {
        Tab.Alerts -> MeshIcons.Bell
        Tab.Messages -> MeshIcons.Chat
        Tab.Network -> MeshIcons.Network
        Tab.Hub, Tab.Simulator -> null
    }
