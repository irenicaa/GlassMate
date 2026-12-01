package pro.irenica.glass.core

import android.content.Context
import android.app.ActivityManager
import android.content.Intent
import android.content.SharedPreferences
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.widget.Toast
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import pro.irenica.glass.R
import pro.irenica.glass.extensions.PhoneLocationBridge
import pro.irenica.glass.extensions.media.PhoneMediaBridge
import pro.irenica.glass.extensions.notifications.NotificationExtension
import pro.irenica.glass.logging.ALog
import pro.irenica.glass.shared.device.BatteryStatusData
import pro.irenica.glass.shared.device.DeviceAPI
import pro.irenica.glass.shared.device.DeviceHello
import pro.irenica.glass.shared.device.DeviceProtocol
import pro.irenica.glass.shared.device.DeviceCommand
import pro.irenica.glass.shared.device.DeviceCommandResult
import pro.irenica.glass.shared.media.MediaAPI
import pro.irenica.glass.shared.media.MediaCommandData
import pro.irenica.glass.shared.media.MediaStateData
import pro.irenica.glass.shared.rpc.IRPCHost
import pro.irenica.glass.shared.rpc.RPCMessage
import pro.irenica.glass.shared.rpc.RPCMessageListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import pro.irenica.glass.yandex.YandexMusicManager
import pro.irenica.glass.media.MediaSyncManager
import pro.irenica.glass.media.MediaSyncState
import pro.irenica.glass.shared.media.sync.MediaSyncAPI
import pro.irenica.glass.contacts.ContactsManager
import pro.irenica.glass.shared.contacts.ContactCommand
import pro.irenica.glass.shared.contacts.ContactData
import pro.irenica.glass.shared.contacts.ContactsAPI
import pro.irenica.glass.apps.AppsManager
import pro.irenica.glass.apps.AppsState
import pro.irenica.glass.shared.apps.AppData
import pro.irenica.glass.shared.apps.AppsAPI
import pro.irenica.glass.yandex.YandexMusicState
import pro.irenica.glass.shared.audio.AudioTransferAPI
import pro.irenica.glass.shared.audio.AudioTransferResult
import pro.irenica.glass.shared.notifications.NotificationCommand
import pro.irenica.glass.shared.notifications.NotificationsAPI
import pro.irenica.glass.calendar.CalendarManager
import pro.irenica.glass.shared.notes.VoiceNoteData
import pro.irenica.glass.shared.notes.VoiceNotesAPI
import pro.irenica.glass.shared.rpc.RPCServiceRouter
import pro.irenica.glass.shared.security.ConnectionSecurity
import java.io.File

class GlassService : LifecycleService(), SharedPreferences.OnSharedPreferenceChangeListener {

    inner class LocalBinder : Binder() {
        val service = this@GlassService
    }

    private val mBinder = LocalBinder()

    private lateinit var mHost: IRPCHost
    private lateinit var foreground: ServiceForegroundNotification
    private lateinit var mSettings: Settings

    private val log = ALog()

    // Feature bridges owned by the phone service.
    private lateinit var phoneLocation: PhoneLocationBridge
    private lateinit var mNotifications: NotificationExtension
    private lateinit var mMedia: PhoneMediaBridge
    private lateinit var mYandexMusic: YandexMusicManager
    private lateinit var mMediaSync: MediaSyncManager
    private lateinit var mContacts: ContactsManager
    private lateinit var mApps: AppsManager
    private lateinit var mCalendar: CalendarManager
    private val extensionRouter = RPCServiceRouter()

