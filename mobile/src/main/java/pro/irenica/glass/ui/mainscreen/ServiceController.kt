package pro.irenica.glass.ui.mainscreen

import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.net.Uri
import android.os.Handler
import android.os.IBinder
import androidx.activity.ComponentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pro.irenica.glass.R
import pro.irenica.glass.apps.AppsState
import pro.irenica.glass.core.AppSettingsCoordinator
import pro.irenica.glass.core.ConnectedDevice
import pro.irenica.glass.core.ConnectionDiagnostics
import pro.irenica.glass.core.GlassService
import pro.irenica.glass.core.Settings
import pro.irenica.glass.media.MediaSyncMode
import pro.irenica.glass.media.MediaDeleteTarget
import pro.irenica.glass.media.MediaSyncState
import pro.irenica.glass.navigation.NavigationRoutePlanner
import pro.irenica.glass.shared.apps.AppData
import pro.irenica.glass.shared.contacts.ContactData
import pro.irenica.glass.shared.device.DeviceCommand
import pro.irenica.glass.shared.device.DeviceCommandResult
import pro.irenica.glass.shared.device.ConnectionConfiguration
import pro.irenica.glass.shared.device.DeviceAPI
import pro.irenica.glass.shared.media.MediaCommandData
import pro.irenica.glass.shared.media.MediaStateData
import pro.irenica.glass.shared.media.sync.MediaItemData
import pro.irenica.glass.shared.navigation.NavigationAPI
import pro.irenica.glass.shared.navigation.NavigationTarget
import pro.irenica.glass.shared.rpc.RPCMessage
import pro.irenica.glass.yandex.YandexMusicState
import java.net.Inet4Address
import java.net.NetworkInterface

class ServiceController(private val activity: ComponentActivity) : DefaultLifecycleObserver, IServiceController {
    private val binding = ServiceBinding()
    private val queued = ArrayDeque<RPCMessage>()
    private val deferredActions = ArrayDeque<(GlassService) -> Unit>()

    private val device = MutableStateFlow<ConnectedDevice?>(null)
    private val media = MutableStateFlow<MediaStateData?>(null)
    private val yandex = MutableStateFlow(YandexMusicState())
    private val connectionInfo = MutableStateFlow<ConnectionDiagnostics?>(null)
    private val mediaSync = MutableStateFlow(MediaSyncState())
    private val contactList = MutableStateFlow<List<ContactData>>(emptyList())
    private val applications = MutableStateFlow(AppsState())
    private val commandResult = MutableStateFlow<DeviceCommandResult?>(null)
    private val calendar = MutableStateFlow(activity.getString(R.string.calendar_not_synced))

    override val connectedDevice: StateFlow<ConnectedDevice?> = device
    override val mediaState: StateFlow<MediaStateData?> = media
    override val yandexMusicState: StateFlow<YandexMusicState> = yandex
    override val diagnostics: StateFlow<ConnectionDiagnostics?> = connectionInfo
    override val mediaSyncState: StateFlow<MediaSyncState> = mediaSync
    override val contacts: StateFlow<List<ContactData>> = contactList
    override val appsState: StateFlow<AppsState> = applications
    override val deviceCommandResult: StateFlow<DeviceCommandResult?> = commandResult
    override val calendarStatus: StateFlow<String> = calendar

    val controller = AppSettingsCoordinator(activity, this)

    init { activity.lifecycle.addObserver(this) }

    override fun onStart(owner: LifecycleOwner) {
        if (GlassService.isRunning(activity)) binding.connect()
    }

    override fun onStop(owner: LifecycleOwner) = binding.disconnect()

    override fun startService() {
        activity.startService(serviceIntent())
        binding.connect()
    }

    override fun stopService() {
        binding.disconnect()
        activity.stopService(serviceIntent())
    }

    override fun reconnect() {
        stopService()
        Handler(activity.mainLooper).postDelayed(::startService, RESTART_DELAY_MS)
    }

    override fun sendMediaCommand(command: MediaCommandData) = withService { it.sendMediaCommand(command) }
    override fun send(message: RPCMessage) = withService { it.send(message) }

    fun sendWhenConnected(message: RPCMessage) {
        val current = binding.service
        if (current != null) current.sendWhenConnected(message) else synchronized(queued) { queued.addLast(message) }
    }

    fun navigate(target: NavigationTarget) {
        activity.lifecycleScope.launch {
            val planned = withContext(Dispatchers.IO) {
                runCatching { NavigationRoutePlanner.plan(activity, target) }.getOrNull()
            }
            sendWhenConnected(RPCMessage(NavigationAPI.ID, planned ?: target))
        }
    }

