package pro.irenica.glass.extensions

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.location.*
import android.os.Build
import android.widget.Toast
import androidx.core.content.ContextCompat
import pro.irenica.glass.R
import pro.irenica.glass.core.GlassService
import pro.irenica.glass.logging.ALog
import pro.irenica.glass.shared.gps.GPSServiceAPI
import pro.irenica.glass.shared.rpc.RPCMessage

class PhoneLocationBridge(private val host: GlassService) {
    private val locations = host.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val logger = ALog()
    private var listening = false
    private val receiver = LocationListener(::publish)

    @SuppressLint("MissingPermission")
    fun begin() {
        if (listening) return
        if (!hasRequiredPermissions(host)) {
            host.settings.isGPSEnabled = false
            Toast.makeText(host, R.string.route_location_permission_needed, Toast.LENGTH_LONG).show()
            logger.w(LOG_TAG, "Location sharing requires permission")
            return
        }
        locations.requestLocationUpdates(LocationManager.GPS_PROVIDER, UPDATE_INTERVAL_MS, 0f, receiver)
        listening = true
        logger.i(LOG_TAG, "Phone location sharing started")
    }

    fun end() {
        if (!listening) return
        locations.removeUpdates(receiver)
        listening = false
        logger.i(LOG_TAG, "Phone location sharing stopped")
    }

    private fun publish(point: Location) {
        val wireLocation = pro.irenica.glass.shared.gps.Location().apply {
            latitude = point.latitude
            longitude = point.longitude
            altitude = point.altitude
            accuracy = point.accuracy
            bearing = point.bearing
            speed = point.speed
        }
        host.recordGlassLocation(point.latitude, point.longitude)
        host.send(RPCMessage(GPSServiceAPI.ID, wireLocation))
    }

    companion object {
        private const val LOG_TAG = "PhoneLocationBridge"
        private const val UPDATE_INTERVAL_MS = 30_000L

        private val foregroundPermissions = arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        )

        @JvmStatic
        fun hasRequiredPermissions(context: Context) = requiredPermissions.all { permission ->
            ContextCompat.checkSelfPermission(context, permission) == android.content.pm.PackageManager.PERMISSION_GRANTED
        }

        @JvmStatic
        val requiredPermissions: Array<String>
            get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                foregroundPermissions + Manifest.permission.ACCESS_BACKGROUND_LOCATION
            } else foregroundPermissions.copyOf()
    }
}
