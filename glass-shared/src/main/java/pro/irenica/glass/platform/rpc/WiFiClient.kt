package pro.irenica.glass.platform.rpc

import android.content.Context
import android.util.Log
import pro.irenica.glass.shared.Constants
import pro.irenica.glass.shared.rpc.*
import pro.irenica.glass.shared.security.WiFiAuthentication
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.math.min

/** Persistent Glass-side Wi-Fi transport with automatic recovery after network changes. */
class WiFiClient(
    private val explicitHost: String? = null,
    private val authenticationKey: ByteArray,
) : IRPCClient {
    @Volatile private var session: Session? = null

    override fun start(context: Context, listener: RPCMessageListener) {
        if (session?.isAlive == true) return
        val host = explicitHost ?: ConnectionUtils.getHostIPAddress(context)
        if (host == null) {
            listener.onShutdown()
            return
        }
        session = Session(host, listener).also(Thread::start)
    }

    override fun send(message: RPCMessage) {
        session?.enqueue(message)
    }

    override fun stop() {
        val running = session ?: return
        running.close()
        if (Thread.currentThread() !== running) running.join(STOP_WAIT_MS)
        session = null
    }

    private inner class Session(
        private val host: String,
        listener: RPCMessageListener,
    ) : Thread("GlassMate-WiFi") {
        private val events = RPCHandler(listener)
        private val outgoing = LinkedBlockingQueue<RPCMessage>()
        @Volatile private var running = true
        @Volatile private var socket: Socket? = null

        override fun run() {
            var retryDelay = INITIAL_RETRY_MS
            while (running) {
                events.onWaiting()
                try {
                    openConnection().use { connected ->
                        socket = connected
                        retryDelay = INITIAL_RETRY_MS
                        events.onConnectionStarted(connected.inetAddress.hostAddress ?: host)
                        exchange(connected)
                    }
                } catch (error: Exception) {
                    if (running) {
                        Log.w(TAG, "Wi-Fi session with $host ended", error)
                        events.onConnectionLost(error.message)
                    }
                } finally {
                    socket = null
                }

                if (!running || !pauseBeforeRetry(retryDelay)) break
                retryDelay = min(retryDelay * 2, MAX_RETRY_MS)
            }
            events.onShutdown()
            if (session === this) session = null
        }

        private fun openConnection(): Socket = Socket().apply {
            tcpNoDelay = true
            keepAlive = true
            connect(InetSocketAddress(host, Constants.defaultPort), CONNECT_TIMEOUT_MS)
        }

        private fun exchange(connected: Socket) {
            val input = connected.getInputStream()
            WiFiAuthentication.authenticateClient(input, connected.getOutputStream(), authenticationKey)
            val codec = SerializerProvider.getSerializer(input, connected.getOutputStream())
            var lastWrite = System.currentTimeMillis()
            var lastRead = lastWrite

            while (running) {
                var next = outgoing.poll(LOOP_WAIT_MS, TimeUnit.MILLISECONDS)
                while (next != null) {
                    codec.writeMessage(next)
                    lastWrite = System.currentTimeMillis()
                    next = outgoing.poll()
                }

                val now = System.currentTimeMillis()
                if (now - lastWrite >= PING_INTERVAL_MS) {
                    codec.writeMessage(RPCMessage(PingAPI.ID, null))
                    lastWrite = now
                }

                while (codec.isReady() || input.available() > 0) {
                    val incoming = codec.readMessage() ?: return
                    lastRead = System.currentTimeMillis()
                    when (incoming.service) {
                        null -> return
                        PingAPI.ID -> {
                            codec.writeMessage(RPCMessage(PingAPI.PONG_ID, null))
                            lastWrite = System.currentTimeMillis()
                        }
                        PingAPI.PONG_ID -> Unit
                        else -> events.onDataReceived(incoming)
                    }
                }

                if (now - lastRead > PEER_TIMEOUT_MS) {
                    throw SocketTimeoutException("GlassMate phone did not answer for $PEER_TIMEOUT_MS ms")
                }
            }
        }

        fun enqueue(message: RPCMessage) {
            if (running) outgoing.offer(message)
        }

        fun close() {
            running = false
            interrupt()
            runCatching { socket?.close() }
        }

        private fun pauseBeforeRetry(delayMs: Long): Boolean = try {
            sleep(delayMs)
            running
        } catch (_: InterruptedException) {
            running
        }
    }

    private companion object {
        const val TAG = "GlassMateWiFi"
        const val CONNECT_TIMEOUT_MS = 5_000
        const val STOP_WAIT_MS = 2_000L
        const val LOOP_WAIT_MS = 80L
        const val INITIAL_RETRY_MS = 1_000L
        const val MAX_RETRY_MS = 15_000L
        const val PING_INTERVAL_MS = 4_000L
        const val PEER_TIMEOUT_MS = 14_000L
    }
}
