package app.meshlink

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import app.meshlink.data.FileStorage
import app.meshlink.platform.DesktopFileAccess
import app.meshlink.platform.PlatformCapabilities
import app.meshlink.platform.RuntimeDeviceSetup
import app.meshlink.resources.Res
import app.meshlink.resources.app_icon
import app.meshlink.runtime.MeshRuntime
import app.meshlink.transport.LanServerTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.painterResource

fun main() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val runtime = MeshRuntime(
        storage = FileStorage(),
        createTransports = { listOf(LanServerTransport()) },
        scope = appScope,
        ioDispatcher = Dispatchers.IO,
    )
    val setup = RuntimeDeviceSetup(runtime, appScope)
    appScope.launch { runtime.start() }

    application {
        Window(
            onCloseRequest = {
                // Save messages and release the hub port before quitting.
                runBlocking { runtime.stop() }
                exitApplication()
            },
            title = "MeshLink",
            icon = painterResource(Res.drawable.app_icon),
            state = rememberWindowState(placement = WindowPlacement.Maximized, size = DpSize(1280.dp, 820.dp)),
        ) {
            App(
                runtime = runtime,
                capabilities = PlatformCapabilities.Desktop,
                setup = setup,
                files = DesktopFileAccess(),
            )
        }
    }
}
