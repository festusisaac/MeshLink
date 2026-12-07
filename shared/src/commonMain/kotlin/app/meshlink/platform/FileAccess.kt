package app.meshlink.platform

import app.meshlink.engine.OutgoingFile

/** Why picking a file did not produce one to send. */
sealed interface PickResult {
    /** The user chose a file small enough to send. */
    data class Picked(val file: OutgoingFile) : PickResult

    /** The user closed the picker. */
    data object Cancelled : PickResult

    /** The file could not be used; [reason] is shown to the user. */
    data class Failed(val reason: String) : PickResult
}

/** Platform file dialogs: choose a file to attach, and save a received one. */
interface FileAccess {

    /** Lets the user choose a file of at most [maxBytes]. Large photos may be shrunk to fit. */
    suspend fun pick(maxBytes: Int): PickResult

    /** Lets the user choose where to save [bytes]; returns `true` once written. */
    suspend fun save(name: String, mimeType: String, bytes: ByteArray): Boolean
}
