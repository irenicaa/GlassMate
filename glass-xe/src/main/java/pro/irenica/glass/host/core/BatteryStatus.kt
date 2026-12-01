package pro.irenica.glass.host.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import pro.irenica.glass.shared.device.BatteryStatusData

class BatteryStatus(
    context: Context,
    private val listener: Listener,
) {
    fun interface Listener {
        fun onBatteryStatusChanged(data: BatteryStatusData)
    }

    private val appContext = context.applicationContext
    private var batteryEvents: BroadcastReceiver? = null

    fun start() {
        if (batteryEvents != null) return

        batteryEvents = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                intent ?: return
                listener.onBatteryStatusChanged(intent.toBatterySnapshot())
            }
        }.also { receiver ->
            appContext.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }
    }

    fun stop() {
        val receiver = batteryEvents ?: return
        batteryEvents = null
        runCatching { appContext.unregisterReceiver(receiver) }
    }

    private fun Intent.toBatterySnapshot(): BatteryStatusData {
        val rawLevel = getIntExtra(BatteryManager.EXTRA_LEVEL, 0)
        val rawScale = getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val percent = (rawLevel * 100 / rawScale).coerceIn(0, 100)
        val powerState = getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
        val pluggedIn = powerState == BatteryManager.BATTERY_STATUS_CHARGING ||
            powerState == BatteryManager.BATTERY_STATUS_FULL
        return BatteryStatusData(percent, pluggedIn)
    }
}
