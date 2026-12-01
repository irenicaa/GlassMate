package pro.irenica.glass.platform.rpc

import android.content.Context
import android.net.wifi.WifiManager
import android.text.format.Formatter

object ConnectionUtils {
    fun isPossiblyTethering(address: String): Boolean {
        val octets = address.split('.').mapNotNull(String::toIntOrNull)
        if (octets.size != 4 || octets.any { it !in 0..255 }) return false
        return octets[0] == 10 ||
            (octets[0] == 172 && octets[1] in 16..31) ||
            (octets[0] == 192 && octets[1] == 168)
    }

    @JvmStatic
    @Suppress("DEPRECATION")
    fun getHostIPAddress(context: Context): String? {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            ?: return null
        val gateway = Formatter.formatIpAddress(wifi.dhcpInfo?.gateway ?: return null)
        return gateway.takeIf(::isPossiblyTethering)
    }
}
