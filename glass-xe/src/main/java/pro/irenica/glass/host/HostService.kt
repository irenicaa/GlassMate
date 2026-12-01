package pro.irenica.glass.host

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.content.*
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.wifi.ScanResult
import android.net.wifi.WifiConfiguration
import android.net.wifi.WifiManager
import android.os.*
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import com.google.android.glass.media.Sounds
import com.google.android.glass.timeline.LiveCard
import com.google.android.glass.widget.CardBuilder
import pro.irenica.glass.host.apps.AppsManager
import pro.irenica.glass.host.apps.UninstallActivity
import pro.irenica.glass.host.audio.AudioTransferPlayer
import pro.irenica.glass.host.bluetooth.BluetoothClient
import pro.irenica.glass.host.camera.RemoteCameraActivity
import pro.irenica.glass.host.contacts.ContactsActivity
import pro.irenica.glass.host.core.BatteryStatus
import pro.irenica.glass.host.media.MediaCardController
import pro.irenica.glass.host.media.MediaSyncManager
import pro.irenica.glass.host.notes.VoiceNoteActivity
import pro.irenica.glass.host.notifications.NotificationActionsActivity
import pro.irenica.glass.host.notifications.NotificationsActivity
import pro.irenica.glass.host.notifications.NotificationsCardController
import pro.irenica.glass.platform.gps.MockGPS
import pro.irenica.glass.platform.media.MediaController
import pro.irenica.glass.platform.rpc.WiFiClient
import pro.irenica.glass.shared.apps.AppsAPI
import pro.irenica.glass.shared.device.*
import pro.irenica.glass.shared.security.ConnectionSecurity
import pro.irenica.glass.shared.media.sync.MediaSyncAPI
import pro.irenica.glass.shared.rpc.IRPCClient
import pro.irenica.glass.shared.rpc.RPCMessage
import pro.irenica.glass.shared.rpc.RPCMessageListener
import java.io.File

class HostService : Service() {
    private var liveCard: LiveCard? = null
    private var client: IRPCClient? = null
    private var wifiReceiver: BroadcastReceiver? = null
    private var dispatcher: GlassMessageDispatcher? = null
    private var gps: MockGPS? = null
    private var battery: BatteryStatus? = null
    private var notificationCards: NotificationsCardController? = null
    private var mediaCard: MediaCardController? = null
    private var audio: AudioTransferPlayer? = null
    private var mediaLibrary: MediaSyncManager? = null
    private var apps: AppsManager? = null
    private val observerHandler = Handler(Looper.getMainLooper())
    private val mediaObservers = mutableListOf<FileObserver>()
    private val mediaObserverLock = Any()
    @Volatile private var mediaObserversActive = false
    @Volatile private var mediaObserverGeneration = 0L
    private var mediaObserverWorker: Thread? = null
    @Volatile private var lastAnnouncedWifiSsid: String? = null
    private val publishMediaList = Runnable {
        mediaLibrary?.list()?.let { send(RPCMessage(MediaSyncAPI.ID, it)) }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (liveCard != null) {
            liveCard?.navigate()
            return START_STICKY
        }
        initialize(intent)
        return START_STICKY
    }

    @SuppressLint("WrongConstant")
    private fun initialize(intent: Intent?) {
        publishLiveCard()
        val locationProvider = MockGPS(this)
        gps = locationProvider
        runCatching { locationProvider.start() }
            .onFailure { Toast.makeText(this, it.localizedMessage, Toast.LENGTH_LONG).show() }

        val notifications = NotificationsCardController(this)
        val media = MediaCardController(this)
        val player = AudioTransferPlayer(this)
        val library = MediaSyncManager(this)
        val appManager = AppsManager(this)
        notificationCards = notifications
        mediaCard = media
        audio = player
        mediaLibrary = library
        apps = appManager

        battery = BatteryStatus(this) { send(RPCMessage(DeviceAPI.SERVICE_NAME, it)) }.also { it.start() }
        startMediaObserversAsync()
        registerWifiReceiver()
        reconnectSavedWifi()

        val savedHost = getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getString(PREF_WIFI_HOST, null)
        val transport = createClient(resolveConnectionType(intent), intent?.getStringExtra(EXTRA_IP) ?: savedHost)
        client = transport
        dispatcher = GlassMessageDispatcher(
            this, locationProvider, notifications, media, player, library, appManager,
            ::send, ::handleDevicePayload
        )
        connectUiSenders(appManager)
        transport.start(this, connectionListener(media))
    }

