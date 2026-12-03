package app.meshlink

import android.app.Application
import app.meshlink.data.FileStorage
import app.meshlink.runtime.MeshRuntime
import app.meshlink.transport.LanClientTransport
import app.meshlink.transport.NearbyTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Holds the process-wide [MeshRuntime]. The activity and [MeshService] share it, so the mesh
 * keeps running in the service while the UI comes and goes.
 */
class MeshLinkApplication : Application() {

    /** Scope for the mesh; lives as long as the process. */
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * `false` once the user switches relaying off, so opening the app again doesn't quietly turn
     * it back on. Resets when the process restarts.
     */
    @Volatile
    var relayingWanted: Boolean = true

    val runtime: MeshRuntime by lazy {
        MeshRuntime(
            storage = FileStorage(filesDir),
            createTransports = { identity ->
                listOf(
                    NearbyTransport(this, identity, appScope),
                    LanClientTransport(appScope),
                )
            },
            scope = appScope,
            ioDispatcher = Dispatchers.IO,
        )
    }
}
