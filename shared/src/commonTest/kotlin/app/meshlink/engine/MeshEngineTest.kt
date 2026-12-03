@file:OptIn(ExperimentalCoroutinesApi::class)

package app.meshlink.engine

import app.meshlink.model.AlertCategory
import app.meshlink.model.Identity
import app.meshlink.model.MeshMessage
import app.meshlink.model.MessageType
import app.meshlink.protocol.WireFrame
import app.meshlink.sim.SimLink
import app.meshlink.sim.SimRadio
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MeshEngineTest {

    private var now = START_TIME
    private var idCounter = 0
    private val clock: () -> Long = { now }
    private val newId: () -> String = { "msg-${++idCounter}" }

    private fun engine(
        scope: CoroutineScope,
        transport: FakeTransport,
        nodeId: String = ME,
        config: EngineConfig = EngineConfig(),
    ) = MeshEngine(
        identity = Identity(nodeId, nodeId.replaceFirstChar { it.uppercase() }),
        transports = listOf(transport),
        clock = clock,
        newId = newId,
        scope = scope,
        config = config,
    ).also { it.start() }

    private fun alert(
        id: String,
        ttl: Int = 5,
        createdAt: Long = now,
        path: List<String> = listOf("Ada"),
    ) = MeshMessage(
        id = id,
        type = MessageType.ALERT,
        category = AlertCategory.HEALTH,
        senderId = "ada",
        senderName = "Ada",
        body = "Clinic open",
        createdAt = createdAt,
        ttl = ttl,
        path = path,
    )

    private fun direct(id: String, recipientId: String, ttl: Int = 5) = MeshMessage(
        id = id,
        type = MessageType.DIRECT,
        senderId = "ada",
        senderName = "Ada",
        recipientId = recipientId,
        body = "Hi",
        createdAt = now,
        ttl = ttl,
        path = listOf("Ada"),
    )

    /** Starts an engine with peers "a" and "b" connected and their handshake frames cleared. */
    private fun TestScope.engineWithTwoPeers(transport: FakeTransport): MeshEngine {
        val engine = engine(backgroundScope, transport)
        transport.connect("a")
        transport.connect("b")
        runCurrent()
        transport.clearSent()
        return engine
    }

    @Test
    fun sentMessageHasDefaultTtlAndOwnPath() = runTest {
        val transport = FakeTransport()
        val engine = engineWithTwoPeers(transport)

        val message = engine.sendAlert(AlertCategory.EMERGENCY, "  Flood!  ").getOrThrow()

        assertEquals(EngineConfig().defaultTtl, message.ttl)
        assertEquals(listOf("Me"), message.path)
        assertEquals("Flood!", message.body)
        assertEquals(listOf(message), transport.messagesSentTo("a"))
        assertEquals(listOf(message), transport.messagesSentTo("b"))
        assertEquals(listOf(message), engine.messages.value)
    }

    @Test
    fun blankOrTooLongBodyIsRejected() = runTest {
        val transport = FakeTransport()
        val engine = engineWithTwoPeers(transport)

        assertTrue(engine.sendAlert(AlertCategory.GENERAL, "   ").isFailure)
        assertTrue(engine.sendAlert(AlertCategory.GENERAL, "x".repeat(501)).isFailure)
        assertTrue(engine.messages.value.isEmpty())
        assertTrue(transport.messagesSentTo("a").isEmpty())
    }

    @Test
    fun receivedMessageIsForwardedWithDecrementedTtlAndExtendedPath() = runTest {
        val transport = FakeTransport()
        val engine = engineWithTwoPeers(transport)

        transport.receive("a", WireFrame.Messages(listOf(alert("m1", ttl = 5))))
        runCurrent()

        val forwarded = transport.messagesSentTo("b").single()
        assertEquals(4, forwarded.ttl)
        assertEquals(listOf("Ada", "Me"), forwarded.path)
        assertEquals(listOf("m1"), engine.messages.value.map { it.id })
    }

    @Test
    fun messageIsNotForwardedBackToTheSender() = runTest {
        val transport = FakeTransport()
        engineWithTwoPeers(transport)

        transport.receive("a", WireFrame.Messages(listOf(alert("m1"))))
        runCurrent()

        assertTrue(transport.messagesSentTo("a").isEmpty())
        assertEquals(1, transport.messagesSentTo("b").size)
    }

    @Test
    fun duplicateMessageIsIgnored() = runTest {
        val transport = FakeTransport()
        val engine = engineWithTwoPeers(transport)

        transport.receive("a", WireFrame.Messages(listOf(alert("m1"))))
        transport.receive("b", WireFrame.Messages(listOf(alert("m1"))))
        runCurrent()

        assertEquals(1, engine.messages.value.size)
        assertEquals(1, transport.messagesSentTo("b").size)
        assertTrue(transport.messagesSentTo("a").isEmpty())
    }

    @Test
    fun messageWithTtlOneIsStoredButNotForwarded() = runTest {
        val transport = FakeTransport()
        val engine = engineWithTwoPeers(transport)

        transport.receive("a", WireFrame.Messages(listOf(alert("m1", ttl = 1))))
        runCurrent()

        assertEquals(listOf("m1"), engine.messages.value.map { it.id })
        assertTrue(transport.messagesSentTo("b").isEmpty())
    }

    @Test
    fun expiredMessageIsDropped() = runTest {
        val transport = FakeTransport()
        val engine = engineWithTwoPeers(transport)
        val tooOld = now - EngineConfig().maxAgeMs - 1

        transport.receive("a", WireFrame.Messages(listOf(alert("m1", createdAt = tooOld))))
        runCurrent()

        assertTrue(engine.messages.value.isEmpty())
        assertTrue(transport.messagesSentTo("b").isEmpty())
    }

    @Test
    fun directMessageForMeIsShownButNotForwarded() = runTest {
        val transport = FakeTransport()
        val engine = engineWithTwoPeers(transport)

        transport.receive("a", WireFrame.Messages(listOf(direct("d1", recipientId = ME))))
        runCurrent()

        assertEquals(listOf("d1"), engine.messages.value.map { it.id })
        assertTrue(transport.messagesSentTo("b").isEmpty())
    }

    @Test
    fun directMessageForSomeoneElseIsRelayedButNotShown() = runTest {
        val transport = FakeTransport()
        val engine = engineWithTwoPeers(transport)

        transport.receive("a", WireFrame.Messages(listOf(direct("d1", recipientId = "tunde"))))
        runCurrent()

        assertTrue(engine.messages.value.isEmpty())
        assertEquals(listOf("d1"), transport.messagesSentTo("b").map { it.id })
    }

    @Test
    fun malformedFrameIsIgnored() = runTest {
        val transport = FakeTransport()
        val engine = engineWithTwoPeers(transport)

        transport.receiveRaw("a", "not json".encodeToByteArray())
        transport.receiveRaw("a", """{"t":"unknown"}""".encodeToByteArray())
        transport.receive("a", WireFrame.Messages(listOf(alert("m1"))))
        runCurrent()

        assertEquals(listOf("m1"), engine.messages.value.map { it.id })
    }

    @Test
    fun alertWithoutCategoryIsDropped() = runTest {
        val transport = FakeTransport()
        val engine = engineWithTwoPeers(transport)

        transport.receive("a", WireFrame.Messages(listOf(alert("m1").copy(category = null))))
        runCurrent()

        assertTrue(engine.messages.value.isEmpty())
    }

    @Test
    fun newPeerGetsHelloAndInventoryOfForwardableMessages() = runTest {
        val transport = FakeTransport()
        val engine = engine(backgroundScope, transport)
        val own = engine.sendAlert(AlertCategory.MARKET, "Tomatoes cheap today").getOrThrow()
        transport.connect("a")
        transport.receive("a", WireFrame.Messages(listOf(alert("relay", ttl = 3), alert("last", ttl = 1))))
        runCurrent()

        transport.connect("b")
        runCurrent()

        val frames = transport.framesSentTo("b")
        assertEquals(WireFrame.Hello(ME, "Me"), frames[0])
        // "last" has no hops left, so it is not offered.
        assertEquals(WireFrame.Inventory(listOf(own.id, "relay")), frames[1])
    }

    @Test
    fun inventoryOnlyRequestsUnknownIds() = runTest {
        val transport = FakeTransport()
        engineWithTwoPeers(transport)
        transport.receive("a", WireFrame.Messages(listOf(alert("known"))))
        runCurrent()
        transport.clearSent()

        transport.receive("b", WireFrame.Inventory(listOf("known", "new1", "new2")))
        runCurrent()

        assertEquals(listOf(WireFrame.Request(listOf("new1", "new2"))), transport.framesSentTo("b"))
    }

    @Test
    fun requestIsAnsweredWithOutboundCopies() = runTest {
        val transport = FakeTransport()
        engineWithTwoPeers(transport)
        transport.receive("a", WireFrame.Messages(listOf(alert("m1", ttl = 5))))
        runCurrent()
        transport.clearSent()

        transport.receive("b", WireFrame.Request(listOf("m1", "missing")))
        runCurrent()

        val sent = transport.messagesSentTo("b").single()
        assertEquals("m1", sent.id)
        assertEquals(4, sent.ttl)
        assertEquals(listOf("Ada", "Me"), sent.path)
    }

    @Test
    fun syncBetweenTwoEnginesExchangesExactlyTheMissingMessages() = runTest {
        val radio = SimRadio()
        val shared = alert("shared")
        val nodeA = MeshEngine(
            identity = Identity("a", "A"),
            transports = listOf(radio.createTransport("a", "A")),
            clock = clock,
            newId = newId,
            scope = backgroundScope,
        )
        val nodeB = MeshEngine(
            identity = Identity("b", "B"),
            transports = listOf(radio.createTransport("b", "B")),
            clock = clock,
            newId = newId,
            scope = backgroundScope,
        )
        nodeA.restore(listOf(shared))
        nodeB.restore(listOf(shared))
        nodeA.start()
        nodeB.start()
        val fromA = nodeA.sendAlert(AlertCategory.HEALTH, "From A").getOrThrow()
        val fromB = nodeB.sendAlert(AlertCategory.HEALTH, "From B").getOrThrow()
        runCurrent()

        radio.updateLinks(setOf(SimLink("a", "b")))
        runCurrent()

        val expected = setOf(shared.id, fromA.id, fromB.id)
        assertEquals(expected, nodeA.messages.value.map { it.id }.toSet())
        assertEquals(expected, nodeB.messages.value.map { it.id }.toSet())
        assertEquals(listOf("B"), nodeA.messages.value.first { it.id == fromB.id }.path)
    }

    @Test
    fun disconnectRemovesPeerButKeepsMessages() = runTest {
        val transport = FakeTransport()
        val engine = engineWithTwoPeers(transport)
        transport.receive("a", WireFrame.Messages(listOf(alert("m1"))))
        transport.receive("a", WireFrame.Hello("ada", "Ada"))
        runCurrent()

        transport.disconnect("a")
        runCurrent()

        assertEquals(listOf("b"), engine.peers.value.map { it.peerId })
        assertEquals(listOf("m1"), engine.messages.value.map { it.id })
        assertEquals(mapOf("ada" to "Ada"), engine.knownNodes.value)
    }

    @Test
    fun largeSyncIsBatchedBelowFrameLimit() = runTest {
        val transport = FakeTransport()
        val engine = engineWithTwoPeers(transport)
        val bigBody = "x".repeat(EngineConfig().maxBodyLength)
        val many = List(200) { alert("m$it").copy(body = bigBody) }
        transport.receive("a", WireFrame.Messages(many))
        runCurrent()
        transport.clearSent()

        transport.receive("b", WireFrame.Request(many.map { it.id }))
        runCurrent()

        assertEquals(many.map { it.id }, transport.messagesSentTo("b").map { it.id })
        assertTrue(transport.sentSizes().size > 1)
        assertTrue(transport.sentSizes().all { it < EngineConfig().maxFrameBytes })
        assertEquals(200, engine.messages.value.size)
    }

    @Test
    fun statsCountStoredAndRelayedMessages() = runTest {
        val transport = FakeTransport()
        val engine = engineWithTwoPeers(transport)

        engine.sendAlert(AlertCategory.GENERAL, "Mine")
        transport.receive("a", WireFrame.Messages(listOf(alert("m1"), alert("m2", ttl = 1))))
        runCurrent()

        // m1 was forwarded to b; m2 arrived with ttl 1 so it is stored but never passed on.
        assertEquals(EngineStats(stored = 3, relayed = 1), engine.stats.value)
    }

    @Test
    fun deliveriesCountPeersOwnMessageWasHandedTo() = runTest {
        val transport = FakeTransport()
        val engine = engine(backgroundScope, transport)
        val waiting = engine.sendAlert(AlertCategory.GENERAL, "Nobody around").getOrThrow()
        assertEquals(0, engine.deliveries.value[waiting.id])

        transport.connect("a")
        runCurrent()
        transport.receive("a", WireFrame.Request(listOf(waiting.id)))
        runCurrent()
        transport.connect("b")
        runCurrent()
        val sent = engine.sendAlert(AlertCategory.GENERAL, "Hello both").getOrThrow()

        assertEquals(1, engine.deliveries.value[waiting.id])
        assertEquals(2, engine.deliveries.value[sent.id])
    }

    @Test
    fun peerRecordsWhenItConnected() = runTest {
        val transport = FakeTransport()
        val engine = engine(backgroundScope, transport)

        transport.connect("a")
        runCurrent()

        assertEquals(START_TIME, engine.peers.value.single().connectedAt)
    }

    private companion object {
        const val ME = "me"
        const val START_TIME = 1_700_000_000_000L
    }
}
