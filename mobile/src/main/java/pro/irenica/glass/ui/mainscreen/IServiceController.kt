package pro.irenica.glass.ui.mainscreen

import pro.irenica.glass.core.ConnectedDevice
import pro.irenica.glass.core.ConnectionDiagnostics
import pro.irenica.glass.media.MediaSyncState
import pro.irenica.glass.media.MediaSyncMode
import pro.irenica.glass.media.MediaDeleteTarget
import pro.irenica.glass.shared.media.sync.MediaItemData
import android.net.Uri
import pro.irenica.glass.shared.contacts.ContactData
import pro.irenica.glass.apps.AppsState
import pro.irenica.glass.shared.apps.AppData
import pro.irenica.glass.shared.device.DeviceCommand
import pro.irenica.glass.shared.device.DeviceCommandResult
import pro.irenica.glass.shared.media.MediaCommandData
import pro.irenica.glass.shared.media.MediaStateData
import pro.irenica.glass.shared.rpc.RPCMessage
import kotlinx.coroutines.flow.StateFlow
import pro.irenica.glass.yandex.YandexMusicState
import pro.irenica.glass.yandex.YandexMusicMode
import pro.irenica.glass.core.Settings

interface IServiceController {
    val connectedDevice: StateFlow<ConnectedDevice?>
    val mediaState: StateFlow<MediaStateData?>
    val yandexMusicState: StateFlow<YandexMusicState>
    val diagnostics: StateFlow<ConnectionDiagnostics?>
    val mediaSyncState: StateFlow<MediaSyncState>
    val contacts: StateFlow<List<ContactData>>
    val appsState: StateFlow<AppsState>
    val deviceCommandResult: StateFlow<DeviceCommandResult?>
    val calendarStatus: StateFlow<String>
    fun startService()
    fun stopService()
    fun reconnect()
    fun sendMediaCommand(command: MediaCommandData)
    fun send(message: RPCMessage)
    fun authorizeOrPlayYandexMusic()
    fun playLikedYandexMusic()
    fun selectYandexMusicMode(mode: YandexMusicMode)
    fun toggleYandexMusicShuffle()
    fun toggleYandexMusicLike()
    fun pauseYandexMusic()
    fun resumeYandexMusic()
    fun nextYandexMusic()
    fun previousYandexMusic()
    fun refreshMedia()
    fun importMedia(item: MediaItemData)
    fun deleteMedia(items: List<MediaItemData>, target: MediaDeleteTarget)
    fun setMediaSyncMode(mode: MediaSyncMode)
    fun addContact(uri: Uri)
    fun removeContact(id: String)
    fun refreshApps()
    fun launchApp(app: AppData)
    fun uninstallApp(app: AppData)
    fun installApp(uri: Uri)
    fun runDeviceCommand(action: DeviceCommand.Action)
    fun setGlassScreenTimeout(seconds: Int)
    fun syncCalendar()
    fun configureConnection(mode: Settings.HostMode, authenticationKey: String)
}
