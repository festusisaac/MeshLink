package app.meshlink.runtime

import app.meshlink.data.FileArchive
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
 * Messages and complete attachments are loaded on [start], saved at most every autosave interval
 * while something changed, and saved once more on [stop]. Attachments of messages that left the
 * store are deleted from disk.
 */
class MeshNode internal constructor(
    val identity: Identity,
    val engine: MeshEngine,
    transports: List<Transport>,
    private val archive: MessageArchive,
    private val fileArchive: FileArchive,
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
    private val savedFileIds = HashSet<String>()

    /** Restores saved messages, then starts the engine and autosave. */
    suspend fun start() {
        val (saved, savedFiles) = withContext(ioDispatcher) {
            val messages = archive.load()
            val files = messages
                .mapNotNull { it.attachment?.fileId }
                .distinct()
                .mapNotNull { id -> fileArchive.load(id)?.let { id to it } }
                .toMap()
            messages to files
        }
        engine.restore(saved, savedFiles)
        savedFileIds += savedFiles.keys.filter { engine.files.value[it]?.complete == true }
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
        saveFiles()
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

    /** Writes newly completed attachments and deletes ones the engine no longer holds. */
    private suspend fun saveFiles() {
        val held = engine.files.value
        val toSave = held.filterValues { it.complete }.keys - savedFileIds
        val toDelete = savedFileIds - held.keys
        if (toSave.isEmpty() && toDelete.isEmpty()) return
        try {
            toSave.forEach { id ->
                val bytes = engine.fileBytes(id) ?: return@forEach
                withContext(ioDispatcher) { fileArchive.save(id, bytes) }
                savedFileIds += id
            }
            toDelete.forEach { id ->
                withContext(ioDispatcher) { fileArchive.delete(id) }
                savedFileIds -= id
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            engine.log("Could not save files: ${e.message}")
        }
    }
}
