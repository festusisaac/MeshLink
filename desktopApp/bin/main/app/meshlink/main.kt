package app.meshlink

import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import app.meshlink.data.FileStorage
import app.meshlink.platform.PlatformCapabilities
import app.meshlink.runtime.MeshRuntime
import app.meshlink.transport.LanServerTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

fun main() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val runtime = MeshRuntime(
        storage = FileStorage(),
        createTransports = { listOf(LanServerTransport()) },
        scope = appScope,
        ioDispatcher = Dispatchers.IO,
    )
    appScope.launch { runtime.start() }

    application {
        Window(
            onCloseRequest = {
                // Save messages and release the hub port before quitting.
                runBlocking { runtime.stop() }
                exitApplication()
            },
            title = "MeshLink",
        ) {
            App(runtime = runtime, capabilities = PlatformCapabilities.Desktop)
        }
    }
}
