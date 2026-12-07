package app.meshlink

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.meshlink.platform.PlatformCapabilities

class MainActivity : ComponentActivity() {

    private val meshApplication: MeshLinkApplication get() = application as MeshLinkApplication

    private lateinit var setup: AndroidDeviceSetup
    private lateinit var files: AndroidFileAccess

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setup = AndroidDeviceSetup(this)
        files = AndroidFileAccess(this)

        setContent {
            App(
                runtime = meshApplication.runtime,
                capabilities = PlatformCapabilities.Android,
                setup = setup,
                files = files,
            )
        }
        setup.startIfReady()
    }

    override fun onResume() {
        super.onResume()
        // Permissions and radios may have changed in system settings meanwhile.
        setup.refresh()
    }
}
