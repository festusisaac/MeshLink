package app.meshlink.runtime

import app.meshlink.data.MessageArchive
import app.meshlink.engine.MeshEngine
import app.meshlink.model.Identity
import app.meshlink.transport.HubClient
import app.meshlink.transport.HubServer
import app.meshlink.transport.Transport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A running mesh member: the [engine] plus its transports and message persistence.
 *
 * Messages are loaded on [start], saved at most every autosave interval while something changed,
 * and saved once more on [stop].
 */
class MeshNode internal constructor(
    val identity: Identity,
    val engine: MeshEngine,
    transports: List<Transport>,
    private val archive: MessageArchive,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher,
    private val autosaveIntervalMs: Long,
) {

    /** The hub client transport, if this platform has one (Android). */
    val hubClient: HubClient? = transports.filterIsInstance<HubClient>().firstOrNull()

    /** The hub server transport, if this platform has one (desktop). */
    val hubServer: HubServer? = transports.filterIsInstance<HubServer>().firstOrNull()

    private var autosaveJob: Job? = null
    private var lastSavedRevision = -1L

    /** Restores saved messages, then starts the engine and autosave. */
    suspend fun start() {
        val saved = withContext(ioDispatcher) { archive.load() }
        engine.restore(saved)
        lastSavedRevision = engine.storeRevision.value
        engine.start()
        if (saved.isNotEmpty()) engine.log("Restored ${saved.size} saved message(s)")
        autosaveJob = scope.launch { runAutosave() }
    }

    /** Stops the engine and writes the final state to disk. */
    suspend fun stop() {
        autosaveJob?.cancelAndJoin()
        autosaveJob = null
        engine.stop()
        saveIfChanged()
    }

    private suspend fun runAutosave() {
        while (true) {
            delay(autosaveIntervalMs)
            saveIfChanged()
        }
    }

    private suspend fun saveIfChanged() {
        val revision = engine.storeRevision.value
        if (revision == lastSavedRevision) return
        try {
            val messages = engine.snapshot()
            withContext(ioDispatcher) { archive.save(messages) }
            lastSavedRevision = revision
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            engine.log("Could not save messages: ${e.message}")
        }
    }
}
