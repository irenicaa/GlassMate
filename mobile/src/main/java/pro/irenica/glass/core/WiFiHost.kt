package pro.irenica.glass.core

import android.content.Context
import android.util.Log
import pro.irenica.glass.shared.Constants
import pro.irenica.glass.shared.rpc.IRPCHost
import pro.irenica.glass.shared.rpc.PingAPI
import pro.irenica.glass.shared.rpc.RPCHandler
import pro.irenica.glass.shared.rpc.RPCMessage
import pro.irenica.glass.shared.rpc.RPCMessageListener
import pro.irenica.glass.shared.rpc.SerializerProvider
import pro.irenica.glass.shared.security.WiFiAuthentication
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class WiFiHost(listener: RPCMessageListener, private val authenticationKey: ByteArray) : IRPCHost {
    private val events = RPCHandler(listener)
    @Volatile private var listenerThread: ListenerThread? = null
    @Volatile private var peer: PeerSession? = null

    override fun start(context: Context) {
        if (listenerThread != null) return
        listenerThread = ListenerThread().also(Thread::start)
    }

    override fun send(message: RPCMessage) { peer?.send(message) }

    override fun stop() {
        val listener = listenerThread
        listenerThread = null
        listener?.close()
        peer?.close()
        peer = null
        if (listener != null && Thread.currentThread() !== listener) listener.join(STOP_WAIT_MS)
    }

    private inner class ListenerThread : Thread("GlassMate-WiFiListener") {
        @Volatile private var running = true
        @Volatile private var server: ServerSocket? = null

        override fun run() {
            try {
                server = ServerSocket(Constants.defaultPort).apply { reuseAddress = true }
                events.onWaiting()
                while (running) {
                    val socket = server!!.accept()
                    if (!running) { socket.close(); break }
                    socket.tcpNoDelay = true
                    val replacement = PeerSession(socket)
                    val previous = peer
                    peer = replacement
                    previous?.close()
                    replacement.start()
                }
            } catch (failure: Exception) {
                if (running) {
                    Log.w(TAG, "Wi-Fi listener failed", failure)
                    events.onConnectionLost(failure.message)
                }
            } finally {
                runCatching { server?.close() }
                if (listenerThread === this) listenerThread = null
                events.onShutdown()
            }
        }

        fun close() {
            running = false
            runCatching { server?.close() }
            interrupt()
        }
    }

    private inner class PeerSession(private val socket: Socket) : Thread("GlassMate-WiFiPeer") {
        private val outgoing = LinkedBlockingQueue<RPCMessage>()
        @Volatile private var running = true

        override fun run() {
            var failure: String? = null
            events.onConnectionStarted(socket.inetAddress?.hostAddress ?: "Wi-Fi")
            try { exchange() } catch (error: Exception) {
                failure = error.message
                if (running) Log.w(TAG, "Wi-Fi peer disconnected", error)
            } finally {
                running = false
                runCatching { socket.close() }
                if (peer === this) {
                    peer = null
                    events.onConnectionLost(failure)
                    if (listenerThread != null) events.onWaiting()
                }
            }
        }

        private fun exchange() {
            val input = socket.getInputStream()
            WiFiAuthentication.authenticateServer(input, socket.getOutputStream(), authenticationKey)
            val codec = SerializerProvider.getSerializer(input, socket.getOutputStream())
            var lastRead = System.currentTimeMillis()
            var lastWrite = lastRead
            while (running) {
                var message = outgoing.poll(LOOP_WAIT_MS, TimeUnit.MILLISECONDS)
                while (message != null) {
                    codec.writeMessage(message)
                    lastWrite = System.currentTimeMillis()
                    if (message.service == null) return
                    message = outgoing.poll()
                }
                val now = System.currentTimeMillis()
                if (now - lastWrite >= HEARTBEAT_MS) {
                    codec.writeMessage(RPCMessage(PingAPI.ID, null)); lastWrite = now
                }
                while (codec.isReady() || input.available() > 0) {
                    val received = codec.readMessage() ?: return
                    lastRead = System.currentTimeMillis()
                    when (received.service) {
                        null -> return
                        PingAPI.ID -> { codec.writeMessage(RPCMessage(PingAPI.PONG_ID, null)); lastWrite = System.currentTimeMillis() }
                        PingAPI.PONG_ID -> Unit
                        else -> events.onDataReceived(received)
                    }
                }
                if (now - lastRead > PEER_TIMEOUT_MS) throw SocketTimeoutException("Glass Wi-Fi heartbeat expired")
            }
        }

        fun send(message: RPCMessage) { if (running) outgoing.offer(message) }
        fun close() {
            running = false
            outgoing.offer(RPCMessage(null, null))
            runCatching { socket.close() }
            interrupt()
        }
    }

    private companion object {
        const val TAG = "GlassMateWiFiHost"
        const val LOOP_WAIT_MS = 60L
        const val HEARTBEAT_MS = 4_000L
        const val PEER_TIMEOUT_MS = 15_000L
        const val STOP_WAIT_MS = 2_000L
    }
}
