package pro.irenica.glass.host.wifi

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.WifiConfiguration
import android.net.wifi.WifiManager
import android.util.Log

@Suppress("DEPRECATION")
internal class GlassWifiProvisioner(
    context: Context,
    private val onConnected: () -> Unit,
    private val onFailure: () -> Unit,
) {
    private val appContext = context.applicationContext
    private val wifi = appContext.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private var targetSsid = ""
    private var registered = false
    private var finished = false

    private val networkEvents = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (currentSsid() == targetSsid) succeed()
        }
    }

    fun connect(ssid: String, password: String): Boolean {
        if (ssid.isBlank() || wifi == null) return false
        targetSsid = ssid
        if (!registered) {
            appContext.registerReceiver(networkEvents, IntentFilter().apply {
                addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION)
                addAction(WifiManager.SUPPLICANT_CONNECTION_CHANGE_ACTION)
            })
            registered = true
        }
        if (!wifi.isWifiEnabled && !wifi.setWifiEnabled(true)) return false
        if (currentSsid() == targetSsid) { succeed(); return true }

        val configuration = WifiConfiguration().apply {
            SSID = quoted(ssid)
            if (password.isBlank()) {
                allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE)
            } else {
                preSharedKey = quoted(password)
                allowedKeyManagement.set(WifiConfiguration.KeyMgmt.WPA_PSK)
            }
        }
        val existing = wifi.configuredNetworks.orEmpty().firstOrNull { clean(it.SSID) == ssid }
        val networkId = existing?.networkId ?: wifi.addNetwork(configuration)
        if (networkId < 0 || !wifi.enableNetwork(networkId, true)) {
            fail(); return false
        }
        wifi.reconnect()
        return true
    }

    fun close() {
        if (registered) runCatching { appContext.unregisterReceiver(networkEvents) }
        registered = false
    }

    private fun currentSsid(): String? = wifi?.connectionInfo?.ssid?.let(::clean)
        ?.takeUnless { it.equals("<unknown ssid>", true) }
    private fun clean(value: String?): String? = value?.trim('"')
    private fun quoted(value: String): String = "\"$value\""
    private fun succeed() { if (!finished) { finished = true; onConnected() } }
    private fun fail() {
        if (!finished) { finished = true; Log.w(TAG, "Could not configure $targetSsid"); onFailure() }
    }

    private companion object { const val TAG = "GlassMateWifiSetup" }
}
