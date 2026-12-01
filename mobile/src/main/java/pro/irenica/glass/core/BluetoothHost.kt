package pro.irenica.glass.core

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat
import pro.irenica.glass.shared.Constants
import pro.irenica.glass.shared.rpc.IRPCHost
import pro.irenica.glass.shared.rpc.RPCHandler
import pro.irenica.glass.shared.rpc.RPCMessage
import pro.irenica.glass.shared.rpc.RPCMessageListener
import pro.irenica.glass.shared.rpc.SerializerProvider
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class BluetoothHost(listener: RPCMessageListener) : IRPCHost {
    private val events = RPCHandler(listener)
    @Volatile private var worker: ServerWorker? = null

    override fun start(context: Context) {
        if (worker != null) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            events.onConnectionLost("Bluetooth permission is missing")
            events.onShutdown()
            return
        }
        worker = ServerWorker().also(Thread::start)
    }

    override fun send(message: RPCMessage) {
        worker?.outgoing?.offer(message)
    }

    override fun stop() {
        val running = worker ?: return
        worker = null
        running.close()
        if (Thread.currentThread() !== running) running.join(STOP_TIMEOUT_MS)
    }

    private inner class ServerWorker : Thread("GlassMate-BluetoothHost") {
        val outgoing = LinkedBlockingQueue<RPCMessage>()
        @Volatile private var running = true
        @Volatile private var listenerSocket: BluetoothServerSocket? = null
        @Volatile private var peerSocket: BluetoothSocket? = null

        @SuppressLint("MissingPermission")
        override fun run() {
            try {
                val adapter = BluetoothAdapter.getDefaultAdapter()
                    ?: error("Bluetooth adapter is unavailable")
                while (running) {
                    events.onWaiting()
                    listenerSocket = adapter.listenUsingInsecureRfcommWithServiceRecord(SERVICE_LABEL, Constants.uuid)
                    val accepted = listenerSocket!!.accept()
                    listenerSocket?.close()
                    listenerSocket = null
                    if (!running) {
                        accepted.close()
                        break
                    }
                    peerSocket = accepted
                    events.onConnectionStarted(accepted.remoteDevice.name ?: accepted.remoteDevice.address)
                    exchange(accepted)
                    peerSocket = null
                    if (running) events.onConnectionLost(null)
                }
            } catch (failure: Exception) {
                if (running) {
                    Log.w(TAG, "Bluetooth host stopped", failure)
                    events.onConnectionLost(failure.message)
                }
            } finally {
                closeSockets()
                if (worker === this) worker = null
                events.onShutdown()
            }
        }

        private fun exchange(socket: BluetoothSocket) {
            val input = socket.inputStream
            val codec = SerializerProvider.getSerializer(input, socket.outputStream)
            while (running && socket.isConnected) {
                var pending = outgoing.poll(LOOP_WAIT_MS, TimeUnit.MILLISECONDS)
                while (pending != null) {
                    codec.writeMessage(pending)
                    if (pending.service == null) return
                    pending = outgoing.poll()
                }
                while (codec.isReady() || input.available() > 0) {
                    val received = codec.readMessage() ?: return
                    if (received.service == null) return
                    events.onDataReceived(received)
                }
            }
        }

        fun close() {
            running = false
            outgoing.offer(RPCMessage(null, null))
            closeSockets()
            interrupt()
        }

        private fun closeSockets() {
            runCatching { listenerSocket?.close() }
            runCatching { peerSocket?.close() }
            listenerSocket = null
            peerSocket = null
        }
    }

    private companion object {
        const val TAG = "GlassMateBtHost"
        const val SERVICE_LABEL = "GlassMate"
        const val LOOP_WAIT_MS = 75L
        const val STOP_TIMEOUT_MS = 2_000L
    }
}
