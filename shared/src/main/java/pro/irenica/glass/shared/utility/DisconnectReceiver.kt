package pro.irenica.glass.shared.utility

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import java.io.Closeable

class DisconnectReceiver(
    context: Context,
    private val expectedDevice: BluetoothDevice,
    private val callback: IListener,
) : BroadcastReceiver(), Closeable {
    private val appContext = context
    private var registered = true

    init {
        appContext.registerReceiver(this, IntentFilter(BluetoothDevice.ACTION_ACL_DISCONNECTED))
    }

    override fun onReceive(context: Context?, intent: Intent?) {
        if (intent?.action != BluetoothDevice.ACTION_ACL_DISCONNECTED) return
        @Suppress("DEPRECATION")
        val disconnected = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
        if (expectedDevice == disconnected) callback.onDeviceDisconnected()
    }

    override fun close() {
        if (!registered) return
        registered = false
        runCatching { appContext.unregisterReceiver(this) }
    }

    fun interface IListener {
        fun onDeviceDisconnected()
    }
}
