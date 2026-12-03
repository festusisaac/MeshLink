package app.meshlink

import android.bluetooth.BluetoothAdapter
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import app.meshlink.permissions.MeshPermissions
import app.meshlink.platform.DeviceSetup
import app.meshlink.platform.SetupStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * [DeviceSetup] for Android: runtime permission prompts, Bluetooth and Location settings, and the
 * relay [MeshService]. Create it in `onCreate` (it registers activity-result launchers) and call
 * [refresh] from `onResume`, since radios can change while the app is in the background.
 */
class AndroidDeviceSetup(private val activity: ComponentActivity) : DeviceSetup {

    private val application = activity.application as MeshLinkApplication
    private val mutableStatus = MutableStateFlow(read())
    private var askedForNearby = false
    private var askedForNotifications = false

    override val status: StateFlow<SetupStatus> = mutableStatus.asStateFlow()

    private val nearbyLauncher = activity.registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { onNearbyAnswered() }

    private val notificationLauncher = activity.registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { refresh() }

    private val bluetoothLauncher = activity.registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { refresh() }

    /**
     * Re-reads permissions and radio switches. When Bluetooth or Location has just come back on,
     * restarts the node so Nearby scans again with every radio.
     */
    fun refresh() {
        val before = mutableStatus.value
        val now = read()
        mutableStatus.value = now
        val radioCameBack = (!before.bluetoothOn && now.bluetoothOn) || (!before.locationOn && now.locationOn)
        if (radioCameBack && now.nearbyAllowed) {
            activity.lifecycleScope.launch { application.runtime.restart() }
        }
    }

    /** Starts the relay service if the user wants it, Nearby is allowed and a name is set. */
    fun startIfReady() {
        if (!application.relayingWanted || !MeshPermissions.nearbyGranted(activity)) return
        activity.lifecycleScope.launch {
            if (application.runtime.loadIdentity() != null) MeshService.start(activity)
        }
    }

    override fun requestNearbyPermissions() {
        val missing = MeshPermissions.missingNearby(activity)
        when {
            missing.isEmpty() -> onNearbyAnswered()
            // Android stops showing the prompt after repeated denials: send the user to settings.
            askedForNearby && missing.none(activity::shouldShowRequestPermissionRationale) -> openAppSettings()
            else -> {
                askedForNearby = true
                nearbyLauncher.launch(missing.toTypedArray())
            }
        }
    }

    override fun requestNotifications() {
        val canPrompt = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !MeshPermissions.notificationsAllowed(activity)
        if (canPrompt && !askedForNotifications) {
            askedForNotifications = true
            notificationLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        } else {
            openNotificationSettings()
        }
    }

    override fun turnOnBluetooth() {
        val launched = try {
            bluetoothLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            true
        } catch (_: SecurityException) {
            false
        } catch (_: ActivityNotFoundException) {
            false
        }
        if (!launched) open(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
    }

    override fun turnOnLocation() {
        open(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
    }

    override fun startRelaying() {
        application.relayingWanted = true
        startIfReady()
    }

    override fun stopRelaying() {
        application.relayingWanted = false
        MeshService.stop(activity)
    }

    private fun onNearbyAnswered() {
        refresh()
        if (!MeshPermissions.nearbyGranted(activity)) return
        // A node started before the grant has a dead Nearby transport: restart it.
        activity.lifecycleScope.launch {
            application.runtime.restart()
            startIfReady()
        }
    }

    private fun read() = SetupStatus(
        nearbyAllowed = MeshPermissions.nearbyGranted(activity),
        notificationsAllowed = MeshPermissions.notificationsAllowed(activity),
        bluetoothOn = MeshPermissions.isBluetoothEnabled(activity),
        locationOn = MeshPermissions.isLocationReady(activity),
    )

    private fun openAppSettings() {
        open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", activity.packageName, null)))
    }

    private fun openNotificationSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName))
        } else {
            openAppSettings()
        }
    }

    private fun open(intent: Intent) {
        try {
            activity.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            // Nothing to open on this device; the screen keeps showing the button.
        }
    }
}
