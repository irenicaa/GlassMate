package pro.irenica.glass.core

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import pro.irenica.glass.R
import pro.irenica.glass.extensions.PhoneLocationBridge
import pro.irenica.glass.extensions.notifications.NotificationService
import pro.irenica.glass.ui.mainscreen.ServiceController
import pro.irenica.glass.ui.mainscreen.SettingsController
import pro.irenica.glass.utility.registerLocationPermissionRequest
import pro.irenica.glass.shared.security.ConnectionSecurity

class AppSettingsCoordinator(
    private val screen: ComponentActivity,
    private val services: ServiceController,
) : SettingsController {
    private val preferences = Settings(screen)

    private val serviceRunningState = MutableLiveData(GlassService.isRunning(screen))
    private val hostModeState = MutableLiveData(preferences.hostMode)
    private val notificationState = MutableLiveData(false)
    private val allowedPackagesState = MutableLiveData(preferences.notificationAllowedPackages)
    private val locationState = MutableLiveData(preferences.isGPSEnabled)
    private val timeoutState = MutableLiveData(preferences.glassScreenTimeoutSeconds)
    private val batteryState = MutableLiveData(preferences.lastGlassBatteryLevel)
    private val connectionPasswordState = MutableLiveData(preferences.connectionKeyHex != null)

    override val isServiceRunning: LiveData<Boolean> = serviceRunningState
    override val hostMode: LiveData<Settings.HostMode> = hostModeState
    override val notificationsEnabled: LiveData<Boolean> = notificationState
    override val notificationAllowedPackages: LiveData<Set<String>> = allowedPackagesState
    override val isGPSEnabled: LiveData<Boolean> = locationState
    override val glassScreenTimeoutSeconds: LiveData<Int> = timeoutState
    override val lastGlassBatteryLevel: LiveData<Int> = batteryState
    override val connectionPasswordConfigured: LiveData<Boolean> = connectionPasswordState

    private val requestLocation = screen.registerLocationPermissionRequest { granted ->
        preferences.isGPSEnabled = granted
    }

    private val requestServicePermissions = screen.registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { decisions ->
        if (decisions.values.all { it }) services.startService()
    }

    init {
        watchPreferenceChanges()
        screen.lifecycleScope.launch {
            screen.lifecycle.currentStateFlow.collect {
                if (screen.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
                    refreshRuntimeState()
                }
            }
        }
        refreshRuntimeState()
    }

    override fun setServiceRunning(checked: Boolean) {
        if (!checked) {
            services.stopService()
            return
        }
        val missing = requiredServicePermissions().filterNot { permission ->
            ContextCompat.checkSelfPermission(screen, permission) == android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) services.startService()
        else requestServicePermissions.launch(missing.toTypedArray())
    }

    override fun setHostMode(mode: Settings.HostMode) {
        preferences.hostMode = mode
        hostModeState.value = mode
    }

    override fun setGPSEnabled(enabled: Boolean) {
        if (enabled && !PhoneLocationBridge.hasRequiredPermissions(screen)) {
            requestLocation.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        } else {
            preferences.isGPSEnabled = enabled
        }
    }

    override fun setNotificationsEnabled(enabled: Boolean) {
        if (enabled && !NotificationService.isEnabled(screen)) {
            showNotificationAccessExplanation()
        } else {
            preferences.isNotificationsEnabled = enabled
        }
    }

    override fun setNotificationPackageAllowed(packageName: String, allowed: Boolean) {
        preferences.notificationAllowedPackages = preferences.notificationAllowedPackages
            .toMutableSet()
            .apply { if (allowed) add(packageName) else remove(packageName) }
    }

    override fun setGlassScreenTimeoutSeconds(seconds: Int) {
        preferences.glassScreenTimeoutSeconds = seconds
    }

    override fun setLastGlassBatteryLevel(level: Int) {
        preferences.lastGlassBatteryLevel = level
    }

    override fun configureConnection(mode: Settings.HostMode, password: String) {
        screen.lifecycleScope.launch {
            val encoded = if (password.isBlank()) preferences.connectionKeyHex else withContext(Dispatchers.Default) {
                ConnectionSecurity.encode(ConnectionSecurity.deriveKey(password.toCharArray()))
            }
            if (encoded == null) return@launch
            if (!preferences.persistConnectionConfiguration(mode, encoded)) return@launch
            connectionPasswordState.value = true
            hostModeState.value = mode
            services.configureConnection(mode, encoded)
        }
    }

    fun onServiceConnected() {
        serviceRunningState.value = true
    }

    fun onServiceDisconnected() {
        serviceRunningState.value = false
    }

    private fun watchPreferenceChanges() {
        preferences.registerListener({ _, key ->
            when (key) {
                Settings.GPS_ENABLED -> locationState.postValue(preferences.isGPSEnabled)
                Settings.NOTIFICATIONS_ENABLED -> updateNotificationState()
                Settings.NOTIFICATION_ALLOWED_PACKAGES ->
                    allowedPackagesState.postValue(preferences.notificationAllowedPackages)
                Settings.GLASS_SCREEN_TIMEOUT_SECONDS ->
                    timeoutState.postValue(preferences.glassScreenTimeoutSeconds)
                Settings.LAST_GLASS_BATTERY_LEVEL ->
                    batteryState.postValue(preferences.lastGlassBatteryLevel)
                Settings.CONNECTION_KEY ->
                    connectionPasswordState.postValue(preferences.connectionKeyHex != null)
            }
        }, screen.lifecycle)
    }

    private fun refreshRuntimeState() {
        serviceRunningState.value = GlassService.isRunning(screen)
        updateNotificationState()
    }

    private fun updateNotificationState() {
        notificationState.postValue(
            preferences.isNotificationsEnabled && NotificationService.isEnabled(screen),
        )
    }

    private fun showNotificationAccessExplanation() {
        AlertDialog.Builder(screen)
            .setTitle(R.string.notification_access_title)
            .setMessage(R.string.notification_access_explanation)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                screen.startActivity(
                    Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
                )
            }
            .show()
    }

    private fun requiredServicePermissions(): List<String> = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
