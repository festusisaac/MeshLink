package app.meshlink

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import app.meshlink.permissions.MeshPermissions
import app.meshlink.platform.PlatformCapabilities
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val meshApplication: MeshLinkApplication get() = application as MeshLinkApplication

    private var locationDialog: AlertDialog? = null

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { onPermissionsAnswered() }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        setContent {
            App(
                runtime = meshApplication.runtime,
                capabilities = PlatformCapabilities.Android,
                onOnboarded = ::startMeshIfReady,
            )
        }
        requestMissingPermissions()
    }

    override fun onResume() {
        super.onResume()
        promptForLocationIfOff()
    }

    override fun onDestroy() {
        locationDialog?.dismiss()
        super.onDestroy()
    }

    private fun requestMissingPermissions() {
        val missing = MeshPermissions.missing(this)
        if (missing.isEmpty()) {
            startMeshIfReady()
        } else {
            permissionLauncher.launch(missing.toTypedArray())
        }
    }

    /**
     * A node started before the permissions were granted has a dead Nearby transport, so restart
     * it with fresh transports, then make sure the service runs.
     */
    private fun onPermissionsAnswered() {
        if (!MeshPermissions.allGranted(this)) return
        lifecycleScope.launch {
            meshApplication.runtime.restart()
            startMeshIfReady()
        }
        promptForLocationIfOff()
    }

    /** Starts the relay service once permissions are granted and the user has a name. */
    private fun startMeshIfReady() {
        if (!MeshPermissions.allGranted(this)) return
        lifecycleScope.launch {
            if (meshApplication.runtime.loadIdentity() != null) MeshService.start(this@MainActivity)
        }
    }

    /**
     * Nearby cannot discover other phones while the system Location switch is off. Ask the user
     * to turn it on; the Nearby transport retries by itself once it is on.
     */
    private fun promptForLocationIfOff() {
        val bluetoothOn = MeshPermissions.isBluetoothEnabled(this)
        val locationOn = MeshPermissions.isLocationReady(this)
        if (!MeshPermissions.allGranted(this) || (bluetoothOn && locationOn)) {
            locationDialog?.dismiss()
            return
        }
        if (locationDialog?.isShowing == true) return
        val (title, message, action) = if (!bluetoothOn) {
            Triple(
                "Turn on Bluetooth",
                "MeshLink uses Bluetooth to find and talk to nearby phones.",
                Settings.ACTION_BLUETOOTH_SETTINGS,
            )
        } else {
            Triple(
                "Turn on Location",
                "MeshLink needs Location switched on to find nearby phones over Bluetooth and " +
                    "Wi-Fi. Your location is never used or shared.",
                Settings.ACTION_LOCATION_SOURCE_SETTINGS,
            )
        }
        locationDialog = AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("Open settings") { _, _ -> startActivity(Intent(action)) }
            .setNegativeButton("Not now", null)
            .show()
    }
}
