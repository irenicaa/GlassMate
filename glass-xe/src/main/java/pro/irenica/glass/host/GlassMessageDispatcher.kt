package pro.irenica.glass.host

import android.content.Context
import android.content.Intent
import android.util.Log
import android.widget.Toast
import pro.irenica.glass.host.apps.AppsManager
import pro.irenica.glass.host.audio.AudioTransferPlayer
import pro.irenica.glass.host.calendar.CalendarActivity
import pro.irenica.glass.host.contacts.ContactsActivity
import pro.irenica.glass.host.media.MediaCardController
import pro.irenica.glass.host.media.MediaSyncManager
import pro.irenica.glass.host.navigation.NavigationActivity
import pro.irenica.glass.host.notifications.NotificationsCardController
import pro.irenica.glass.host.wifi.WiFiActivity
import pro.irenica.glass.platform.gps.MockGPS
import pro.irenica.glass.platform.media.MediaController
import pro.irenica.glass.shared.apps.*
import pro.irenica.glass.shared.audio.*
import pro.irenica.glass.shared.calendar.CalendarAPI
import pro.irenica.glass.shared.calendar.CalendarUpdate
import pro.irenica.glass.shared.contacts.ContactsAPI
import pro.irenica.glass.shared.contacts.ContactsUpdate
import pro.irenica.glass.shared.gps.GPSServiceAPI
import pro.irenica.glass.shared.gps.Location
import pro.irenica.glass.shared.media.MediaAPI
import pro.irenica.glass.shared.media.MediaStateData
import pro.irenica.glass.shared.media.sync.*
import pro.irenica.glass.shared.navigation.NavigationAPI
import pro.irenica.glass.shared.navigation.NavigationRoute
import pro.irenica.glass.shared.navigation.NavigationTarget
import pro.irenica.glass.shared.notifications.NotificationData
import pro.irenica.glass.shared.notifications.NotificationsAPI
import pro.irenica.glass.shared.rpc.RPCMessage
import pro.irenica.glass.shared.wifi.WiFiAPI
import pro.irenica.glass.shared.wifi.WiFiConfiguration

class GlassMessageDispatcher(
    private val context: Context,
    private val gps: MockGPS,
    private val notificationCards: NotificationsCardController,
    private val mediaCard: MediaCardController,
    private val audio: AudioTransferPlayer,
    private val mediaLibrary: MediaSyncManager,
    private val apps: AppsManager,
    private val send: (RPCMessage) -> Unit,
    private val handleDeviceMessage: (Any?) -> Unit
) {
    fun accept(message: RPCMessage) {
        when (message.service) {
            pro.irenica.glass.shared.device.DeviceAPI.SERVICE_NAME -> handleDeviceMessage(message.payload)
            AppsAPI.ID -> routeApps(message.payload)
            NavigationAPI.ID -> routeNavigation(message.payload)
            ContactsAPI.ID -> (message.payload as? ContactsUpdate)?.let { ContactsActivity.update(it.contacts) }
            GPSServiceAPI.ID -> (message.payload as? Location)?.let(gps::publish)
            CalendarAPI.ID -> (message.payload as? CalendarUpdate)?.let(::showCalendar)
            NotificationsAPI.ID -> (message.payload as? NotificationData)?.let(notificationCards::onNotificationUpdate)
            MediaAPI.ID -> (message.payload as? MediaStateData)?.let(::updateMedia)
            AudioTransferAPI.ID -> routeAudio(message.payload)
            MediaSyncAPI.ID -> routeMediaLibrary(message.payload)
            WiFiAPI.ID -> (message.payload as? WiFiConfiguration)?.let { WiFiActivity.start(context, it) }
        }
    }

    private fun routeApps(payload: Any?) {
        when (payload) {
            is AppListRequest -> send(RPCMessage(AppsAPI.ID, apps.list()))
            is AppLaunchRequest -> send(RPCMessage(AppsAPI.ID, apps.launch(payload.packageName)))
            is AppUninstallRequest -> send(RPCMessage(AppsAPI.ID, apps.uninstall(payload.packageName)))
            is AppInstallRequest -> apps.prepareInstall(payload, object : AppsManager.InstallListener {
                override fun onReady(requestId: String, success: Boolean, uploadUrl: String?, message: String?) {
                    send(RPCMessage(AppsAPI.ID, AppInstallReady(requestId, success, uploadUrl, message)))
                }
                override fun onResult(result: AppOperationResult) = send(RPCMessage(AppsAPI.ID, result))
            })
        }
    }

    private fun routeNavigation(payload: Any?) {
        val label = when (payload) {
            is NavigationRoute -> { NavigationActivity.updateRoute(payload); "Route received" }
            is NavigationTarget -> { NavigationActivity.update(payload); "Destination received" }
            else -> return
        }
        Toast.makeText(context, label, Toast.LENGTH_SHORT).show()
        context.startActivity(Intent(context, NavigationActivity::class.java).addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        ))
    }

    private fun showCalendar(update: CalendarUpdate) {
        CalendarActivity.update(update.events)
        context.startActivity(Intent(context, CalendarActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun updateMedia(state: MediaStateData) {
        MediaController.instance.onMediaStateUpdate(state)
        mediaCard.onMediaStateUpdate(state)
    }

    private fun routeAudio(payload: Any?) {
        try {
            when (payload) {
                is AudioStreamStart -> {
                    audio.stream(payload) { transferId, success, detail ->
                        send(RPCMessage(AudioTransferAPI.ID, AudioTransferResult(transferId, success, detail)))
                    }
                }
                is AudioPlaybackCommand -> send(RPCMessage(AudioTransferAPI.ID,
                    AudioTransferResult("control", true, audio.control(payload))))
                is AudioTransferStart -> audio.start(payload)
                is AudioTransferChunk -> audio.chunk(payload)
                is AudioTransferEnd -> send(RPCMessage(AudioTransferAPI.ID,
                    AudioTransferResult(audio.finish(payload), true, "Playback started")))
            }
        } catch (error: Exception) {
            Log.e(TAG, "Audio command failed", error)
            val transferId = when (payload) {
                is AudioTransferStart -> payload.transferId
                is AudioTransferChunk -> payload.transferId
                is AudioTransferEnd -> payload.transferId
                else -> null
            }
            if (transferId != null) send(RPCMessage(AudioTransferAPI.ID,
                AudioTransferResult(transferId, false, error.localizedMessage)))
            Toast.makeText(context, "Audio transfer failed: ${error.localizedMessage}", Toast.LENGTH_LONG).show()
        }
    }

    private fun routeMediaLibrary(payload: Any?) {
        when (payload) {
            is MediaListRequest -> send(RPCMessage(MediaSyncAPI.ID, mediaLibrary.list()))
            is MediaDownloadRequest -> mediaLibrary.prepareDownload(payload.id) {
                send(RPCMessage(MediaSyncAPI.ID, it))
            }
            is MediaDeleteRequest -> send(RPCMessage(MediaSyncAPI.ID, mediaLibrary.delete(payload.id)))
        }
    }

    companion object { private const val TAG = "GlassMessageDispatcher" }
}
