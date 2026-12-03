package app.meshlink.net

import kotlin.test.Test
import kotlin.test.assertTrue

class NetworkInfoTest {

    @Test
    fun listsAddressesQuicklyWithoutLoopback() {
        val started = System.nanoTime()
        val addresses = NetworkInfo.localIpv4Addresses()
        val elapsedMs = (System.nanoTime() - started) / 1_000_000
        println("NetworkInfo took $elapsedMs ms: $addresses")
        assertTrue(addresses.none { it.startsWith("127.") })
        assertTrue(elapsedMs < 5_000, "Listing addresses took $elapsedMs ms")
    }
}