    // connected device info
    private val mDeviceName = MutableStateFlow("")
    private val mBatteryStatus = MutableStateFlow<BatteryStatusData?>(null)
    private val mDeviceHello = MutableStateFlow<DeviceHello?>(null)
    private val mHandshakeState = MutableStateFlow(HandshakeState.Waiting)
    private val mConnectedDeviceData = ConnectedDevice(
        mDeviceName,
        mBatteryStatus,
        mDeviceHello,
        mHandshakeState,
    )
    private val mConnectedDevice = MutableStateFlow<ConnectedDevice?>(null)
    private val mMediaState = MutableStateFlow<MediaStateData?>(null)
    private var mHandshakeTimeoutJob: Job? = null
    private val mPendingMessages = mutableListOf<RPCMessage>()
    private val mDeviceCommandResult = MutableStateFlow<DeviceCommandResult?>(null)
    private val mDiagnostics by lazy {
        MutableStateFlow(ConnectionDiagnostics(
            transport = mSettings.hostMode,
            lastConnectedAt = mSettings.lastGlassConnectedAt.takeIf { it > 0 },
            lastLatitude = mSettings.lastGlassLatitude?.toDoubleOrNull(),
            lastLongitude = mSettings.lastGlassLongitude?.toDoubleOrNull(),
            savedRemote = mSettings.lastGlassRemote,
        ))
    }

