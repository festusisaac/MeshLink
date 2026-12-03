package app.meshlink.net

import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.SocketException

/** Finds the addresses phones on the same network can use to reach this computer. */
object NetworkInfo {

    private val virtualAdapterHints = listOf(
        "virtualbox", "vmware", "hyper-v", "vethernet", "wsl", "docker", "loopback", "tap-", "tun",
    )

    /**
     * Returns this machine's IPv4 addresses on real, active interfaces, skipping loopback,
     * link-local and virtual adapters. Private addresses (e.g. a phone hotspot's `192.168.x.x`)
     * come first.
     */
    fun localIpv4Addresses(): List<String> {
        val interfaces = try {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
        } catch (_: SocketException) {
            emptyList()
        }
        return interfaces
            .filter(::isUsable)
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .filterNot { it.isLoopbackAddress || it.isLinkLocalAddress }
            .sortedByDescending { it.isSiteLocalAddress }
            .mapNotNull { it.hostAddress }
            .distinct()
    }

    private fun isUsable(networkInterface: NetworkInterface): Boolean = try {
        val label = "${networkInterface.name} ${networkInterface.displayName}".lowercase()
        networkInterface.isUp &&
            !networkInterface.isLoopback &&
            !networkInterface.isVirtual &&
            virtualAdapterHints.none { it in label }
    } catch (_: SocketException) {
        false
    }
}