    override fun authorizeOrPlayYandexMusic() = withService(GlassService::authorizeOrPlayYandexMusic)
    override fun playLikedYandexMusic() = withService(GlassService::playLikedYandexMusic)
    override fun selectYandexMusicMode(mode: pro.irenica.glass.yandex.YandexMusicMode) = withService { it.selectYandexMusicMode(mode) }
    override fun toggleYandexMusicShuffle() = withService(GlassService::toggleYandexMusicShuffle)
    override fun toggleYandexMusicLike() = withService(GlassService::toggleYandexMusicLike)
    override fun pauseYandexMusic() = withService(GlassService::pauseYandexMusic)
    override fun resumeYandexMusic() = withService(GlassService::resumeYandexMusic)
    override fun nextYandexMusic() = withService(GlassService::nextYandexMusic)
    override fun previousYandexMusic() = withService(GlassService::previousYandexMusic)
    override fun refreshMedia() = withService(GlassService::refreshMedia)
    override fun importMedia(item: MediaItemData) = withService { it.importMedia(item) }
    override fun deleteMedia(items: List<MediaItemData>, target: MediaDeleteTarget) =
        withService { it.deleteMedia(items, target) }
    override fun setMediaSyncMode(mode: MediaSyncMode) = withService { it.setMediaSyncMode(mode) }
    override fun addContact(uri: Uri) = withService { it.addContact(uri) }
    override fun removeContact(id: String) = withService { it.removeContact(id) }
    override fun refreshApps() = withService(GlassService::refreshApps)
    override fun launchApp(app: AppData) = withService { it.launchApp(app) }
    override fun uninstallApp(app: AppData) = withService { it.uninstallApp(app) }
    override fun installApp(uri: Uri) = withService { it.installApp(uri) }
    override fun syncCalendar() = withService(GlassService::syncCalendar)
    override fun runDeviceCommand(action: DeviceCommand.Action) = withService { it.runDeviceCommand(action) }
    override fun setGlassScreenTimeout(seconds: Int) = withService { it.setGlassScreenTimeout(seconds) }
    override fun configureConnection(mode: Settings.HostMode, authenticationKey: String) {
        withService {
            it.sendWhenConnected(RPCMessage(
                DeviceAPI.SERVICE_NAME,
                ConnectionConfiguration(mode.wireValue, authenticationKey, hotspotAddress()),
            ))
        }
        Handler(activity.mainLooper).postDelayed(::reconnect, CONNECTION_RESTART_DELAY_MS)
    }

    private fun withService(action: (GlassService) -> Unit) {
        val current = binding.service
        if (current != null) {
            action(current)
            return
        }
        synchronized(deferredActions) { deferredActions.addLast(action) }
        binding.connect()
    }

    private fun hotspotAddress(): String? = NetworkInterface.getNetworkInterfaces()?.toList()
        ?.asSequence()
        ?.filter { it.isUp && !it.isLoopback }
        ?.sortedByDescending { network ->
            val name = network.name.lowercase()
            when {
                "swlan" in name || "softap" in name -> 3
                name.startsWith("ap") -> 2
                name.startsWith("wlan") -> 1
                else -> 0
            }
        }
        ?.flatMap { it.inetAddresses.toList().asSequence() }
        ?.filterIsInstance<Inet4Address>()
        ?.firstOrNull { it.isSiteLocalAddress }
        ?.hostAddress

    private fun serviceIntent() = Intent(activity, GlassService::class.java)

    private inner class ServiceBinding : ServiceConnection {
        var service: GlassService? = null
            private set
        private var connected = false
        private val collectors = mutableListOf<Job>()

        fun connect() {
            if (connected) return
            connected = activity.bindService(serviceIntent(), this, 0)
        }

        fun disconnect() {
            if (!connected) return
            connected = false
            clearSession()
            runCatching { activity.unbindService(this) }
        }

        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val host = (binder as? GlassService.LocalBinder)?.service ?: return
            service = host
            controller.onServiceConnected()
            synchronized(queued) {
                while (queued.isNotEmpty()) host.sendWhenConnected(queued.removeFirst())
            }
            synchronized(deferredActions) {
                while (deferredActions.isNotEmpty()) deferredActions.removeFirst()(host)
            }
            collectors += collect(host.connectedDevice) { device.value = it }
            collectors += collect(host.mediaState) { media.value = it }
            collectors += collect(host.yandexMusicState) { yandex.value = it }
            collectors += collect(host.diagnostics) { connectionInfo.value = it }
            collectors += collect(host.mediaSyncState) { mediaSync.value = it }
            collectors += collect(host.contacts) { contactList.value = it }
            collectors += collect(host.appsState) { applications.value = it }
            collectors += collect(host.deviceCommandResult) { commandResult.value = it }
            collectors += collect(host.calendarStatus) { calendar.value = it }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            connected = false
            clearSession()
        }

        private fun <T> collect(flow: StateFlow<T>, update: (T) -> Unit): Job =
            activity.lifecycleScope.launch { flow.collect(update) }

        private fun clearSession() {
            collectors.forEach(Job::cancel)
            collectors.clear()
            service = null
            device.value = null
            media.value = null
            connectionInfo.value = null
            controller.onServiceDisconnected()
        }
    }

    private companion object {
        const val RESTART_DELAY_MS = 600L
        const val CONNECTION_RESTART_DELAY_MS = 500L
    }
}
