package app.meshlink.engine

import app.meshlink.model.AlertCategory
import app.meshlink.model.Identity
import app.meshlink.model.MeshMessage
import app.meshlink.model.MessageType
import app.meshlink.model.Peer
import app.meshlink.protocol.FrameCodec
import app.meshlink.protocol.WireFrame
import app.meshlink.transport.Transport
import app.meshlink.transport.TransportEvent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** One line of the engine's activity log. */
data class LogEntry(val timeMs: Long, val text: String)

/**
 * The store-and-forward mesh engine. Platform-independent: it only sees [Transport]s.
 *
 * Rules:
 * - Messages are flooded to every connected peer except the one they came from.
 * - Duplicates (by ID) and messages older than [EngineConfig.maxAgeMs] are dropped.
 * - Every relay decrements `ttl` and appends its name to `path`; a message arriving with
 *   `ttl <= 1` is stored but not forwarded.
 * - A direct message addressed to this node is not forwarded.
 * - When a peer connects, both sides exchange inventories and request what they lack, so a
 *   message travels with whoever carries it (store-and-forward).
 *
 * All mutable state is guarded by a [Mutex]. Frames are sent outside the lock.
 *
 * @param identity this node's ID and display name.
 * @param transports the links this engine runs over; names must be unique.
 * @param clock wall clock in epoch milliseconds.
 * @param newId generator for message IDs.
 * @param scope scope that owns the engine's coroutines.
 */
