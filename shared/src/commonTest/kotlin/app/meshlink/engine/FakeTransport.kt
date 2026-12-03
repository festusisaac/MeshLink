package app.meshlink.engine

import app.meshlink.model.MeshMessage
import app.meshlink.protocol.FrameCodec
import app.meshlink.protocol.WireFrame
import app.meshlink.transport.Transport
import app.meshlink.transport.TransportEvent
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

/** Test transport: the test injects events and inspects every frame the engine sent. */
class FakeTransport(override val name: String = "fake") : Transport {

    private val channel = Channel<TransportEvent>(Channel.UNLIMITED)
    private val sentFrames = mutableListOf<Pair<String, ByteArray>>()

    override val events: Flow<TransportEvent> = channel.receiveAsFlow()

    override suspend fun start() = Unit

    override suspend fun send(peerId: String, bytes: ByteArray) {
        sentFrames += peerId to bytes
    }

    override suspend fun stop() = Unit

    fun connect(peerId: String, name: String = peerId) {
        channel.trySend(TransportEvent.PeerConnected(peerId, name))
    }

    fun disconnect(peerId: String) {
        channel.trySend(TransportEvent.PeerDisconnected(peerId))
    }

    fun receive(peerId: String, frame: WireFrame) {
        receiveRaw(peerId, FrameCodec.encode(frame))
    }

    fun receiveRaw(peerId: String, bytes: ByteArray) {
        channel.trySend(TransportEvent.Received(peerId, bytes))
    }

    /** Raw encoded sizes of every frame sent. */
    fun sentSizes(): List<Int> = sentFrames.map { it.second.size }

    fun framesSentTo(peerId: String): List<WireFrame> =
        sentFrames.filter { it.first == peerId }.map { FrameCodec.decode(it.second).getOrThrow() }

    fun messagesSentTo(peerId: String): List<MeshMessage> =
        framesSentTo(peerId).filterIsInstance<WireFrame.Messages>().flatMap { it.messages }

    fun clearSent() {
        sentFrames.clear()
    }
}
