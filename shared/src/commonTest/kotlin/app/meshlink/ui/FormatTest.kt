package app.meshlink.ui

import app.meshlink.model.AlertCategory
import app.meshlink.model.MeshMessage
import app.meshlink.model.MessageType
import kotlin.test.Test
import kotlin.test.assertEquals

class FormatTest {
    private fun alert(path: List<String>, ttl: Int) = MeshMessage(
        id = "m1",
        type = MessageType.ALERT,
        category = AlertCategory.HEALTH,
        senderId = "ada-id",
        senderName = "Ada",
        body = "Clinic open",
        createdAt = 0,
        ttl = ttl,
        path = path,
    )

    @Test
    fun receivedAlertRouteListsSenderRelaysThenYou() {
        val stops = alert(path = listOf("Ada", "Bayo", "Chidi"), ttl = 8).routeStops(mine = false)

        assertEquals(
            listOf(
                RouteStop("Ada", RouteRole.Sender),
                RouteStop("Bayo", RouteRole.Relay),
                RouteStop("Chidi", RouteRole.Relay),
                RouteStop("You", RouteRole.You),
            ),
            stops,
        )
    }

    @Test
    fun ownAlertRouteIsJustThisPhone() {
        val stops = alert(path = listOf("Ada"), ttl = 10).routeStops(mine = true)

        assertEquals(listOf(RouteStop("You", RouteRole.Sender)), stops)
    }

    @Test
    fun hopsLeftCountsTheForwardedCopy() {
        assertEquals(10, alert(path = listOf("Ada"), ttl = 10).hopsLeft(mine = true))
        assertEquals(9, alert(path = listOf("Ada"), ttl = 10).hopsLeft(mine = false))
        assertEquals(0, alert(path = listOf("Ada", "Bayo"), ttl = 1).hopsLeft(mine = false))
    }

    @Test
    fun routeTextNamesRelaysAndHops() {
        assertEquals("direct · 1 hop", alert(path = listOf("Ada"), ttl = 10).routeText())
        assertEquals("via Bayo · 2 hops", alert(path = listOf("Ada", "Bayo"), ttl = 9).routeText())
    }
}