    override fun onCreate() {
        super.onCreate()
        foreground = ServiceForegroundNotification(this).also { it.installChannel() }
        startForeground(ServiceForegroundNotification.NOTIFICATION_ID, foreground.build(null, null))

        lifecycleScope.launch {
            combine(mConnectedDevice, mBatteryStatus) { _, _ ->
                foreground.show(mConnectedDevice.value?.let { mDeviceName.value }, mBatteryStatus.value)
            }.collect()
        }

        val rpcMessageListener: RPCMessageListener = object : RPCMessageListener {
            override fun onWaiting() {
                log.i(TAG, "Waiting for connection")
                mDiagnostics.value = mDiagnostics.value.copy(
                    state = ConnectionState.Waiting,
                    remote = null,
                )
                Toast.makeText(this@GlassService, R.string.connection_waiting, Toast.LENGTH_SHORT)
                    .show()
                mMedia.stop()
                mMediaState.value = null
                resetHandshake()
                mConnectedDevice.value = null
            }

            override fun onConnectionStarted(device: String) {
                log.i(TAG, "Connected to $device")
                mSettings.lastGlassConnectedAt = System.currentTimeMillis()
                mSettings.lastGlassRemote = device
                mDiagnostics.value = mDiagnostics.value.copy(
                    state = ConnectionState.TransportConnected,
                    remote = device,
                    lastError = null,
                    lastConnectedAt = mSettings.lastGlassConnectedAt,
                    savedRemote = device,
                )
                Toast.makeText(
                    this@GlassService,
                    getString(R.string.connection_linked_device, device),
                    Toast.LENGTH_SHORT
                )
                    .show()
                mDeviceName.value = device
                mBatteryStatus.value = null
                resetHandshake()
                mConnectedDevice.value = mConnectedDeviceData
                send(RPCMessage(DeviceAPI.SERVICE_NAME, createHello()))
                synchronized(mPendingMessages) {
                    mPendingMessages.forEach(::send)
                    mPendingMessages.clear()
                }
                mHandshakeTimeoutJob = lifecycleScope.launch {
                    delay(HANDSHAKE_TIMEOUT_MS)
                    if (mHandshakeState.value == HandshakeState.Waiting) {
                        mHandshakeState.value = HandshakeState.TimedOut
                        log.e(TAG, "Glass did not send a protocol handshake")
                    }
                }
                if (mSettings.isGPSEnabled) phoneLocation.begin()
                if (mSettings.isNotificationsEnabled) mNotifications.start()
                mMediaState.value = null
                mMedia.start()
                mContacts.publish()
            }

            override fun onDataReceived(data: RPCMessage) {
                log.d(TAG, "Received $data")
                mDiagnostics.value = mDiagnostics.value.copy(lastMessageAt = System.currentTimeMillis())
                if (extensionRouter.dispatch(data)) return
                when (data.service) {
                    DeviceAPI.SERVICE_NAME -> {
                        val payload = data.payload
                        if (payload is BatteryStatusData) {
                            mBatteryStatus.value = payload
                        } else if (payload is DeviceHello) {
                            mHandshakeTimeoutJob?.cancel()
                            mHandshakeTimeoutJob = null
                            mDeviceHello.value = payload
                            mHandshakeState.value = if (DeviceProtocol.isCompatible(payload.protocolVersion)) {
                                mDiagnostics.value = mDiagnostics.value.copy(state = ConnectionState.GlassReady)
                                mMediaSync.refreshIfAutomatic()
                                HandshakeState.Ready
                            } else {
                                HandshakeState.Incompatible
                            }
                            log.i(TAG, "Glass handshake: protocol=${payload.protocolVersion}, app=${payload.appVersion}")
                        } else if (payload is DeviceCommandResult) {
                            mDeviceCommandResult.value = payload
                            if (payload.action == DeviceCommand.Action.TakePhoto && payload.success) {
                                mMediaSync.refresh()
                            }
                        }
                    }

                    MediaAPI.ID -> {
                        val payload = data.payload
                        if (payload is MediaCommandData) {
                            mMedia.execute(payload)
                        }
                    }

                    AudioTransferAPI.ID -> {
                        val payload = data.payload
                        if (payload is AudioTransferResult) mYandexMusic.onTransferResult(payload)
                    }

                    MediaSyncAPI.ID -> mMediaSync.onMessage(data.payload)
                    ContactsAPI.ID -> if (data.payload is ContactCommand) mContacts.onCommand(data.payload as ContactCommand)
                    AppsAPI.ID -> mApps.onMessage(data.payload)
                    NotificationsAPI.ID -> if (data.payload is NotificationCommand) {
                        mNotifications.onCommand(data.payload as NotificationCommand)
                    }
                    VoiceNotesAPI.ID -> if(data.payload is VoiceNoteData) saveVoiceNote(data.payload as VoiceNoteData)
                }
            }

            override fun onConnectionLost(error: String?) {
                if (null != error) log.e(TAG, "Disconnected with error: $error")
                else log.i(TAG, "Disconnected")
                mDiagnostics.value = mDiagnostics.value.copy(
                    state = ConnectionState.Disconnected,
                    lastError = error,
                )
                Toast.makeText(this@GlassService, R.string.connection_closed, Toast.LENGTH_SHORT).show()
                phoneLocation.end()
                mNotifications.stop()
                mMedia.stop()
                mMediaState.value = null
                resetHandshake()
                mConnectedDevice.value = null
            }

            override fun onShutdown() {
                log.i(TAG, "RPC host has stopped, terminating GlassService")
                Toast.makeText(
                    this@GlassService,
                    R.string.connection_host_stopped,
                    Toast.LENGTH_SHORT
                ).show()
                mMedia.stop()
                mDiagnostics.value = mDiagnostics.value.copy(state = ConnectionState.Stopped)
                mMediaState.value = null
                resetHandshake()
                mConnectedDevice.value = null
                stopSelf()
            }
        }

        mSettings = Settings(this)
        if (mSettings.hostMode == Settings.HostMode.WiFi && mSettings.connectionKeyHex == null) {
            mSettings.hostMode = Settings.HostMode.Bluetooth
        }
        mNotifications = NotificationExtension(this)
        phoneLocation = PhoneLocationBridge(this)
        mMedia = PhoneMediaBridge(this) { mediaState ->
            mMediaState.value = mediaState
        }
        mYandexMusic = YandexMusicManager(this, lifecycleScope, ::send)
        mMediaSync = MediaSyncManager(this, lifecycleScope, ::send)
        mContacts = ContactsManager(this, ::send)
        mApps = AppsManager(this, lifecycleScope, ::send)
        mCalendar = CalendarManager(this, ::send)
        extensionRouter.register(AppsAPI.ID) { message -> mApps.onMessage(message.payload) }
        extensionRouter.register(MediaSyncAPI.ID) { message -> mMediaSync.onMessage(message.payload) }
        extensionRouter.register(ContactsAPI.ID) { message ->
            if (message.payload is ContactCommand) mContacts.onCommand(message.payload as ContactCommand)
        }
        extensionRouter.register(VoiceNotesAPI.ID) { message ->
            if (message.payload is VoiceNoteData) saveVoiceNote(message.payload as VoiceNoteData)
        }

        mHost = createTransport(rpcMessageListener)
        mHost.start(this)
        mSettings.registerListener(this, lifecycle)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        // from docs: if there are not any pending start commands to be delivered to the service,
        // it will be called with a null intent object, so you must take care to check for this.
        return if (intent?.action == ServiceForegroundNotification.ACTION_STOP) {
            stopSelf()
            START_NOT_STICKY
        } else START_STICKY
    }

