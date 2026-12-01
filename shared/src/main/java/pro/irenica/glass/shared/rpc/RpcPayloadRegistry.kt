package pro.irenica.glass.shared.rpc

import pro.irenica.glass.shared.apps.*
import pro.irenica.glass.shared.audio.*
import pro.irenica.glass.shared.calendar.CalendarUpdate
import pro.irenica.glass.shared.contacts.ContactCommand
import pro.irenica.glass.shared.contacts.ContactsUpdate
import pro.irenica.glass.shared.device.*
import pro.irenica.glass.shared.gps.Location
import pro.irenica.glass.shared.media.MediaCommandData
import pro.irenica.glass.shared.media.MediaStateData
import pro.irenica.glass.shared.media.sync.*
import pro.irenica.glass.shared.navigation.NavigationRoute
import pro.irenica.glass.shared.navigation.NavigationTarget
import pro.irenica.glass.shared.notes.VoiceNoteData
import pro.irenica.glass.shared.notifications.NotificationCommand
import pro.irenica.glass.shared.notifications.NotificationData
import pro.irenica.glass.shared.wifi.WiFiConfiguration

/** Explicit wire allow-list; incoming JSON is never allowed to choose an arbitrary JVM class. */
internal object RpcPayloadRegistry {
    private val payloadTypes = listOf(
        AppInstallReady::class.java,
        AppInstallRequest::class.java,
        AppLaunchRequest::class.java,
        AppListRequest::class.java,
        AppListResponse::class.java,
        AppOperationResult::class.java,
        AppUninstallRequest::class.java,
        AudioPlaybackCommand::class.java,
        AudioStreamStart::class.java,
        AudioTransferChunk::class.java,
        AudioTransferEnd::class.java,
        AudioTransferResult::class.java,
        AudioTransferStart::class.java,
        BatteryStatusData::class.java,
        CalendarUpdate::class.java,
        ConnectionConfiguration::class.java,
        ContactCommand::class.java,
        ContactsUpdate::class.java,
        DeviceCommand::class.java,
        DeviceCommandResult::class.java,
        DeviceHello::class.java,
        Location::class.java,
        MediaCommandData::class.java,
        MediaStateData::class.java,
        MediaDeleteRequest::class.java,
        MediaDownloadReady::class.java,
        MediaDownloadRequest::class.java,
        MediaListRequest::class.java,
        MediaListResponse::class.java,
        MediaOperationResult::class.java,
        NavigationRoute::class.java,
        NavigationTarget::class.java,
        NotificationCommand::class.java,
        NotificationData::class.java,
        VoiceNoteData::class.java,
        WiFiConfiguration::class.java,
    ).associateBy(Class<*>::getName)

    fun resolve(typeName: String): Class<*>? = payloadTypes[typeName]
}
