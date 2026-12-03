package app.meshlink

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeContentPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.meshlink.model.AlertCategory
import app.meshlink.model.Identity
import app.meshlink.platform.PlatformCapabilities
import app.meshlink.runtime.MeshNode
import app.meshlink.runtime.MeshRuntime
import app.meshlink.transport.HubClient
import kotlinx.coroutines.launch

/**
 * Root composable shared by Android and desktop.
 *
 * For now this is a minimal backend console for trying the mesh on real devices; the full
 * screens replace it.
 *
 * @param onOnboarded called after the user picks a name (Android starts its service here).
 */
@Composable
fun App(
    runtime: MeshRuntime,
    capabilities: PlatformCapabilities,
    onOnboarded: () -> Unit = {},
) {
    MaterialTheme {
        Surface(modifier = Modifier.fillMaxSize()) {
            val identity by runtime.identity.collectAsState()
            val node by runtime.node.collectAsState()
            var loaded by remember { mutableStateOf(false) }
            val scope = rememberCoroutineScope()
            LaunchedEffect(runtime) {
                runtime.loadIdentity()
                loaded = true
            }
            Column(
                modifier = Modifier.safeContentPadding().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val currentIdentity = identity
                val currentNode = node
                when {
                    !loaded -> Text("Loading…")
                    currentIdentity == null -> NameForm { name ->
                        scope.launch { runtime.onboard(name).onSuccess { onOnboarded() } }
                    }

                    currentNode == null -> Text("${currentIdentity.name}: mesh not running")
                    else -> NodeConsole(currentIdentity, currentNode, capabilities)
                }
            }
        }
    }
}

@Composable
private fun NameForm(onSubmit: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    Text("MeshLink", style = MaterialTheme.typography.headlineMedium)
    Text("Messages hop phone to phone, no internet needed. Choose a name others will see.")
    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Your name") })
    Button(onClick = { onSubmit(name) }, enabled = name.isNotBlank()) { Text("Start") }
}

@Composable
private fun NodeConsole(identity: Identity, node: MeshNode, capabilities: PlatformCapabilities) {
    val scope = rememberCoroutineScope()
    val peers by node.engine.peers.collectAsState()
    val messages by node.engine.messages.collectAsState()
    val log by node.engine.log.collectAsState()

    Text("${identity.name} · ${identity.nodeId.take(SHORT_ID)}", style = MaterialTheme.typography.titleMedium)
    Text("Peers: " + peers.joinToString { "${it.name} (${it.transport})" }.ifEmpty { "none yet" })

    node.hubServer?.let { server ->
        val state by server.serverState.collectAsState()
        Text(
            if (state.isRunning) {
                "Hub: ${state.urls.joinToString().ifEmpty { "no network" }} · ${state.connectedClients} phone(s)"
            } else {
                "Hub offline ${state.error.orEmpty()}"
            },
        )
    }
    if (capabilities.joinsHub) node.hubClient?.let { HubControls(it) }

    Button(onClick = {
        scope.launch { node.engine.sendAlert(AlertCategory.GENERAL, "Test alert from ${identity.name}") }
    }) { Text("Send test alert") }

    HorizontalDivider()
    LazyColumn(modifier = Modifier.fillMaxWidth()) {
        items(messages, key = { it.id }) { message ->
            Text("[${message.category ?: message.type}] ${message.body} — via ${message.path.joinToString(" → ")}")
        }
        item { HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp)) }
        items(log.asReversed().take(LOG_LINES)) { entry ->
            Text(entry.text, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun HubControls(hubClient: HubClient) {
    val state by hubClient.connectionState.collectAsState()
    var address by remember { mutableStateOf("") }
    var inputError by remember { mutableStateOf<String?>(null) }
    OutlinedTextField(
        value = address,
        onValueChange = { address = it },
        label = { Text("Hub IP (shown on the laptop)") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = {
            inputError = hubClient.connect(address).exceptionOrNull()?.message
        }) { Text("Connect") }
        OutlinedButton(onClick = hubClient::disconnect) { Text("Stop") }
    }
    Text("Hub link: ${inputError ?: state}", style = MaterialTheme.typography.bodySmall)
}

private const val SHORT_ID = 8
private const val LOG_LINES = 30