    private fun createTransport(listener: RPCMessageListener): IRPCHost = when (mSettings.hostMode) {
        Settings.HostMode.WiFi -> WiFiHost(
            listener,
            ConnectionSecurity.decode(requireNotNull(mSettings.connectionKeyHex), ConnectionSecurity.KEY_BYTES),
        )
        Settings.HostMode.Bluetooth -> BluetoothHost(listener)
    }

    override fun onDestroy() {
        phoneLocation.end()
        mNotifications.stop()
        mMedia.stop()
        mMediaState.value = null
        mHost.stop()
        mConnectedDevice.value = null
        mYandexMusic.close()
        super.onDestroy()
    }

    fun send(message: RPCMessage) {
        mHost.send(message)
    }

    fun sendWhenConnected(message: RPCMessage) {
        if (mConnectedDevice.value != null) send(message)
        else synchronized(mPendingMessages) { mPendingMessages.add(message) }
    }

    fun sendMediaCommand(command: MediaCommandData) {
        mMedia.execute(command)
    }

    fun recordGlassLocation(latitude: Double, longitude: Double) {
        if (mConnectedDevice.value == null) return
        mSettings.lastGlassLatitude = latitude.toString()
        mSettings.lastGlassLongitude = longitude.toString()
        mDiagnostics.value = mDiagnostics.value.copy(lastLatitude = latitude, lastLongitude = longitude)
    }

