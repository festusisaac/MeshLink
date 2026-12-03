package app.meshlink.platform

/**
 * Which platform-specific features the shared UI may offer. Each app entry point passes its own.
 *
 * @property hostsHub the device runs the LAN hub server (desktop).
 * @property joinsHub the device can connect to a hub by IP (Android).
 * @property hasSimulator the simulator screen is available (desktop).
 * @property needsRuntimePermissions onboarding must ask for radio permissions (Android).
 */
data class PlatformCapabilities(
    val hostsHub: Boolean,
    val joinsHub: Boolean,
    val hasSimulator: Boolean,
    val needsRuntimePermissions: Boolean,
) {
    companion object {
        /** Desktop hub and simulator. */
        val Desktop: PlatformCapabilities = PlatformCapabilities(
            hostsHub = true,
            joinsHub = false,
            hasSimulator = true,
            needsRuntimePermissions = false,
        )

        /** Android phone. */
        val Android: PlatformCapabilities = PlatformCapabilities(
            hostsHub = false,
            joinsHub = true,
            hasSimulator = false,
            needsRuntimePermissions = true,
        )
    }
}
