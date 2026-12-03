package app.meshlink

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.meshlink.runtime.MeshNode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Foreground service that keeps the mesh relaying with the screen off. It starts the shared
 * [app.meshlink.runtime.MeshRuntime], keeps the "N nearby" notification current and notifies
 * the user about new alerts and direct messages.
 */
class MeshService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observing = false

    private val application: MeshLinkApplication get() = applicationContext as MeshLinkApplication

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        MeshNotifications.createChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopRelaying()
            return START_NOT_STICKY
        }
        if (!enterForeground()) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!observing) {
            observing = true
            serviceScope.launch {
                application.runtime.start()
                application.runtime.node.collectLatest { node -> node?.let { observe(it) } }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    /**
     * Enters the foreground. The location type lets Nearby keep scanning while the app is in the
     * background (location is usually granted "while in use" only). Android refuses that type when
     * the service is started from the background, so fall back to connectedDevice alone; Nearby
     * then retries until the app is opened again.
     */
    private fun enterForeground(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return startForegroundAs(0)
        val connectedDevice = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        return startForegroundAs(connectedDevice or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION) ||
            startForegroundAs(connectedDevice)
    }

    private fun startForegroundAs(type: Int): Boolean = try {
        ServiceCompat.startForeground(
            this,
            MeshNotifications.RELAY_NOTIFICATION_ID,
            MeshNotifications.relaying(this, nearbyCount = 0),
            type,
        )
        true
    } catch (_: SecurityException) {
        // Android 14+ refuses a type whose permissions are missing or not usable right now.
        false
    } catch (_: IllegalStateException) {
        // Starting a foreground service from the background is not allowed here.
        false
    }

    private suspend fun observe(node: MeshNode) = coroutineScope {
        launch {
            node.engine.peers.collect { peers ->
                MeshNotifications.updateRelaying(this@MeshService, peers.size)
            }
        }
        launch {
            var knownIds: Set<String>? = null
            node.engine.messages.collect { messages ->
                val previous = knownIds
                knownIds = messages.mapTo(HashSet()) { it.id }
                if (previous == null) return@collect
                messages
                    .filter { it.id !in previous && it.senderId != node.identity.nodeId }
                    .forEach { MeshNotifications.showIncoming(this@MeshService, it) }
            }
        }
    }

    private fun stopRelaying() {
        val app = application
        app.relayingWanted = false
        app.appScope.launch { app.runtime.stop() }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    companion object {
        /** Intent action that stops relaying, used by the notification's Stop button. */
        const val ACTION_STOP: String = "app.meshlink.action.STOP"

        /** Starts relaying in the foreground. Grant the Nearby permissions first. */
        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, MeshService::class.java))
        }

        /** Stops relaying and saves messages. Call from the foreground (e.g. the Network switch). */
        fun stop(context: Context) {
            context.startService(Intent(context, MeshService::class.java).setAction(ACTION_STOP))
        }
    }
}
