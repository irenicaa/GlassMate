package pro.irenica.glass.ui.mainscreen

import androidx.lifecycle.LiveData
import pro.irenica.glass.core.Settings

interface SettingsController {
    val isServiceRunning: LiveData<Boolean>
    val hostMode: LiveData<Settings.HostMode>
    val notificationsEnabled: LiveData<Boolean>
    val notificationAllowedPackages: LiveData<Set<String>>
    val isGPSEnabled: LiveData<Boolean>
    val glassScreenTimeoutSeconds: LiveData<Int>
    val lastGlassBatteryLevel: LiveData<Int>
    val connectionPasswordConfigured: LiveData<Boolean>

    fun setServiceRunning(checked: Boolean)
    fun setHostMode(mode: Settings.HostMode)
    fun setGPSEnabled(enabled: Boolean)
    fun setNotificationsEnabled(enabled: Boolean)
    fun setNotificationPackageAllowed(packageName: String, allowed: Boolean)
    fun setGlassScreenTimeoutSeconds(seconds: Int)
    fun setLastGlassBatteryLevel(level: Int)
    fun configureConnection(mode: Settings.HostMode, password: String)
}
