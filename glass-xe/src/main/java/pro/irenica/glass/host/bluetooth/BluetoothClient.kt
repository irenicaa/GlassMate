package pro.irenica.glass.host.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.util.Log
import pro.irenica.glass.shared.Constants
import pro.irenica.glass.shared.rpc.IRPCClient
import pro.irenica.glass.shared.rpc.RPCHandler
import pro.irenica.glass.shared.rpc.RPCMessage
import pro.irenica.glass.shared.rpc.RPCMessageListener
import pro.irenica.glass.shared.rpc.SerializerProvider
import java.io.IOException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.math.min

class BluetoothClient : IRPCClient {
    @Volatile private var worker: ConnectionWorker? = null

    override fun start(context: Context, listener: RPCMessageListener) {
        if (worker?.isAlive == true) return
        worker = ConnectionWorker(listener).also(Thread::start)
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

    private inner class ConnectionWorker(listener: RPCMessageListener) : Thread("GlassMate-BluetoothClient") {
        val outgoing = LinkedBlockingQueue<RPCMessage>()
        private val events = RPCHandler(listener)
        @Volatile private var running = true
        @Volatile private var socket: BluetoothSocket? = null

        @SuppressLint("MissingPermission")
        override fun run() {
            var retryMs = INITIAL_RETRY_MS
            while (running) {
                events.onWaiting()
                try {
                    val phone = findPairedPhone()
                    connect(phone).also { connected ->
                        socket = connected
                        retryMs = INITIAL_RETRY_MS
                        events.onConnectionStarted(phone.name ?: phone.address)
                        exchange(connected)
                    }
                } catch (failure: Exception) {
                    if (running) {
                        Log.w(TAG, "Bluetooth connection ended", failure)
                        events.onConnectionLost(failure.message)
                    }
                } finally {
                    runCatching { socket?.close() }
                    socket = null
                }
                if (!running) break
                try { sleep(retryMs) } catch (_: InterruptedException) { }
                retryMs = min(retryMs * 2, MAX_RETRY_MS)
            }
            events.onShutdown()
            if (worker === this) worker = null
        }

        @SuppressLint("MissingPermission")
        private fun findPairedPhone(): BluetoothDevice {
            val adapter = BluetoothAdapter.getDefaultAdapter()
                ?: throw IOException("Bluetooth adapter is unavailable")
            if (!adapter.isEnabled) throw IOException("Bluetooth is disabled")
            adapter.cancelDiscovery()
            return adapter.bondedDevices.firstOrNull {
                it.bluetoothClass?.deviceClass == BluetoothClass.Device.PHONE_SMART
            } ?: throw IOException("No paired phone found")
        }

        @SuppressLint("MissingPermission")
        private fun connect(phone: BluetoothDevice): BluetoothSocket {
            val primary = phone.createInsecureRfcommSocketToServiceRecord(Constants.uuid)
            try {
                primary.connect()
                return primary
            } catch (failure: Exception) {
                runCatching { primary.close() }
                val fallback = phone.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
                    .invoke(phone, RFCOMM_CHANNEL) as BluetoothSocket
                fallback.connect()
                return fallback
            }
        }

        private fun exchange(connected: BluetoothSocket) {
            val input = connected.inputStream
            val codec = SerializerProvider.getSerializer(input, connected.outputStream)
            while (running && connected.isConnected) {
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
            runCatching { socket?.close() }
            interrupt()
        }
    }

    private companion object {
        const val TAG = "GlassMateBtClient"
        const val RFCOMM_CHANNEL = 1
        const val LOOP_WAIT_MS = 75L
        const val INITIAL_RETRY_MS = 1_000L
        const val MAX_RETRY_MS = 10_000L
        const val STOP_TIMEOUT_MS = 2_000L
    }
}
