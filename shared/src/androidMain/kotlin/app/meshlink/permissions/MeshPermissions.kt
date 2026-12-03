package app.meshlink.permissions

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat

/** Runtime permissions and radio checks Nearby Connections needs, by Android version. */
object MeshPermissions {

    /** Permissions Nearby needs on this device's API level. */
    fun nearby(): List<String> = buildList {
        // Nearby checks both location permissions, even on Android 12+.
        add(Manifest.permission.ACCESS_COARSE_LOCATION)
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            add(Manifest.permission.BLUETOOTH_SCAN)
            add(Manifest.permission.BLUETOOTH_ADVERTISE)
            add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.NEARBY_WIFI_DEVICES)
        }
    }

    /** Nearby permissions not yet granted. */
    fun missingNearby(context: Context): List<String> = nearby().filterNot { isGranted(context, it) }

    /** `true` when Nearby can run. */
    fun nearbyGranted(context: Context): Boolean = missingNearby(context).isEmpty()

    /** `true` if the app may post notifications (permission on Android 13+, and not blocked). */
    fun notificationsAllowed(context: Context): Boolean {
        val permitted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            isGranted(context, Manifest.permission.POST_NOTIFICATIONS)
        return permitted && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    /** `true` if Bluetooth is switched on. */
    fun isBluetoothEnabled(context: Context): Boolean {
        val manager = ContextCompat.getSystemService(context, BluetoothManager::class.java)
        return manager?.adapter?.isEnabled == true
    }

    /**
     * `true` if the system Location switch is on. Nearby discovery needs it on every Android
     * version: with Location off it fails with `MISSING_PERMISSION_ACCESS_COARSE_LOCATION` even
     * though the permission is granted.
     */
    fun isLocationReady(context: Context): Boolean {
        val manager = ContextCompat.getSystemService(context, LocationManager::class.java) ?: return false
        return LocationManagerCompat.isLocationEnabled(manager)
    }

    private fun isGranted(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}
