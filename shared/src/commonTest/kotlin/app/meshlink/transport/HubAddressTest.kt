package app.meshlink.transport

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HubAddressTest {

    @Test
    fun plainIpGetsDefaultPortAndPath() {
        assertEquals("ws://192.168.43.120:8080/mesh", HubAddress.parse(" 192.168.43.120 "))
    }

    @Test
    fun customPortIsKept() {
        assertEquals("ws://10.0.0.5:9000/mesh", HubAddress.parse("10.0.0.5:9000"))
    }

    @Test
    fun fullUrlIsNormalised() {
        assertEquals("ws://192.168.1.2:8080/mesh", HubAddress.parse("ws://192.168.1.2:8080/mesh"))
        assertEquals("ws://my-laptop.local:8080/mesh", HubAddress.parse("http://my-laptop.local"))
    }

    @Test
    fun invalidInputIsRejected() {
        assertNull(HubAddress.parse(""))
        assertNull(HubAddress.parse("192.168.1.2:notaport"))
        assertNull(HubAddress.parse("192.168.1.2:70000"))
        assertNull(HubAddress.parse("bad host"))
    }
}
