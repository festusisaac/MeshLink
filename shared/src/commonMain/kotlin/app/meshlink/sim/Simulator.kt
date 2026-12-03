package app.meshlink.sim

import app.meshlink.engine.EngineConfig
import app.meshlink.engine.MeshEngine
import app.meshlink.model.AlertCategory
import app.meshlink.model.Identity
import app.meshlink.util.randomId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.concurrent.Volatile
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/**
 * Settings for [Simulator].
 *
 * @property stepPerTick distance a node moves per tick at speed 1.
 * @property turnPerTick largest random heading change per tick, in radians.
 */
data class SimulatorConfig(
    val nodeCount: Int = 50,
    val width: Float = 1000f,
    val height: Float = 700f,
    val initialRange: Float = 120f,
    val initialSpeed: Float = 1f,
    val tickMs: Long = 100,
    val stepPerTick: Float = 6f,
    val turnPerTick: Float = 0.6f,
    val engineConfig: EngineConfig = EngineConfig(),
)

/** Rendering snapshot of one node. */
data class SimNodeState(
    val id: String,
    val name: String,
    val x: Float,
    val y: Float,
    val hasAlert: Boolean,
    val isOrigin: Boolean,
)

/**
 * Spread statistics for the current alert.
 *
 * @property averageHops mean number of radio hops the alert took to reach each node other than
 *   the origin, or `null` if no other node has it yet.
 * @property maxHops the most hops any node's copy took, i.e. how far the wave has spread; `0`
 *   while only the origin has it.
 */
data class SimStats(
    val reached: Int,
    val total: Int,
    val elapsedMs: Long,
    val averageHops: Double?,
    val maxHops: Int = 0,
) {
    val reachedFraction: Float get() = if (total == 0) 0f else reached.toFloat() / total
}

/** Everything the simulator screen needs to draw one frame. */
data class SimState(
    val nodes: List<SimNodeState>,
    val links: List<Pair<Int, Int>>,
    val width: Float,
    val height: Float,
    val range: Float,
    val speed: Float,
    val isPaused: Boolean,
    val stats: SimStats?,
)

/**
 * A mesh of [SimulatorConfig.nodeCount] virtual nodes, each running its own real [MeshEngine]
 * over a [SimTransport]. Nodes random-walk around a 2D area; nodes within range are linked.
 *
 * Drive it with [start] for real time, or call [tick] directly (as the tests do).
 *
 * @param parentScope scope the simulation's coroutines run in; [reset] cancels only its own.
 * @param random source of randomness for positions, movement and alert origin.
 * @param clock wall clock in epoch milliseconds, passed to every engine.
 */