    private fun publishLiveCard() {
        liveCard = LiveCard(this, LIVE_CARD_TAG).apply {
            setViews(CardBuilder(applicationContext, CardBuilder.Layout.MENU)
                .setText(R.string.title_updating).remoteViews)
            setAction(PendingIntent.getActivity(
                this@HostService, 0,
                Intent(this@HostService, LiveCardMenuActivity::class.java), 0
            ))
            publish(LiveCard.PublishMode.SILENT)
        }
    }

    private fun connectUiSenders(appManager: AppsManager) {
        ContactsActivity.setSender(::send)
        NotificationActionsActivity.setSender(::send)
        RemoteCameraActivity.setSender { send(RPCMessage(DeviceAPI.SERVICE_NAME, it)) }
        UninstallActivity.setSender {
            send(RPCMessage(AppsAPI.ID, it))
            send(RPCMessage(AppsAPI.ID, appManager.list()))
        }
        VoiceNoteActivity.setSender(::send)
        MediaController.instance.setService(::send)
    }

    private fun connectionListener(media: MediaCardController) = object : RPCMessageListener {
        override fun onWaiting() = showStatus(getString(R.string.msg_waiting_for_connection))
        override fun onConnectionStarted(device: String) {
            showStatus(getString(R.string.msg_connected_to_s, device))
            media.onServiceConnected()
            lastAnnouncedWifiSsid = currentWifiSsid()
            send(RPCMessage(DeviceAPI.SERVICE_NAME, createHello()))
        }
        override fun onDataReceived(data: RPCMessage) { dispatcher?.accept(data) }
        override fun onConnectionLost(error: String?) {
            Toast.makeText(this@HostService, error ?: getString(R.string.msg_disconnected), Toast.LENGTH_LONG).show()
        }
        override fun onShutdown() = Unit
    }

    private fun send(message: RPCMessage) { client?.send(message) }

    private fun handleDevicePayload(payload: Any?) {
        when (payload) {
            is DeviceHello -> {
                Log.i(TAG, "Phone handshake: protocol=${payload.protocolVersion}, app=${payload.appVersion}")
                if (!DeviceProtocol.isCompatible(payload.protocolVersion)) {
                    Toast.makeText(this, "Incompatible phone protocol ${payload.protocolVersion}", Toast.LENGTH_LONG).show()
                }
            }
            is ConnectionConfiguration -> configureConnection(payload)
            is DeviceCommand -> handleDeviceCommand(payload)
        }
    }

    private fun configureConnection(configuration: ConnectionConfiguration) {
        val type = configuration.transport.takeIf(::isKnownConnectionType)
            ?: return
        val key = runCatching {
            ConnectionSecurity.decode(configuration.authenticationKey, ConnectionSecurity.KEY_BYTES)
        }.getOrNull() ?: return
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
            .putString(PREF_CONNECTION_TYPE, type)
            .putString(PREF_AUTHENTICATION_KEY, ConnectionSecurity.encode(key))
            .putString(PREF_WIFI_HOST, configuration.hostAddress)
            .apply()
        observerHandler.postDelayed({ restartService(DeviceCommand(DeviceCommand.Action.RestartGlassMate)) }, 1_500L)
    }

    private fun handleDeviceCommand(command: DeviceCommand) {
        when (command.action) {
            DeviceCommand.Action.ProbeScreenCapture -> thread("GlassScreenCaptureProbe") { probeScreenCapture(command) }
            DeviceCommand.Action.RestartGlassMate -> restartService(command)
            DeviceCommand.Action.TakePhoto -> launchCommandActivity(command, RemoteCameraActivity::class.java)
            DeviceCommand.Action.StartVoiceNote -> launchCommandActivity(command, VoiceNoteActivity::class.java)
            DeviceCommand.Action.SetScreenTimeout -> setScreenTimeout(command)
            else -> openSystemControl(command)
        }
    }

