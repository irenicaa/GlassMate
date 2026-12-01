package pro.irenica.glass.core

import android.content.Context
import android.content.SharedPreferences
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

class Settings(context: Context) {
    private val store = context.applicationContext.getSharedPreferences(PREFERENCES_FILE, Context.MODE_PRIVATE)

    enum class HostMode(val wireValue: String) {
        Bluetooth("bluetooth"), WiFi("wifi");
        companion object {
            fun decode(value: String?): HostMode = entries.firstOrNull { it.wireValue == value } ?: Bluetooth
        }
    }

    fun registerListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        store.registerOnSharedPreferenceChangeListener(listener)
    fun unregisterListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        store.unregisterOnSharedPreferenceChangeListener(listener)
    fun registerListener(listener: SharedPreferences.OnSharedPreferenceChangeListener, lifecycle: Lifecycle) {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = registerListener(listener)
            override fun onStop(owner: LifecycleOwner) = unregisterListener(listener)
            override fun onDestroy(owner: LifecycleOwner) = unregisterListener(listener)
        })
    }

    var isGPSEnabled by booleanSetting(GPS_ENABLED, false)
    var isNotificationsEnabled by booleanSetting(NOTIFICATIONS_ENABLED, false)
    var isMediaNotificationsIgnored by booleanSetting(IGNORE_MEDIA_NOTIFICATIONS, true)
    var isSetupComplete by booleanSetting(SETUP_COMPLETE, false)
    var glassScreenTimeoutSeconds by intSetting(GLASS_SCREEN_TIMEOUT_SECONDS, 30)
    var lastGlassConnectedAt by longSetting(LAST_GLASS_CONNECTED_AT, 0L)
    var lastGlassRemote by nullableStringSetting(LAST_GLASS_REMOTE)
    var lastGlassLatitude by nullableStringSetting(LAST_GLASS_LATITUDE)
    var lastGlassLongitude by nullableStringSetting(LAST_GLASS_LONGITUDE)
    var connectionKeyHex by nullableStringSetting(CONNECTION_KEY)

    fun persistConnectionConfiguration(mode: HostMode, authenticationKey: String): Boolean =
        store.edit()
            .putString(HOST_MODE, mode.wireValue)
            .putString(CONNECTION_KEY, authenticationKey)
            .commit()

    var notificationAllowedPackages: Set<String>
        get() = store.getStringSet(NOTIFICATION_ALLOWED_PACKAGES, null)?.toSet().orEmpty()
        set(value) { store.edit().putStringSet(NOTIFICATION_ALLOWED_PACKAGES, value.toSet()).apply() }
    fun isNotificationPackageAllowed(packageName: String) = packageName in notificationAllowedPackages

    var hostMode: HostMode
        get() = HostMode.decode(store.getString(HOST_MODE, null))
        set(value) { store.edit().putString(HOST_MODE, value.wireValue).apply() }
    var lastGlassBatteryLevel: Int
        get() = store.getInt(LAST_GLASS_BATTERY_LEVEL, -1)
        set(value) { store.edit().putInt(LAST_GLASS_BATTERY_LEVEL, value.coerceIn(0, 100)).apply() }

    private fun booleanSetting(key: String, fallback: Boolean) = setting(
        read = { getBoolean(key, fallback) }, write = { putBoolean(key, it) }
    )
    private fun intSetting(key: String, fallback: Int) = setting(
        read = { getInt(key, fallback) }, write = { putInt(key, it) }
    )
    private fun longSetting(key: String, fallback: Long) = setting(
        read = { getLong(key, fallback) }, write = { putLong(key, it) }
    )
    private fun nullableStringSetting(key: String) = setting<String?>(
        read = { getString(key, null) }, write = { putString(key, it) }
    )
    private fun <T> setting(
        read: SharedPreferences.() -> T,
        write: SharedPreferences.Editor.(T) -> SharedPreferences.Editor,
    ): ReadWriteProperty<Any?, T> = object : ReadWriteProperty<Any?, T> {
        override fun getValue(thisRef: Any?, property: KProperty<*>): T = store.read()
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
            val editor = store.edit()
            editor.write(value)
            editor.apply()
        }
    }

    companion object {
        private const val PREFERENCES_FILE = "glassmate"
        const val GPS_ENABLED = "gps_enabled"
        const val NOTIFICATIONS_ENABLED = "notifications_enabled"
        const val NOTIFICATION_ALLOWED_PACKAGES = "notification_allowed_packages"
        const val IGNORE_MEDIA_NOTIFICATIONS = "ignore_media_notifications"
        const val HOST_MODE = "host_mode"
        const val SETUP_COMPLETE = "setup_complete"
        const val GLASS_SCREEN_TIMEOUT_SECONDS = "glass_screen_timeout_seconds"
        const val LAST_GLASS_BATTERY_LEVEL = "last_glass_battery_level"
        const val LAST_GLASS_CONNECTED_AT = "last_glass_connected_at"
        const val LAST_GLASS_REMOTE = "last_glass_remote"
        const val LAST_GLASS_LATITUDE = "last_glass_latitude"
        const val LAST_GLASS_LONGITUDE = "last_glass_longitude"
        const val CONNECTION_KEY = "connection_authentication_key"
    }
}
