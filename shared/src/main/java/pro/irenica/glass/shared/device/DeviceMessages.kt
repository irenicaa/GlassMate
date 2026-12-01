package pro.irenica.glass.shared.device

import java.io.Serializable

class DeviceCommand @JvmOverloads constructor(
    @JvmField val action: Action,
    @JvmField val value: Long = 0
) : Serializable {
    enum class Action {
        OpenWifi, OpenBluetooth, OpenSound, OpenLanguage, OpenDeveloperSettings, FindSound,
        ProbeScreenCapture, RestartGlassMate, TakePhoto, StartVoiceNote, SetScreenTimeout
    }
}

class DeviceCommandResult(
    @JvmField val action: DeviceCommand.Action,
    @JvmField val success: Boolean,
    message: String?
) : Serializable {
    @JvmField val message: String = message.orEmpty()
}

class ConnectionConfiguration @JvmOverloads constructor(
    @JvmField val transport: String,
    @JvmField val authenticationKey: String,
    @JvmField val hostAddress: String? = null,
) : Serializable

class DeviceHello @JvmOverloads constructor(
    @JvmField val protocolVersion: Int,
    @JvmField val role: String,
    @JvmField val appVersion: String,
    @JvmField val appVersionCode: Long,
    @JvmField val manufacturer: String,
    @JvmField val model: String,
    @JvmField val androidRelease: String,
    @JvmField val androidApi: Int,
    capabilities: Array<String>?,
    @JvmField val wifiSsid: String? = null
) : Serializable {
    @JvmField val capabilities: Array<String> = capabilities?.clone() ?: emptyArray()
    fun supports(capability: String?): Boolean = capabilities.any { it == capability }
    override fun toString(): String =
        "DeviceHello{$role, protocol=$protocolVersion, app=$appVersion, device=$manufacturer $model, " +
            "Android=$androidRelease ($androidApi), capabilities=${capabilities.contentToString()}}"
}

object DeviceAPI { const val SERVICE_NAME = "device" }

object DeviceProtocol {
    const val CURRENT_VERSION = 2
    const val MIN_SUPPORTED_VERSION = 1
    const val ROLE_PHONE = "phone"
    const val ROLE_GLASS_XE = "glass-xe"
    const val CAPABILITY_DEVICE_STATUS = "device_status"
    const val CAPABILITY_GPS = "gps"
    const val CAPABILITY_NOTIFICATIONS = "notifications"
    const val CAPABILITY_WIFI_CONFIGURATION = "wifi_configuration"
    const val CAPABILITY_MEDIA_CONTROL = "media_control"
    const val CAPABILITY_AUDIO_UPLOAD = "audio_upload"
    const val CAPABILITY_MEDIA_SYNC = "media_sync"
    const val CAPABILITY_CONTACTS = "contacts"
    const val CAPABILITY_NAVIGATION_TARGET = "navigation_target"
    const val CAPABILITY_APP_CATALOG = "app_catalog"
    const val CAPABILITY_APK_INSTALL = "apk_install"
    const val CAPABILITY_NOTIFICATION_ACTIONS = "notification_actions"
    const val CAPABILITY_ROUTE_MANEUVERS = "route_maneuvers"
    const val CAPABILITY_DEVICE_CONTROLS = "device_controls"
    const val CAPABILITY_SCREEN_CAPTURE_PROBE = "screen_capture_probe"
    const val CAPABILITY_REMOTE_CAMERA = "remote_camera"
    const val CAPABILITY_CALENDAR = "calendar"
    const val CAPABILITY_VOICE_NOTES = "voice_notes"
    const val CAPABILITY_YANDEX_PLAYBACK = "yandex_playback"
    const val CAPABILITY_WIFI_AUTHENTICATION = "wifi_authentication"
    @JvmStatic fun isCompatible(remoteVersion: Int): Boolean = remoteVersion in MIN_SUPPORTED_VERSION..CURRENT_VERSION
}