class Simulator(
    private val parentScope: CoroutineScope,
    private val config: SimulatorConfig = SimulatorConfig(),
    private val random: Random = Random.Default,
    private val clock: () -> Long,
) {

    private class SimNode(
        val index: Int,
        val engine: MeshEngine,
        var x: Float,
        var y: Float,
        var heading: Float,
    )

    private class CurrentAlert(val messageId: String, val originIndex: Int, val sentAt: Long)

    @Volatile
    private var range: Float = config.initialRange

    @Volatile
    private var speed: Float = config.initialSpeed

    @Volatile
    private var paused: Boolean = false

    @Volatile
    private var simScope: CoroutineScope = newSimScope()

    @Volatile
    private var radio = SimRadio()

    @Volatile
    private var nodes: List<SimNode> = emptyList()

    @Volatile
    private var alert: CurrentAlert? = null

    @Volatile
    private var completedAt: Long? = null

    private var loopJob: Job? = null

    private val mutableState = MutableStateFlow(buildState())

    /** Latest snapshot for rendering. */
    val state: StateFlow<SimState> = mutableState.asStateFlow()

    init {
        populate()
    }

    /** Starts ticking every [SimulatorConfig.tickMs]. */
    fun start() {
        if (loopJob?.isActive == true) return
        loopJob = simScope.launch {
            while (isActive) {
                if (!paused) tick()
                delay(config.tickMs)
            }
        }
    }

    /** Advances the simulation by one step: move nodes, update links, publish state. */
    fun tick() {
        val currentNodes = nodes
        currentNodes.forEach(::moveNode)
        radio.updateLinks(linksBetween(currentNodes))
        publish()
    }

    /** Sends an emergency alert from a randomly chosen node and starts tracking its spread. */
    fun sendAlertFromRandomNode() {
        val currentNodes = nodes
        if (currentNodes.isEmpty()) return
        val origin = currentNodes[random.nextInt(currentNodes.size)]
        val body = SAMPLE_ALERTS[random.nextInt(SAMPLE_ALERTS.size)]
        simScope.launch {
            origin.engine.sendAlert(AlertCategory.EMERGENCY, body).onSuccess { message ->
                alert = CurrentAlert(message.id, origin.index, clock())
                completedAt = null
                publish()
            }
        }
    }

    /** Sets the radio range in area units. */
    fun setRange(value: Float) {
        range = value.coerceAtLeast(0f)
        publish()
    }

    /** Sets the movement speed multiplier; 0 freezes the nodes. */
    fun setSpeed(value: Float) {
        speed = value.coerceAtLeast(0f)
        publish()
    }

    /** Pauses or resumes ticking. */
    fun setPaused(value: Boolean) {
        paused = value
        publish()
    }

    /** Discards every node and message and starts over with fresh positions. */
    fun reset() {
        val wasRunning = loopJob?.isActive == true
        simScope.cancel()
        loopJob = null
        simScope = newSimScope()
        alert = null
        completedAt = null
        populate()
        if (wasRunning) start()
    }

    /** Stops the simulation for good. */
    fun close() {
        simScope.cancel()
        loopJob = null
    }

    private fun newSimScope(): CoroutineScope =
        CoroutineScope(parentScope.coroutineContext + SupervisorJob(parentScope.coroutineContext[Job]))

    private fun populate() {
        val newRadio = SimRadio()
        nodes = List(config.nodeCount) { index ->
            val name = "Node ${index + 1}"
            val nodeId = "sim-${index + 1}"
            val engine = MeshEngine(
                identity = Identity(nodeId, name),
                transports = listOf(newRadio.createTransport(nodeId, name)),
                clock = clock,
                newId = { randomId(random) },
                scope = simScope,
                config = config.engineConfig,
            )
            SimNode(
                index = index,
                engine = engine,
                x = random.nextFloat() * config.width,
                y = random.nextFloat() * config.height,
                heading = random.nextFloat() * FULL_TURN,
            )
        }
        radio = newRadio
        nodes.forEach { it.engine.start() }
        publish()
    }

    private fun moveNode(node: SimNode) {
        val step = config.stepPerTick * speed
        if (step == 0f) return
        node.heading += (random.nextFloat() * 2f - 1f) * config.turnPerTick
        var x = node.x + cos(node.heading) * step
        var y = node.y + sin(node.heading) * step
        if (x !in 0f..config.width) {
            node.heading = PI.toFloat() - node.heading
            x = x.coerceIn(0f, config.width)
        }
        if (y !in 0f..config.height) {
            node.heading = -node.heading
            y = y.coerceIn(0f, config.height)
        }
        node.x = x
        node.y = y
    }

    private fun linksBetween(currentNodes: List<SimNode>): Set<SimLink> {
        val links = HashSet<SimLink>()
        for (i in currentNodes.indices) {
            for (j in i + 1 until currentNodes.size) {
                val a = currentNodes[i]
                val b = currentNodes[j]
                if (inRange(a, b)) links += SimLink(a.engine.nodeId, b.engine.nodeId)
            }
        }
        return links
    }

    private fun inRange(a: SimNode, b: SimNode): Boolean = hypot(a.x - b.x, a.y - b.y) <= range

    private fun publish() {
        mutableState.value = buildState()
    }

    private fun buildState(): SimState {
        val currentNodes = nodes
        val currentAlert = alert
        val nodeStates = currentNodes.map { node ->
            SimNodeState(
                id = node.engine.nodeId,
                name = node.engine.nodeName,
                x = node.x,
                y = node.y,
                hasAlert = currentAlert != null && hasMessage(node, currentAlert.messageId),
                isOrigin = currentAlert?.originIndex == node.index,
            )
        }
        val indexById = currentNodes.associate { it.engine.nodeId to it.index }
        val links = radio.currentLinks.mapNotNull { link ->
            val first = indexById[link.first] ?: return@mapNotNull null
            val second = indexById[link.second] ?: return@mapNotNull null
            first to second
        }
        return SimState(
            nodes = nodeStates,
            links = links,
            width = config.width,
            height = config.height,
            range = range,
            speed = speed,
            isPaused = paused,
            stats = currentAlert?.let { statsFor(it, currentNodes, nodeStates) },
        )
    }

    private fun statsFor(
        currentAlert: CurrentAlert,
        currentNodes: List<SimNode>,
        nodeStates: List<SimNodeState>,
    ): SimStats {
        val reached = nodeStates.count { it.hasAlert }
        val now = clock()
        if (reached == currentNodes.size && completedAt == null) completedAt = now
        val hops = currentNodes
            .filter { it.index != currentAlert.originIndex }
            .mapNotNull { node ->
                node.engine.messages.value.firstOrNull { it.id == currentAlert.messageId }?.path?.size
            }
        return SimStats(
            reached = reached,
            total = currentNodes.size,
            elapsedMs = (completedAt ?: now) - currentAlert.sentAt,
            averageHops = if (hops.isEmpty()) null else hops.average(),
            maxHops = hops.maxOrNull() ?: 0,
        )
    }

    private fun hasMessage(node: SimNode, messageId: String): Boolean =
        node.engine.messages.value.any { it.id == messageId }

    private companion object {
        const val FULL_TURN: Float = (2 * PI).toFloat()

        val SAMPLE_ALERTS = listOf(
            "Flood warning: move to higher ground now.",
            "Cholera case reported. Boil drinking water.",
            "Road to the market is blocked by a fallen tree.",
            "Free vaccination at the health centre tomorrow, 9am.",
        )
    }
}
