package pro.irenica.glass.platform.gps

import android.annotation.SuppressLint
import android.content.Context
import android.location.Criteria
import android.location.Location
import android.location.LocationManager
import android.location.LocationProvider
import android.os.SystemClock
import pro.irenica.glass.shared.gps.Location as RemoteLocation

class MockGPS(context: Context) {
    private val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    var isInstalled: Boolean = false
        private set

    @SuppressLint("WrongConstant") // API 19 addTestProvider uses Criteria constants.
    fun start() {
        val service = manager ?: return
        remove()
        service.addTestProvider(
            LocationManager.GPS_PROVIDER,
            false, false, false, false,
            true, true, true,
            Criteria.POWER_LOW,
            Criteria.ACCURACY_FINE,
        )
        service.setTestProviderEnabled(LocationManager.GPS_PROVIDER, true)
        service.setTestProviderStatus(
            LocationManager.GPS_PROVIDER,
            LocationProvider.AVAILABLE,
            null,
            System.currentTimeMillis(),
        )
        isInstalled = true
    }

    fun remove() {
        val service = manager ?: return
        runCatching { service.removeTestProvider(LocationManager.GPS_PROVIDER) }
        isInstalled = false
    }

    fun publish(remote: RemoteLocation) {
        val service = manager?.takeIf { isInstalled } ?: return
        val fix = Location(LocationManager.GPS_PROVIDER).apply {
            latitude = remote.latitude
            longitude = remote.longitude
            accuracy = remote.accuracy
            altitude = remote.altitude
            speed = remote.speed
            bearing = remote.bearing
            time = System.currentTimeMillis()
            elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        }
        runCatching { service.setTestProviderLocation(LocationManager.GPS_PROVIDER, fix) }
    }
}