    private fun launchCommandActivity(command: DeviceCommand, type: Class<out android.app.Activity>) {
        runCatching { startActivity(Intent(this, type).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { result(command, false, it.localizedMessage) }
    }

    private fun setScreenTimeout(command: DeviceCommand) {
        val timeout = command.value.coerceIn(15_000L, 300_000L)
        val saved = runCatching {
            Settings.System.putInt(contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, timeout.toInt())
        }.getOrDefault(false)
        result(command, saved, if (saved) "Screen timeout set to $timeout ms" else "Could not save screen timeout")
    }

    @SuppressLint("WrongConstant")
    private fun openSystemControl(command: DeviceCommand) {
        runCatching {
            if (command.action == DeviceCommand.Action.FindSound) {
                (getSystemService(AUDIO_SERVICE) as AudioManager).playSoundEffect(Sounds.SUCCESS, 1f)
            } else {
                val action = when (command.action) {
                    DeviceCommand.Action.OpenWifi -> Settings.ACTION_WIFI_SETTINGS
                    DeviceCommand.Action.OpenBluetooth -> Settings.ACTION_BLUETOOTH_SETTINGS
                    DeviceCommand.Action.OpenSound -> Settings.ACTION_SOUND_SETTINGS
                    DeviceCommand.Action.OpenLanguage -> Settings.ACTION_LOCALE_SETTINGS
                    DeviceCommand.Action.OpenDeveloperSettings -> Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS
                    else -> error("Unsupported device command")
                }
                val requested = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val target = if (requested.resolveActivity(packageManager) != null) requested else {
                    Intent(GLASS_SETTINGS_ACTION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(target)
            }
        }.fold(
            onSuccess = { result(command, true, "Done") },
            onFailure = { result(command, false, it.localizedMessage) }
        )
    }

    private fun result(command: DeviceCommand, success: Boolean, detail: String?) {
        send(RPCMessage(DeviceAPI.SERVICE_NAME, DeviceCommandResult(command.action, success, detail)))
    }

    private fun probeScreenCapture(command: DeviceCommand) {
        val frame = File(cacheDir, "screen-capture-probe.png")
        val permission = checkCallingOrSelfPermission("android.permission.READ_FRAME_BUFFER") == PackageManager.PERMISSION_GRANTED
        val screencap = File("/system/bin/screencap")
        val screenrecord = File("/system/bin/screenrecord")
        var exit = -1
        var failure: String? = null
        runCatching {
            exit = ProcessBuilder(screencap.path, "-p", frame.path).redirectErrorStream(true).start().waitFor()
        }.onFailure { failure = "${it.javaClass.simpleName}: ${it.localizedMessage}" }
        val bytes = frame.takeIf(File::isFile)?.length() ?: 0L
        frame.delete()
        val detail = "READ_FRAME_BUFFER=$permission; screencap=${screencap.exists()}; " +
            "screenrecord=${screenrecord.exists()}; exit=$exit; pngBytes=$bytes" +
            (failure?.let { "; error=$it" } ?: "")
        result(command, exit == 0 && bytes > 0, detail)
    }

    private fun restartService(command: DeviceCommand) {
        runCatching {
            val pending = PendingIntent.getService(
                this, 7719, Intent(this, HostService::class.java), PendingIntent.FLAG_CANCEL_CURRENT
            )
            (getSystemService(ALARM_SERVICE) as AlarmManager).set(
                AlarmManager.RTC, System.currentTimeMillis() + 1_500L, pending
            )
            result(command, true, "GlassMate service is restarting")
            stopSelf()
        }.onFailure { result(command, false, it.localizedMessage) }
    }

    private fun showStatus(text: String) {
        liveCard?.takeIf(LiveCard::isPublished)?.setViews(
            CardBuilder(applicationContext, CardBuilder.Layout.MENU).setText(text).remoteViews
        )
    }

    private fun createClient(connectionType: String, wifiIp: String?): IRPCClient =
        if (connectionType == CONNECTION_TYPE_WIFI) {
            val encoded = getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getString(PREF_AUTHENTICATION_KEY, null)
            val key = encoded?.let {
                runCatching { ConnectionSecurity.decode(it, ConnectionSecurity.KEY_BYTES) }.getOrNull()
            }
            if (key == null) BluetoothClient() else WiFiClient(wifiIp, key)
        } else BluetoothClient()

    private fun resolveConnectionType(intent: Intent?): String {
        val requested = intent?.getStringExtra(EXTRA_CONNECTION_TYPE)?.takeIf(::isKnownConnectionType)
        if (requested != null) {
            getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit().putString(PREF_CONNECTION_TYPE, requested).apply()
            return requested
        }
        return getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
            .getString(PREF_CONNECTION_TYPE, CONNECTION_TYPE_BLUETOOTH)
            ?.takeIf(::isKnownConnectionType) ?: CONNECTION_TYPE_BLUETOOTH
    }

    private fun isKnownConnectionType(value: String) = value == CONNECTION_TYPE_BLUETOOTH || value == CONNECTION_TYPE_WIFI

    @Suppress("DEPRECATION")
    private fun createHello(): DeviceHello {
        val info = runCatching { packageManager.getPackageInfo(packageName, 0) }.getOrNull()
        return DeviceHello(
            DeviceProtocol.CURRENT_VERSION, DeviceProtocol.ROLE_GLASS_XE,
            info?.versionName ?: "unknown", info?.versionCode?.toLong() ?: 0L,
            Build.MANUFACTURER, Build.MODEL, Build.VERSION.RELEASE, Build.VERSION.SDK_INT,
            arrayOf(
                DeviceProtocol.CAPABILITY_DEVICE_STATUS, DeviceProtocol.CAPABILITY_GPS,
                DeviceProtocol.CAPABILITY_NOTIFICATIONS, DeviceProtocol.CAPABILITY_WIFI_CONFIGURATION,
                DeviceProtocol.CAPABILITY_MEDIA_CONTROL, DeviceProtocol.CAPABILITY_AUDIO_UPLOAD,
                DeviceProtocol.CAPABILITY_MEDIA_SYNC, DeviceProtocol.CAPABILITY_CONTACTS,
                DeviceProtocol.CAPABILITY_NAVIGATION_TARGET, DeviceProtocol.CAPABILITY_APP_CATALOG,
                DeviceProtocol.CAPABILITY_APK_INSTALL, DeviceProtocol.CAPABILITY_NOTIFICATION_ACTIONS,
                DeviceProtocol.CAPABILITY_ROUTE_MANEUVERS, DeviceProtocol.CAPABILITY_DEVICE_CONTROLS,
                DeviceProtocol.CAPABILITY_SCREEN_CAPTURE_PROBE, DeviceProtocol.CAPABILITY_REMOTE_CAMERA,
                DeviceProtocol.CAPABILITY_CALENDAR, DeviceProtocol.CAPABILITY_VOICE_NOTES,
                DeviceProtocol.CAPABILITY_YANDEX_PLAYBACK,
                DeviceProtocol.CAPABILITY_WIFI_AUTHENTICATION
            ), currentWifiSsid()
        )
    }

    @Suppress("DEPRECATION")
    private fun currentWifiSsid(): String? {
        val wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return null
        normalizeSsid(wifi.connectionInfo?.ssid)?.let { return it }
        val networkId = wifi.connectionInfo?.networkId ?: -1
        wifi.configuredNetworks?.firstOrNull { it.networkId == networkId }
            ?.let { normalizeSsid(it.SSID) }?.let { return it }
        val connectivity = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        return normalizeSsid(connectivity?.activeNetworkInfo?.takeIf { it.type == ConnectivityManager.TYPE_WIFI }?.extraInfo)
    }

    private fun normalizeSsid(raw: String?): String? {
        var value = raw?.trim()?.trim('"')?.trim().orEmpty()
        if (value.isBlank() || value.equals("0x", true) || value.equals(WifiManager.UNKNOWN_SSID, true)
            || value.equals("<unknown ssid>", true)) return null
        return value
    }

    private fun registerWifiReceiver() {
        if (wifiReceiver != null) return
        wifiReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == WifiManager.SCAN_RESULTS_AVAILABLE_ACTION) connectStrongestSavedWifi()
                announceWifiChange()
            }
        }.also {
            registerReceiver(it, IntentFilter().apply {
                addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION)
                addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
                addAction(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
            })
        }
    }

    private fun announceWifiChange() {
        val current = currentWifiSsid()
        if (current == lastAnnouncedWifiSsid) return
        lastAnnouncedWifiSsid = current
        send(RPCMessage(DeviceAPI.SERVICE_NAME, createHello()))
    }

    @Suppress("DEPRECATION")
    private fun reconnectSavedWifi() {
        val wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return
        if (wifi.connectionInfo?.ipAddress != 0) return
        if (!wifi.isWifiEnabled) wifi.isWifiEnabled = true
        if (!wifi.startScan()) Log.w(TAG, "Could not scan for saved Wi-Fi networks")
    }

    @Suppress("DEPRECATION")
    private fun connectStrongestSavedWifi() {
        val wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return
        if (wifi.connectionInfo?.ipAddress != 0) return
        val strength = wifi.scanResults.orEmpty().groupBy(ScanResult::SSID)
            .mapValues { (_, rows) -> rows.maxOf(ScanResult::level) }
        val best: WifiConfiguration = wifi.configuredNetworks.orEmpty()
            .mapNotNull { saved -> normalizeSsid(saved.SSID)?.let { strength[it]?.let { level -> saved to level } } }
            .maxByOrNull { it.second }?.first ?: return
        wifi.enableNetwork(best.networkId, true)
        wifi.reconnect()
    }

    override fun onDestroy() {
        stopMediaObservers()
        wifiReceiver?.let { runCatching { unregisterReceiver(it) } }
        wifiReceiver = null
        audio?.release(); audio = null
        battery?.stop(); battery = null
        client?.stop(); client = null
        ContactsActivity.setSender(null)
        NotificationActionsActivity.setSender(null)
        RemoteCameraActivity.setSender(null)
        UninstallActivity.setSender(null)
        VoiceNoteActivity.setSender(null)
        MediaController.instance.clearService()
        notificationCards?.remove(); notificationCards = null
        mediaCard?.remove(); mediaCard = null
        gps?.remove(); gps = null
        liveCard?.takeIf(LiveCard::isPublished)?.unpublish(); liveCard = null
        dispatcher = null
        super.onDestroy()
    }

    private fun startMediaObserversAsync() {
        val generation = synchronized(mediaObserverLock) {
            mediaObserversActive = true
            ++mediaObserverGeneration
        }
        mediaObserverWorker = thread("GlassMediaObservers") {
            observeMediaTree(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM), generation)
            observeMediaTree(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), generation)
        }
    }

    private fun observeMediaTree(directory: File?, generation: Long) {
        if (!mediaObserversActive || generation != mediaObserverGeneration || directory?.isDirectory != true) return
        @Suppress("DEPRECATION")
        val observer = object : FileObserver(directory.path, CLOSE_WRITE or MOVED_TO or CREATE or DELETE or MOVED_FROM) {
            override fun onEvent(event: Int, path: String?) {
                if (!mediaObserversActive) return
                observerHandler.removeCallbacks(publishMediaList)
                observerHandler.postDelayed(publishMediaList, 700L)
                if (event and CREATE != 0) observerHandler.postDelayed(::refreshMediaObservers, 900L)
            }
        }
        synchronized(mediaObserverLock) {
            if (!mediaObserversActive || generation != mediaObserverGeneration) return
            observer.startWatching()
            mediaObservers += observer
        }
        directory.listFiles().orEmpty().filter(File::isDirectory).forEach { observeMediaTree(it, generation) }
    }

    private fun refreshMediaObservers() {
        stopMediaObservers()
        startMediaObserversAsync()
    }

    private fun stopMediaObservers() {
        observerHandler.removeCallbacks(publishMediaList)
        synchronized(mediaObserverLock) {
            mediaObserversActive = false
            mediaObserverGeneration++
            mediaObservers.forEach(FileObserver::stopWatching)
            mediaObservers.clear()
        }
        mediaObserverWorker?.interrupt()
        mediaObserverWorker = null
    }

    private fun thread(name: String, action: () -> Unit) = kotlin.concurrent.thread(name = name, block = action)

    companion object {
        private const val TAG = "GlassMateHost"
        private const val LIVE_CARD_TAG = "GlassMate"
        private const val PREFS_NAME = "host_service"
        private const val PREF_CONNECTION_TYPE = "connection_type"
        private const val PREF_AUTHENTICATION_KEY = "connection_authentication_key"
        private const val PREF_WIFI_HOST = "wifi_host"
        private const val GLASS_SETTINGS_ACTION = "com.google.glass.action.ACTION_GO_TO_SETTINGS"
        const val EXTRA_CONNECTION_TYPE = "connection_type"
        const val EXTRA_IP = "ip"
        const val CONNECTION_TYPE_BLUETOOTH = "bluetooth"
        const val CONNECTION_TYPE_WIFI = "wifi"
        const val DEFAULT_WIFI_IP = "192.168.1.180"
    }
}
