package app.meshlink.platform

import app.meshlink.runtime.MeshRuntime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * What the device allows right now, for the permissions screen and radio warnings.
 *
 * @property nearbyAllowed the runtime permissions Nearby needs are granted.
 * @property notificationsAllowed the app may post notifications.
 * @property bluetoothOn Bluetooth is switched on.
 * @property locationOn the system Location switch is on (Nearby discovery needs it).
 */
data class SetupStatus(
    val nearbyAllowed: Boolean = true,
    val notificationsAllowed: Boolean = true,
    val bluetoothOn: Boolean = true,
    val locationOn: Boolean = true,
) {
    /** `true` when the radios can find nearby phones. */
    val radiosReady: Boolean get() = nearbyAllowed && bluetoothOn && locationOn
}

/**
 * Platform actions the shared UI can trigger: permission prompts, radio settings and starting
 * or stopping relaying. Android implements it with its activity and service; desktop uses
 * [RuntimeDeviceSetup].
 */
interface DeviceSetup {

    /** Current permission and radio state. */
    val status: StateFlow<SetupStatus>

    /** Asks for the permissions Nearby needs. */
    fun requestNearbyPermissions()

    /** Asks for permission to post notifications. */
    fun requestNotifications()

    /** Asks the user to switch Bluetooth on. */
    fun turnOnBluetooth()

    /** Opens the system Location settings. */
    fun turnOnLocation()

    /** Starts relaying, e.g. the Android foreground service. */
    fun startRelaying()

    /** Stops relaying and saves messages. */
    fun stopRelaying()
}

/**
 * [DeviceSetup] for platforms with nothing to grant (desktop): everything is allowed and
 * relaying starts and stops the [runtime] directly.
 */
class RuntimeDeviceSetup(
    private val runtime: MeshRuntime,
    private val scope: CoroutineScope,
) : DeviceSetup {

    override val status: StateFlow<SetupStatus> = MutableStateFlow(SetupStatus()).asStateFlow()

    override fun requestNearbyPermissions() = Unit

    override fun requestNotifications() = Unit

    override fun turnOnBluetooth() = Unit

    override fun turnOnLocation() = Unit

    override fun startRelaying() {
        scope.launch { runtime.start() }
    }

    override fun stopRelaying() {
        scope.launch { runtime.stop() }
    }
}