    private fun saveVoiceNote(note: VoiceNoteData) {
        val directory=getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS)?.resolve("GlassMate") ?: File(filesDir,"voice_notes")
        directory.mkdirs()
        File(directory,"voice-notes.txt").appendText("${java.text.DateFormat.getDateTimeInstance().format(java.util.Date(note.createdAt))}\t${note.text.replace('\n',' ')}\n")
        Toast.makeText(this, getString(R.string.voice_note_saved), Toast.LENGTH_SHORT).show()
    }

    val connectedDevice: StateFlow<ConnectedDevice?>
        get() = mConnectedDevice

    val settings: Settings
        get() = mSettings

    val mediaState: StateFlow<MediaStateData?>
        get() = mMediaState

    val yandexMusicState: StateFlow<YandexMusicState>
        get() = mYandexMusic.state

    val diagnostics: StateFlow<ConnectionDiagnostics>
        get() = mDiagnostics

    val deviceCommandResult: StateFlow<DeviceCommandResult?>
        get() = mDeviceCommandResult

    fun runDeviceCommand(action: DeviceCommand.Action) {
        mDeviceCommandResult.value = null
        sendWhenConnected(RPCMessage(DeviceAPI.SERVICE_NAME, DeviceCommand(action)))
    }

    fun setGlassScreenTimeout(seconds: Int) {
        mDeviceCommandResult.value = null
        sendWhenConnected(RPCMessage(DeviceAPI.SERVICE_NAME,
            DeviceCommand(DeviceCommand.Action.SetScreenTimeout, seconds * 1_000L)))
    }

    val mediaSyncState: StateFlow<MediaSyncState>
        get() = mMediaSync.state

    fun refreshMedia() = mMediaSync.refresh()
    fun importMedia(item: pro.irenica.glass.shared.media.sync.MediaItemData) = mMediaSync.import(item)
    fun deleteMedia(
        items: List<pro.irenica.glass.shared.media.sync.MediaItemData>,
        target: pro.irenica.glass.media.MediaDeleteTarget,
    ) = mMediaSync.delete(items, target)
    fun setMediaSyncMode(mode: pro.irenica.glass.media.MediaSyncMode) = mMediaSync.setMode(mode)
    val contacts: StateFlow<List<ContactData>> get() = mContacts.contacts
    fun addContact(uri: android.net.Uri) = mContacts.add(uri)
    fun removeContact(id: String) = mContacts.remove(id)
    val appsState: StateFlow<AppsState> get() = mApps.state
    val calendarStatus: StateFlow<String> get() = mCalendar.status
    fun syncCalendar() = mCalendar.publish()
    fun refreshApps() = mApps.refresh()
    fun launchApp(app: AppData) = mApps.launch(app)
    fun uninstallApp(app: AppData) = mApps.uninstall(app)
    fun installApp(uri: android.net.Uri) = mApps.install(uri)

    fun authorizeOrPlayYandexMusic() = mYandexMusic.authorizeOrPlayLiked()

    fun playLikedYandexMusic() = mYandexMusic.playFirstLiked()
    fun selectYandexMusicMode(mode: pro.irenica.glass.yandex.YandexMusicMode) = mYandexMusic.selectMode(mode)
    fun toggleYandexMusicShuffle() = mYandexMusic.toggleShuffle()
    fun toggleYandexMusicLike() = mYandexMusic.toggleLike()
    fun pauseYandexMusic()=mYandexMusic.pause()
    fun resumeYandexMusic()=mYandexMusic.resume()
    fun nextYandexMusic()=mYandexMusic.next()
    fun previousYandexMusic()=mYandexMusic.previous()

    private fun resetHandshake() {
        mHandshakeTimeoutJob?.cancel()
        mHandshakeTimeoutJob = null
        mDeviceHello.value = null
        mHandshakeState.value = HandshakeState.Waiting
    }

    private fun createHello(): DeviceHello {
        val info = packageManager.getPackageInfo(packageName, 0)
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
        return DeviceHello(
            DeviceProtocol.CURRENT_VERSION,
            DeviceProtocol.ROLE_PHONE,
            info.versionName ?: "unknown",
            versionCode,
            Build.MANUFACTURER,
            Build.MODEL,
            Build.VERSION.RELEASE,
            Build.VERSION.SDK_INT,
            arrayOf(
                DeviceProtocol.CAPABILITY_DEVICE_STATUS,
                DeviceProtocol.CAPABILITY_GPS,
                DeviceProtocol.CAPABILITY_NOTIFICATIONS,
                DeviceProtocol.CAPABILITY_WIFI_CONFIGURATION,
                DeviceProtocol.CAPABILITY_MEDIA_CONTROL,
                DeviceProtocol.CAPABILITY_AUDIO_UPLOAD,
                DeviceProtocol.CAPABILITY_MEDIA_SYNC,
                DeviceProtocol.CAPABILITY_CONTACTS,
                DeviceProtocol.CAPABILITY_NAVIGATION_TARGET,
                DeviceProtocol.CAPABILITY_APP_CATALOG,
                DeviceProtocol.CAPABILITY_APK_INSTALL,
                DeviceProtocol.CAPABILITY_NOTIFICATION_ACTIONS,
                DeviceProtocol.CAPABILITY_ROUTE_MANEUVERS,
                DeviceProtocol.CAPABILITY_DEVICE_CONTROLS,
                DeviceProtocol.CAPABILITY_SCREEN_CAPTURE_PROBE,
                DeviceProtocol.CAPABILITY_REMOTE_CAMERA,
                DeviceProtocol.CAPABILITY_CALENDAR,
                DeviceProtocol.CAPABILITY_VOICE_NOTES,
                DeviceProtocol.CAPABILITY_YANDEX_PLAYBACK,
                DeviceProtocol.CAPABILITY_WIFI_AUTHENTICATION,
            ),
        )
    }


    override fun onBind(intent: Intent): IBinder = mBinder.also { super.onBind(intent) }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        when (key) {
            Settings.GPS_ENABLED -> if (mSettings.isGPSEnabled) phoneLocation.begin() else phoneLocation.end()
            Settings.NOTIFICATIONS_ENABLED -> if (mSettings.isNotificationsEnabled) {
                mNotifications.start()
            } else {
                mNotifications.stop()
            }
        }
    }

    companion object {
        private const val TAG = "GlassService"
        private const val HANDSHAKE_TIMEOUT_MS = 10_000L

        @JvmStatic
        @Suppress("DEPRECATION")
        fun isRunning(context: Context): Boolean {
            val activity = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
            val component = GlassService::class.java.name
            return activity.getRunningServices(Int.MAX_VALUE).any {
                it.started && it.service.packageName == context.packageName && it.service.className == component
            }
        }

        fun createChannels(context: Context) = ServiceForegroundNotification.createChannel(context)
    }
}
