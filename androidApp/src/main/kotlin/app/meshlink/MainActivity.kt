package app.meshlink

import android.os.Bundle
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

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { startMeshIfReady() }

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

    private fun requestMissingPermissions() {
        val missing = MeshPermissions.missing(this)
        if (missing.isEmpty()) {
            startMeshIfReady()
        } else {
            permissionLauncher.launch(missing.toTypedArray())
        }
    }

    /** Starts the relay service once permissions are granted and the user has a name. */
    private fun startMeshIfReady() {
        if (!MeshPermissions.allGranted(this)) return
        lifecycleScope.launch {
            if (meshApplication.runtime.loadIdentity() != null) MeshService.start(this@MainActivity)
        }
    }
}
