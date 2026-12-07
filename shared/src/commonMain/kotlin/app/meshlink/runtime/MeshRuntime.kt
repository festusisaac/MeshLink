package app.meshlink.runtime

import app.meshlink.data.FileArchive
import app.meshlink.data.IdentityRepository
import app.meshlink.data.KeyValueStorage
import app.meshlink.data.MessageArchive
import app.meshlink.engine.EngineConfig
import app.meshlink.engine.MeshEngine
import app.meshlink.model.Identity
import app.meshlink.transport.Transport
import app.meshlink.util.epochMillis
import app.meshlink.util.randomId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val DEFAULT_AUTOSAVE_MS: Long = 5_000

/**
 * The backend entry point both apps use: owns the identity and the running [MeshNode].
 *
 * Typical flow: call [start] on launch. If [identity] stays `null`, show onboarding and call
 * [onboard]. Once a node runs, the UI reads [node] for messages, peers and hub controls.
 *
 * @param storage where identity and messages are persisted.
 * @param createTransports builds this platform's transports for an identity.
 * @param scope long-lived scope for the node's coroutines.
 * @param ioDispatcher dispatcher for file access.
 */
class MeshRuntime(
    storage: KeyValueStorage,
    private val createTransports: (Identity) -> List<Transport>,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher,
    private val clock: () -> Long = ::epochMillis,
    private val newId: () -> String = { randomId() },
    private val engineConfig: EngineConfig = EngineConfig(),
    private val autosaveIntervalMs: Long = DEFAULT_AUTOSAVE_MS,
) {

    private val identityRepository = IdentityRepository(storage, newId)
    private val archive = MessageArchive(storage)
    private val fileArchive = FileArchive(storage)
    private val mutex = Mutex()

    private val mutableIdentity = MutableStateFlow<Identity?>(null)
    private val mutableNode = MutableStateFlow<MeshNode?>(null)

    /** This device's identity, or `null` until onboarding is done. */
    val identity: StateFlow<Identity?> = mutableIdentity.asStateFlow()

    /** The running node, or `null` before [start]/[onboard] and after [stop]. */
    val node: StateFlow<MeshNode?> = mutableNode.asStateFlow()

    /**
     * Loads the saved identity into [identity] without starting anything, so the UI can decide
     * whether to show onboarding. Returns it, or `null` if onboarding is needed.
     */
    suspend fun loadIdentity(): Identity? = mutex.withLock { loadIdentityLocked() }

    /** Loads the saved identity and starts the node if there is one. Returns `true` if it runs. */
    suspend fun start(): Boolean = mutex.withLock {
        loadIdentityLocked()?.let { startNodeLocked(it) }
        mutableNode.value != null
    }

    /**
     * Saves [displayName] as this device's identity and starts the node. Renaming keeps the node
     * ID; the running node is restarted so peers learn the new name.
     */
    suspend fun onboard(displayName: String): Result<Identity> = mutex.withLock {
        val result = withContext(ioDispatcher) { identityRepository.create(displayName) }
        result.onSuccess { identity ->
            mutableIdentity.value = identity
            stopNodeLocked()
            startNodeLocked(identity)
        }
    }

    /**
     * Restarts a running node with fresh transports, e.g. after Android permissions were granted
     * so Nearby can start. Does nothing if no node runs.
     */
    suspend fun restart() = mutex.withLock {
        val identity = mutableNode.value?.identity ?: return@withLock
        stopNodeLocked()
        startNodeLocked(identity)
    }

    /** Stops the node and saves its messages. */
    suspend fun stop() = mutex.withLock { stopNodeLocked() }

    private suspend fun loadIdentityLocked(): Identity? {
        val loaded = mutableIdentity.value ?: withContext(ioDispatcher) { identityRepository.load() }
        mutableIdentity.value = loaded
        return loaded
    }

    private suspend fun startNodeLocked(identity: Identity) {
        if (mutableNode.value != null) return
        val transports = createTransports(identity)
        val engine = MeshEngine(
            identity = identity,
            transports = transports,
            clock = clock,
            newId = newId,
            scope = scope,
            config = engineConfig,
        )
        val node = MeshNode(
            identity = identity,
            engine = engine,
            transports = transports,
            archive = archive,
            fileArchive = fileArchive,
            scope = scope,
            ioDispatcher = ioDispatcher,
            autosaveIntervalMs = autosaveIntervalMs,
        )
        node.start()
        mutableNode.value = node
    }

    private suspend fun stopNodeLocked() {
        val node = mutableNode.value ?: return
        mutableNode.value = null
        node.stop()
    }
}
