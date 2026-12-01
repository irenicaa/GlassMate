package pro.irenica.glass.host.wifi

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import com.google.android.glass.widget.CardBuilder
import pro.irenica.glass.host.R
import pro.irenica.glass.shared.wifi.WiFiConfiguration

class WiFiActivity : Activity() {
    private var connection: GlassWifiProvisioner? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val ssid = intent.getStringExtra(EXTRA_SSID).orEmpty()
        val password = intent.getStringExtra(EXTRA_PASSWORD).orEmpty()
        setContentView(CardBuilder(this, CardBuilder.Layout.TEXT)
            .setText(getString(R.string.msg_connecting_to_s, ssid)).view)

        connection = GlassWifiProvisioner(
            context = this,
            onConnected = { complete(getString(R.string.msg_connected_to_s, ssid)) },
            onFailure = { complete(getString(R.string.msg_failed_to_connect)) },
        ).also { if (!it.connect(ssid, password)) complete(getString(R.string.msg_failed_to_connect)) }
    }

    override fun onStop() {
        connection?.close()
        connection = null
        super.onStop()
    }

    private fun complete(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        finish()
    }

    companion object {
        private const val EXTRA_SSID = "pro.irenica.glass.extra.SSID"
        private const val EXTRA_PASSWORD = "pro.irenica.glass.extra.WIFI_PASSWORD"

        @JvmStatic
        fun start(context: Context, configuration: WiFiConfiguration) {
            context.startActivity(Intent(context, WiFiActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(EXTRA_SSID, configuration.ssid)
                .putExtra(EXTRA_PASSWORD, configuration.password))
        }
    }
}