class MeshEngine(
    private val identity: Identity,
    private val transports: List<Transport>,
    private val clock: () -> Long,
    private val newId: () -> String,
    private val scope: CoroutineScope,
    private val config: EngineConfig = EngineConfig(),
) {

    private class Connection(val transport: Transport, val peer: Peer)

    private class Outgoing(val transport: Transport, val peerId: String, val frame: WireFrame)

    private val mutex = Mutex()
    private val store = MessageStore(config.maxStoredMessages)
    private val seen = SeenIds(config.seenIdsCapacity)
    private val connections = LinkedHashMap<String, Connection>()
    private val nodeNames = LinkedHashMap<String, String>()
    private val relayedIds = SeenIds(config.seenIdsCapacity)
    private val deliveryCounts = LinkedHashMap<String, Int>()
    private var runningJob: Job? = null

    private val mutableMessages = MutableStateFlow<List<MeshMessage>>(emptyList())
    private val mutablePeers = MutableStateFlow<List<Peer>>(emptyList())
    private val mutableKnownNodes = MutableStateFlow<Map<String, String>>(emptyMap())
    private val mutableLog = MutableStateFlow<List<LogEntry>>(emptyList())
    private val mutableStoreRevision = MutableStateFlow(0L)
    private val mutableStats = MutableStateFlow(EngineStats())
    private val mutableDeliveries = MutableStateFlow<Map<String, Int>>(emptyMap())

    /** This node's ID. */
    val nodeId: String get() = identity.nodeId

    /** This node's display name. */
    val nodeName: String get() = identity.name

    /**
     * Messages this node's UI should show, newest first: broadcasts, direct messages to or from
     * this node. Direct messages between other nodes are stored and relayed but not listed.
     */
    val messages: StateFlow<List<MeshMessage>> = mutableMessages.asStateFlow()

    /** Peers with a live link right now. */
    val peers: StateFlow<List<Peer>> = mutablePeers.asStateFlow()

    /** Other nodes we have heard of, from Hello frames and message senders: node ID to name. */
    val knownNodes: StateFlow<Map<String, String>> = mutableKnownNodes.asStateFlow()

    /** Recent activity, oldest first, capped at [EngineConfig.logCapacity] lines. */
    val log: StateFlow<List<LogEntry>> = mutableLog.asStateFlow()

    /**
     * Increments whenever the message store changes, including relayed messages that are not in
     * [messages]. Used to decide when to persist.
     */
    val storeRevision: StateFlow<Long> = mutableStoreRevision.asStateFlow()

    /** How many messages this node carries and has passed on. */
    val stats: StateFlow<EngineStats> = mutableStats.asStateFlow()

    /**
     * For each message this node sent: how many peers it has been handed to so far, directly or
     * when a peer asked for it later. `0` means it is still waiting for someone to come in range.
     */
    val deliveries: StateFlow<Map<String, Int>> = mutableDeliveries.asStateFlow()

    /** Starts every transport and the periodic cleanup. Calling it again while running is a no-op. */
    fun start() {
        if (runningJob?.isActive == true) return
        runningJob = scope.launch {
            transports.forEach { transport -> launch { runTransport(transport) } }
            launch { runCleanupLoop() }
        }
        log("Node ${identity.name} started")
    }

    /** Stops the engine and every transport. Stored messages are kept. */
    suspend fun stop() {
        runningJob?.cancelAndJoin()
        runningJob = null
        transports.forEach { transport ->
            try {
                transport.stop()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("Failed to stop ${transport.name}: ${e.message}")
            }
        }
        mutex.withLock {
            connections.clear()
            publishPeers()
        }
    }

    /** Broadcasts an alert to the whole mesh. Fails if [body] is blank or too long. */
    suspend fun sendAlert(category: AlertCategory, body: String): Result<MeshMessage> =
        send(type = MessageType.ALERT, category = category, recipientId = null, body = body)

    /** Sends a direct message to [recipientId]. Fails if [body] is blank or too long. */
    suspend fun sendDirect(recipientId: String, body: String): Result<MeshMessage> =
        send(type = MessageType.DIRECT, category = null, recipientId = recipientId, body = body)

    /** Loads previously persisted messages. Call before [start]. Expired messages are skipped. */
    suspend fun restore(saved: List<MeshMessage>) {
        mutex.withLock {
            val now = clock()
            saved.filterNot { isExpired(it, now) }.forEach { message ->
                seen.add(message.id)
                store.add(message)
                rememberNode(message.senderId, message.senderName)
            }
            publishMessages()
        }
    }

    /** Returns every stored message, including relayed direct messages, for persistence. */
    suspend fun snapshot(): List<MeshMessage> = mutex.withLock { store.all() }

    private suspend fun send(
        type: MessageType,
        category: AlertCategory?,
        recipientId: String?,
        body: String,
    ): Result<MeshMessage> {
        val text = body.trim()
        if (text.isEmpty()) {
            return Result.failure(IllegalArgumentException("Message is empty"))
        }
        if (text.length > config.maxBodyLength) {
            return Result.failure(
                IllegalArgumentException("Message is longer than ${config.maxBodyLength} characters"),
            )
        }
        val (message, outgoing) = mutex.withLock {
            val message = MeshMessage(
                id = newId(),
                type = type,
                category = category,
                senderId = identity.nodeId,
                senderName = identity.name,
                recipientId = recipientId,
                body = text,
                createdAt = clock(),
                ttl = config.defaultTtl,
                path = listOf(identity.name),
            )
            seen.add(message.id)
            store.add(message)
            val frames = framesToAllPeers(WireFrame.Messages(listOf(message)), exceptKey = null)
            deliveryCounts[message.id] = frames.size
            publishMessages()
            message to frames
        }
        log("Sent ${describe(message)} to ${outgoing.size} peer(s)")
        deliver(outgoing)
        return Result.success(message)
    }

    private suspend fun runTransport(transport: Transport) = coroutineScope {
        // Subscribe before starting so no early event is missed.
        launch(start = CoroutineStart.UNDISPATCHED) {
            transport.events.collect { event -> handleEvent(transport, event) }
        }
        try {
            transport.start()
            log("Transport ${transport.name} started")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("Transport ${transport.name} failed to start: ${e.message}")
        }
    }

    private suspend fun runCleanupLoop() {
        while (currentCoroutineContext().isActive) {
            delay(config.cleanupIntervalMs)
            mutex.withLock {
                val removed = store.purgeExpired(clock(), config.maxAgeMs)
                if (removed > 0) {
                    publishMessages()
                    log("Purged $removed expired message(s)")
                }
            }
        }
    }

    private suspend fun handleEvent(transport: Transport, event: TransportEvent) {
        val outgoing = mutex.withLock {
            when (event) {
                is TransportEvent.PeerConnected -> onPeerConnected(transport, event)
                is TransportEvent.PeerDisconnected -> onPeerDisconnected(transport, event)
                is TransportEvent.Received -> onBytesReceived(transport, event)
            }
        }
        deliver(outgoing)
    }

    private fun onPeerConnected(
        transport: Transport,
        event: TransportEvent.PeerConnected,
    ): List<Outgoing> {
        val key = keyOf(transport, event.peerId)
        connections[key] = Connection(
            transport = transport,
            peer = Peer(
                peerId = event.peerId,
                nodeId = null,
                name = event.name,
                transport = transport.name,
                connectedAt = clock(),
            ),
        )
        publishPeers()
        log("Connected to ${event.name} via ${transport.name}")
        val inventory = WireFrame.Inventory(forwardableIds())
        return listOf(
            Outgoing(transport, event.peerId, WireFrame.Hello(identity.nodeId, identity.name)),
            Outgoing(transport, event.peerId, inventory),
        )
    }

    private fun onPeerDisconnected(
        transport: Transport,
        event: TransportEvent.PeerDisconnected,
    ): List<Outgoing> {
        val removed = connections.remove(keyOf(transport, event.peerId))
        if (removed != null) {
            publishPeers()
            log("Disconnected from ${removed.peer.name}")
        }
        return emptyList()
    }

    private fun onBytesReceived(
        transport: Transport,
        event: TransportEvent.Received,
    ): List<Outgoing> {
        val frame = FrameCodec.decode(event.bytes).getOrElse { error ->
            log("Ignored malformed frame from ${event.peerId}: ${error.message}")
            return emptyList()
        }
        return when (frame) {
            is WireFrame.Hello -> onHello(transport, event.peerId, frame)
            is WireFrame.Inventory -> onInventory(transport, event.peerId, frame)
            is WireFrame.Request -> onRequest(transport, event.peerId, frame)
            is WireFrame.Messages -> frame.messages.flatMap { message ->
                acceptMessage(message, fromKey = keyOf(transport, event.peerId))
            }
        }
    }

    private fun onHello(transport: Transport, peerId: String, hello: WireFrame.Hello): List<Outgoing> {
        val key = keyOf(transport, peerId)
        val connection = connections[key]
        if (connection != null) {
            connections[key] = Connection(
                transport = transport,
                peer = connection.peer.copy(nodeId = hello.nodeId, name = hello.name),
            )
            publishPeers()
        }
        rememberNode(hello.nodeId, hello.name)
        return emptyList()
    }

    private fun onInventory(
        transport: Transport,
        peerId: String,
        inventory: WireFrame.Inventory,
    ): List<Outgoing> {
        val missing = inventory.messageIds.distinct().filterNot { it in seen }
        if (missing.isEmpty()) return emptyList()
        return listOf(Outgoing(transport, peerId, WireFrame.Request(missing)))
    }

    private fun onRequest(
        transport: Transport,
        peerId: String,
        request: WireFrame.Request,
    ): List<Outgoing> {
        val messages = request.messageIds.mapNotNull { id -> store[id]?.let(::outboundCopy) }
        if (messages.isEmpty()) return emptyList()
        messages.forEach(::recordHandOff)
        publishStats()
        return listOf(Outgoing(transport, peerId, WireFrame.Messages(messages)))
    }

    /** Applies the receive rules to one incoming message; returns the frames to forward. */
    private fun acceptMessage(message: MeshMessage, fromKey: String): List<Outgoing> {
        if (message.id in seen) return emptyList()
        if (isExpired(message, clock())) {
            log("Dropped expired ${describe(message)}")
            return emptyList()
        }
        if (!isWellFormed(message)) {
            log("Dropped invalid message ${message.id}")
            return emptyList()
        }
        seen.add(message.id)
        store.add(message)
        rememberNode(message.senderId, message.senderName)
        publishMessages()
        log("Received ${describe(message)} via ${message.path.joinToString(" → ")}")

        val forward = outboundCopy(message) ?: return emptyList()
        val frames = framesToAllPeers(WireFrame.Messages(listOf(forward)), exceptKey = fromKey)
        if (frames.isNotEmpty() && relayedIds.add(message.id)) publishStats()
        return frames
    }

    /** Counts one hand-off of a stored message to a peer: a delivery if ours, a relay if not. */
    private fun recordHandOff(message: MeshMessage) {
        if (message.senderId == identity.nodeId) {
            deliveryCounts[message.id] = (deliveryCounts[message.id] ?: 0) + 1
            mutableDeliveries.value = deliveryCounts.toMap()
        } else {
            relayedIds.add(message.id)
        }
    }

    /**
     * The copy of a stored message this node would hand to a peer, or `null` if it must not
     * travel further. Own messages go out unchanged; relayed ones lose one hop and gain our name.
     */
    private fun outboundCopy(message: MeshMessage): MeshMessage? = when {
        message.senderId == identity.nodeId -> message
        message.recipientId == identity.nodeId -> null
        message.ttl <= 1 -> null
        else -> message.copy(ttl = message.ttl - 1, path = message.path + identity.name)
    }

    private fun forwardableIds(): List<String> {
        val now = clock()
        return store.all()
            .filter { !isExpired(it, now) && outboundCopy(it) != null }
            .map { it.id }
    }

    private fun framesToAllPeers(frame: WireFrame, exceptKey: String?): List<Outgoing> =
        connections
            .filterKeys { it != exceptKey }
            .values
            .map { Outgoing(it.transport, it.peer.peerId, frame) }

    private suspend fun deliver(outgoing: List<Outgoing>) {
        outgoing.forEach { item ->
            FrameCodec.split(item.frame, config.maxFrameBytes).forEach { frame ->
                sendFrame(item, frame)
            }
        }
    }

    private suspend fun sendFrame(item: Outgoing, frame: WireFrame) {
        try {
            item.transport.send(item.peerId, FrameCodec.encode(frame))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("Send to ${item.peerId} over ${item.transport.name} failed: ${e.message}")
        }
    }

    private fun isExpired(message: MeshMessage, now: Long): Boolean =
        now - message.createdAt > config.maxAgeMs

    private fun isWellFormed(message: MeshMessage): Boolean {
        val typeFieldsValid = when (message.type) {
            MessageType.ALERT -> message.category != null
            MessageType.DIRECT -> message.recipientId != null
        }
        return typeFieldsValid &&
            message.ttl > 0 &&
            message.body.isNotBlank() &&
            message.body.length <= config.maxBodyLength
    }

    private fun isVisibleHere(message: MeshMessage): Boolean =
        message.recipientId == null ||
            message.recipientId == identity.nodeId ||
            message.senderId == identity.nodeId

    private fun rememberNode(nodeId: String, name: String) {
        if (nodeId == identity.nodeId || nodeNames[nodeId] == name) return
        nodeNames[nodeId] = name
        mutableKnownNodes.value = nodeNames.toMap()
    }

    private fun publishMessages() {
        mutableStoreRevision.update { it + 1 }
        val all = store.all()
        mutableMessages.value = all
            .filter(::isVisibleHere)
            .sortedByDescending { it.createdAt }
        val storedIds = all.mapTo(HashSet()) { it.id }
        deliveryCounts.keys.retainAll(storedIds)
        mutableDeliveries.value = deliveryCounts.toMap()
        publishStats()
    }

    private fun publishStats() {
        mutableStats.value = EngineStats(stored = store.all().size, relayed = relayedIds.size)
    }

    private fun publishPeers() {
        mutablePeers.value = connections.values.map { it.peer }
    }

    /** Adds a line to [log]. Lets owners of the engine report related events in one place. */
    fun log(text: String) {
        val entry = LogEntry(clock(), text)
        mutableLog.update { (it + entry).takeLast(config.logCapacity) }
    }

    private fun keyOf(transport: Transport, peerId: String): String = "${transport.name}:$peerId"

    private fun describe(message: MeshMessage): String = when (message.type) {
        MessageType.ALERT -> "${message.category} alert from ${message.senderName}"
        MessageType.DIRECT -> "direct message from ${message.senderName}"
    }
}
