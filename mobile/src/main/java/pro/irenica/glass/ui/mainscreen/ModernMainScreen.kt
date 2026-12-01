package pro.irenica.glass.ui.mainscreen

import android.app.Activity
import android.Manifest
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.session.PlaybackState
import android.net.Uri
import androidx.annotation.StringRes
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.graphics.drawable.toBitmap
import androidx.core.os.LocaleListCompat
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.security.SecureRandom
import androidx.navigation.NavHostController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pro.irenica.glass.R
import pro.irenica.glass.backup.SettingsBackup
import pro.irenica.glass.core.ConnectionState
import pro.irenica.glass.core.HandshakeState
import pro.irenica.glass.core.Settings
import pro.irenica.glass.media.MediaSyncMode
import pro.irenica.glass.shared.device.DeviceCommand
import pro.irenica.glass.shared.device.DeviceProtocol
import pro.irenica.glass.shared.media.MediaCommandData
import pro.irenica.glass.shared.media.MediaStateData
import pro.irenica.glass.shared.audio.AudioPlaybackCommand
import pro.irenica.glass.shared.audio.AudioTransferAPI
import pro.irenica.glass.shared.rpc.RPCMessage
import pro.irenica.glass.ui.AppRoute
import pro.irenica.glass.ui.MainActivity
import pro.irenica.glass.yandex.YandexMusicMode

private enum class MainTab(@StringRes val label: Int, val icon: ImageVector) {
    Home(R.string.tab_home, Icons.Default.Home),
    Music(R.string.tab_music, Icons.Default.MusicNote),
    Glass(R.string.tab_menu, Icons.Default.Visibility),
    Settings(R.string.tab_settings, Icons.Default.Settings),
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModernMainScreen(
    navController: NavHostController?,
    settings: SettingsController,
    serviceController: IServiceController?,
) {
    var selected by rememberSaveable { mutableStateOf(MainTab.Home) }
    val isServiceRunning by settings.isServiceRunning.observeAsState(false)
    val connected by serviceController?.connectedDevice?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(null) }
    val yandex by serviceController?.yandexMusicState?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(pro.irenica.glass.yandex.YandexMusicState()) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GlassesMark(Modifier.size(34.dp), MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Text(if (selected == MainTab.Home) stringResource(R.string.glassmate_title) else stringResource(selected.label), fontWeight = FontWeight.Bold)
                    }
                },
                actions = {
                    IconButton(onClick = { selected = MainTab.Settings }) {
                        Icon(Icons.Default.NotificationsNone, stringResource(R.string.cd_settings_notifications))
                    }
                },
            )
        },
        bottomBar = {
            Column {
                if (selected != MainTab.Music && yandex.currentTitle != null) {
                    MiniPlayer(yandex, serviceController) { selected = MainTab.Music }
                }
                NavigationBar {
                    MainTab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = selected == tab,
                            onClick = { selected = tab },
                            icon = { Icon(tab.icon, stringResource(tab.label)) },
                            label = { Text(stringResource(tab.label)) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (selected) {
                MainTab.Home -> HomeTab(isServiceRunning, connected, settings, serviceController) { selected = it }
                MainTab.Music -> MusicTab(connected, serviceController)
                MainTab.Glass -> GlassTab(navController, connected != null, serviceController)
                MainTab.Settings -> SettingsTab(navController, settings, serviceController)
            }
        }
    }
}

@Composable
private fun MiniPlayer(
    state: pro.irenica.glass.yandex.YandexMusicState,
    service: IServiceController?,
    open: () -> Unit,
) {
    val controlsEnabled = state.authorized && state.currentTitle != null && !state.busy
    Surface(onClick = open, color = MaterialTheme.colorScheme.surfaceContainerHigh, tonalElevation = 4.dp) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 68.dp).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val bitmap = remember(state.coverJpeg) {
                state.coverJpeg?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
            }
            Box(
                Modifier.size(52.dp).background(Color(0xFF1A3152), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (bitmap != null) Image(bitmap.asImageBitmap(), stringResource(R.string.cd_album_cover), Modifier.fillMaxSize())
                else Icon(Icons.Default.MusicNote, null, tint = Color.White)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(state.currentTitle.orEmpty(), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(state.currentArtist.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            IconButton(
                onClick = { if (state.playing) service?.pauseYandexMusic() else service?.resumeYandexMusic() },
                enabled = controlsEnabled,
            ) {
                Icon(if (state.playing) Icons.Default.Pause else Icons.Default.PlayArrow, stringResource(if (state.playing) R.string.action_pause else R.string.action_play))
            }
            IconButton(onClick = { service?.nextYandexMusic() }, enabled = controlsEnabled) {
                Icon(Icons.Default.SkipNext, stringResource(R.string.action_next))
            }
        }
    }
}

@Composable
private fun ScreenColumn(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
    content = content,
)

@Composable
private fun HomeTab(
    running: Boolean,
    device: pro.irenica.glass.core.ConnectedDevice?,
    settings: SettingsController,
    service: IServiceController?,
    selectTab: (MainTab) -> Unit,
) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val compact = maxHeight < 620.dp
    val heroImageHeight = minOf(maxWidth / 2, maxHeight * if (compact) .30f else .34f)
        .coerceIn(128.dp, 250.dp)
    val batteryRowHeight = if (compact) 54.dp else 62.dp
    val connectionRowHeight = if (compact) 48.dp else 54.dp

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp),
    ) {
    val name by device?.name?.collectAsStateWithLifecycle() ?: remember { mutableStateOf("Google Glass") }
    val battery by device?.batteryStatus?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(null) }
    val lastBatteryLevel by settings.lastGlassBatteryLevel.observeAsState(-1)
    val hello by device?.hello?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(null) }
    val handshake by device?.handshakeState?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(HandshakeState.Waiting) }
    val ready = device != null && handshake == HandshakeState.Ready
    val displayedBatteryLevel = battery?.level ?: lastBatteryLevel.takeIf { it >= 0 }

    LaunchedEffect(battery?.level) {
        battery?.level?.let(settings::setLastGlassBatteryLevel)
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(24.dp),
    ) {
        if (ready) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.fillMaxWidth().height(heroImageHeight).background(
                        Brush.radialGradient(listOf(MaterialTheme.colorScheme.primary.copy(alpha = .08f), Color.Transparent)),
                        RoundedCornerShape(24.dp),
                    ),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(R.drawable.glass_hero_loose_sketch),
                        contentDescription = "Glass",
                        modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 4.dp),
                        contentScale = ContentScale.Fit,
                    )
                }
                Text(name.ifBlank { "Google Glass" }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(7.dp))
                StatusPill(stringResource(R.string.status_connected), Color(0xFF188038), Icons.Default.CheckCircle)
            }
        } else {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.Visibility, null, Modifier.size(32.dp), MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Google Glass", fontWeight = FontWeight.Bold)
                    Text(
                        stringResource(if (running) R.string.status_glass_app_not_responding else R.string.status_connection_disabled),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    if (ready || displayedBatteryLevel != null) {
        Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                BatteryConnectionRow(
                    level = displayedBatteryLevel,
                    charging = battery?.isCharging == true,
                    rowHeight = batteryRowHeight,
                    onClick = { selectTab(MainTab.Glass) },
                )
                if (ready) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    ConnectionStatusRow(Icons.Default.Bluetooth, rowHeight = connectionRowHeight, onClick = { selectTab(MainTab.Glass) })
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ConnectionStatusRow(
                    Icons.Default.Wifi,
                    label = hello?.wifiSsid,
                    connected = !hello?.wifiSsid.isNullOrBlank(),
                    rowHeight = connectionRowHeight,
                    onClick = { selectTab(MainTab.Glass) },
                )
                }
            }
        }
    }

    if (!ready) {
        Button(
            onClick = {
                if (!running) settings.setServiceRunning(true)
                else service?.reconnect()
            },
            modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(16.dp),
        ) {
            Icon(Icons.Default.Link, null)
            Spacer(Modifier.width(10.dp))
            Text(stringResource(if (running) R.string.action_reconnect else R.string.action_connect))
        }
    }

    }
}

@Composable
private fun MusicTab(device: pro.irenica.glass.core.ConnectedDevice?, service: IServiceController?) {
    val media by service?.mediaState?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(null) }
    val yandex by service?.yandexMusicState?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(pro.irenica.glass.yandex.YandexMusicState()) }
    val hello by device?.hello?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(null) }
    val handshake by device?.handshakeState?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(HandshakeState.Waiting) }
    val glassReady = handshake == HandshakeState.Ready && hello?.supports(DeviceProtocol.CAPABILITY_AUDIO_UPLOAD) == true
    val isPlaying = media?.playbackState == MediaStateData.PlaybackStateValue.Playing
    val controlsEnabled = yandex.authorized
    var volume by rememberSaveable { mutableFloatStateOf(1f) }

    Box(Modifier.fillMaxSize().padding(12.dp)) {
        Card(
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(28.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFFFFD600)),
        ) {
            Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(stringResource(R.string.yandex_music), fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Color(0xFF201A00), modifier = Modifier.weight(1f))
                FilterChip(
                    selected = yandex.mode == YandexMusicMode.Wave,
                    onClick = { service?.selectYandexMusicMode(YandexMusicMode.Wave) },
                    label = { Text(stringResource(R.string.music_mode_wave), maxLines = 1, fontWeight = FontWeight.SemiBold) },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = Color(0xFFFFD600),
                        labelColor = Color(0xFF201A00),
                        selectedContainerColor = Color(0xFF201A00),
                        selectedLabelColor = Color.White,
                    ),
                )
                FilterChip(
                    selected = yandex.mode == YandexMusicMode.Favorites,
                    onClick = { service?.selectYandexMusicMode(YandexMusicMode.Favorites) },
                    label = { Text(stringResource(R.string.music_mode_favorites), maxLines = 1, fontWeight = FontWeight.SemiBold) },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = Color(0xFFFFD600),
                        labelColor = Color(0xFF201A00),
                        selectedContainerColor = Color(0xFF201A00),
                        selectedLabelColor = Color.White,
                    ),
                )
            }
            AlbumArtwork(media, yandex.coverJpeg, Modifier.fillMaxWidth().weight(1f).padding(horizontal = 16.dp))
            Surface(shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), color = MaterialTheme.colorScheme.surface) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(media?.title ?: yandex.currentTitle ?: stringResource(R.string.my_favorites_plain), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val subtitle = media?.artist ?: yandex.currentArtist ?: yandex.status
                    if (subtitle.isNotBlank() && subtitle != stringResource(R.string.status_glass_ready_for_music)) {
                        Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    val durationMs = media?.durationMs ?: 0
                    if (durationMs > 0) {
                        val progress = ((media?.positionMs ?: 0).toFloat() / durationMs).coerceIn(0f, 1f)
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { service?.toggleYandexMusicShuffle() },
                            enabled = controlsEnabled && yandex.mode == YandexMusicMode.Favorites,
                        ) {
                            Icon(
                                Icons.Default.Shuffle,
                                stringResource(if (yandex.shuffleEnabled) R.string.action_shuffle_on else R.string.action_shuffle),
                                tint = if (yandex.shuffleEnabled) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                            )
                        }
                        IconButton(onClick = { service?.previousYandexMusic() }, enabled = controlsEnabled) { Icon(Icons.Default.SkipPrevious, stringResource(R.string.action_previous)) }
                        FilledIconButton(
                            onClick = {
                                when {
                                    isPlaying || yandex.playing -> service?.pauseYandexMusic()
                                    yandex.currentTitle != null || media?.title != null -> service?.resumeYandexMusic()
                                    else -> service?.selectYandexMusicMode(yandex.mode)
                                }
                            },
                            enabled = controlsEnabled && glassReady && !yandex.busy,
                            modifier = Modifier.size(56.dp),
                        ) { Icon(if (isPlaying || yandex.playing) Icons.Default.Pause else Icons.Default.PlayArrow, stringResource(if (isPlaying || yandex.playing) R.string.action_pause else R.string.action_play), Modifier.size(30.dp)) }
                        IconButton(onClick = { service?.nextYandexMusic() }, enabled = controlsEnabled) { Icon(Icons.Default.SkipNext, stringResource(R.string.action_next)) }
                        IconButton(
                            onClick = { service?.toggleYandexMusicLike() },
                            enabled = controlsEnabled && yandex.currentTrackId != null && !yandex.busy,
                        ) {
                            Icon(
                                if (yandex.currentLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                stringResource(if (yandex.currentLiked) R.string.action_unlike else R.string.action_like),
                                tint = if (yandex.currentLiked) Color(0xFFE53935) else LocalContentColor.current,
                            )
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, stringResource(R.string.volume))
                        Slider(
                            value = volume,
                            onValueChange = { volume = it },
                            onValueChangeFinished = {
                                service?.send(
                                    RPCMessage(
                                        AudioTransferAPI.ID,
                                        AudioPlaybackCommand(
                                            AudioPlaybackCommand.Action.SetVolume,
                                            (volume * 100).toInt(),
                                        ),
                                    ),
                                )
                            },
                            modifier = Modifier.weight(1f),
                            enabled = glassReady,
                        )
                        Text("${(volume * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
                    }
                    if (yandex.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
            }
        }
    }
}

@Composable
private fun AlbumArtwork(media: MediaStateData?, fallbackCover: ByteArray?, modifier: Modifier) {
    val bitmap = remember(media?.artwork, fallbackCover) {
        (media?.artwork?.bytes ?: fallbackCover)?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
    }
    Box(modifier.background(Color(0xFF1A3152), RoundedCornerShape(24.dp)), contentAlignment = Alignment.Center) {
        if (bitmap != null) Image(bitmap.asImageBitmap(), stringResource(R.string.cd_album_cover), Modifier.fillMaxSize())
        else Icon(Icons.Default.MusicNote, null, Modifier.size(92.dp), Color.White.copy(alpha = .9f))
    }
}

@Composable
private fun GlassTab(nav: NavHostController?, connected: Boolean, service: IServiceController?) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val context = LocalContext.current
    var showNavigation by remember { mutableStateOf(false) }
    val tileHeight = ((maxHeight - 100.dp) / 4).coerceIn(76.dp, 104.dp)
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!connected) StatusPill(stringResource(R.string.status_glass_not_connected), Color(0xFF8A4F00), Icons.Default.Info)
        Text(stringResource(R.string.glass_capabilities), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        FeatureRow(
            Feature(Icons.Default.Navigation, R.string.feature_navigation) { showNavigation = true },
            Feature(Icons.Default.CameraAlt, R.string.feature_camera) { service?.runDeviceCommand(DeviceCommand.Action.TakePhoto) },
            tileHeight,
        )
        FeatureRow(
            Feature(Icons.Default.PhotoLibrary, R.string.feature_media) { nav?.navigate(AppRoute.MediaSync.route) },
            Feature(Icons.Default.Apps, R.string.feature_apps) { nav?.navigate(AppRoute.Apps.route) },
            tileHeight,
        )
        FeatureRow(
            Feature(Icons.Default.Contacts, R.string.feature_contacts) { nav?.navigate(AppRoute.Contacts.route) },
            Feature(Icons.Default.RecordVoiceOver, R.string.feature_voice_note) { service?.runDeviceCommand(DeviceCommand.Action.StartVoiceNote) },
            tileHeight,
        )
        FeatureRow(
            Feature(Icons.AutoMirrored.Filled.VolumeUp, R.string.feature_find_sound) { service?.runDeviceCommand(DeviceCommand.Action.FindSound) },
            null,
            tileHeight,
        )
    }
    if (showNavigation) {
        NavigationTargetDialog(
            onDismiss = { showNavigation = false },
            onOpenMaps = {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q="))
                runCatching { context.startActivity(intent) }
                showNavigation = false
            },
        )
    }
}

@Composable
private fun NavigationTargetDialog(
    onDismiss: () -> Unit,
    onOpenMaps: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Navigation, null) },
        title = { Text(stringResource(R.string.navigation_dialog_title)) },
        text = {
            Text(stringResource(R.string.navigation_share_instructions))
        },
        confirmButton = {
            Button(onClick = onOpenMaps) {
                Text(stringResource(R.string.action_open_maps))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

private data class Feature(val icon: ImageVector, @StringRes val label: Int, val action: () -> Unit)

@Composable
private fun FeatureRow(first: Feature, second: Feature?, height: androidx.compose.ui.unit.Dp) = Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    listOfNotNull(first, second).forEach { item ->
        Card(onClick = item.action, modifier = Modifier.weight(1f).height(height), shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Icon(item.icon, null, Modifier.size(28.dp), MaterialTheme.colorScheme.primary)
                Text(stringResource(item.label), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall, maxLines = 2)
            }
        }
    }
    if (second == null) Spacer(Modifier.weight(1f))
}

@Composable
private fun SettingsTab(
    navController: NavHostController?,
    settings: SettingsController,
    service: IServiceController?,
) = ScreenColumn {
    val context = LocalContext.current
    val notifications by settings.notificationsEnabled.observeAsState(false)
    val notificationPackages by settings.notificationAllowedPackages.observeAsState(emptySet())
    val screenTimeout by settings.glassScreenTimeoutSeconds.observeAsState(30)
    val hostMode by settings.hostMode.observeAsState(Settings.HostMode.Bluetooth)
    val passwordConfigured by settings.connectionPasswordConfigured.observeAsState(false)
    val connected by service?.connectedDevice?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(null) }
    val remoteHello by connected?.hello?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(null) }
    val supportsSecureWifi = remoteHello?.supports(DeviceProtocol.CAPABILITY_WIFI_AUTHENTICATION) == true
    val mediaState by service?.mediaSyncState?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(null) }
    val yandex by service?.yandexMusicState?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(pro.irenica.glass.yandex.YandexMusicState()) }
    var showNotificationApps by remember { mutableStateOf(false) }
    var showConnectionSettings by rememberSaveable { mutableStateOf(false) }
    var showDeviceControls by rememberSaveable { mutableStateOf(false) }
    var showDiagnostics by rememberSaveable { mutableStateOf(false) }
    var connectionPassword by rememberSaveable { mutableStateOf("") }
    var selectedHostMode by remember(hostMode) { mutableStateOf(hostMode) }
    var backupStatus by remember { mutableStateOf<Pair<Int, String?>>(R.string.backup_exported to null) }
    var showBackupStatus by remember { mutableStateOf(false) }
    val backup = remember(context) { SettingsBackup(context) }
    val exportBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let {
            runCatching { backup.export(it) }
                .onSuccess { backupStatus = R.string.backup_exported to null; showBackupStatus = true }
                .onFailure { error -> backupStatus = R.string.backup_failed to error.localizedMessage.orEmpty(); showBackupStatus = true }
        }
    }
    val importBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            runCatching { backup.restore(it) }
                .onSuccess { backupStatus = R.string.backup_restored to null; showBackupStatus = true }
                .onFailure { error -> backupStatus = R.string.backup_failed to error.localizedMessage.orEmpty(); showBackupStatus = true }
        }
    }
    val calendarPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) service?.syncCalendar()
    }
    val connectionPasswordValid = connectionPassword.length >= pro.irenica.glass.shared.security.ConnectionSecurity.MIN_PASSWORD_LENGTH
    Card(
        onClick = { navController?.navigate(AppRoute.UsageGuide.route) },
        shape = RoundedCornerShape(24.dp),
    ) {
        ListItem(
            headlineContent = { Text(stringResource(R.string.usage_guide_title), fontWeight = FontWeight.Bold) },
            supportingContent = { Text(stringResource(R.string.usage_guide_summary)) },
            leadingContent = { Icon(Icons.AutoMirrored.Filled.HelpOutline, null) },
            trailingContent = { Icon(Icons.Default.ChevronRight, null) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        )
    }
    Card(shape = RoundedCornerShape(24.dp)) {
        Column(Modifier.fillMaxWidth()) {
            ListItem(
                headlineContent = { Text(stringResource(R.string.connection_settings_title), fontWeight = FontWeight.Bold) },
                supportingContent = {
                    Text(stringResource(
                        if (passwordConfigured) R.string.connection_settings_summary_configured
                        else R.string.connection_settings_summary_unconfigured,
                        stringResource(if (hostMode == Settings.HostMode.Bluetooth) R.string.connection_bluetooth else R.string.connection_wifi),
                    ))
                },
                leadingContent = { Icon(Icons.Default.Security, null) },
                trailingContent = {
                    Icon(
                        if (showConnectionSettings) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        stringResource(if (showConnectionSettings) R.string.action_collapse else R.string.action_expand),
                    )
                },
                modifier = Modifier.clickable { showConnectionSettings = !showConnectionSettings },
            )
            if (showConnectionSettings) Column(
                Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    stringResource(R.string.connection_settings_explanation),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    Settings.HostMode.entries.forEachIndexed { index, mode ->
                        SegmentedButton(
                            selected = selectedHostMode == mode,
                            onClick = { selectedHostMode = mode },
                            shape = SegmentedButtonDefaults.itemShape(index, Settings.HostMode.entries.size),
                        ) {
                            Text(stringResource(if (mode == Settings.HostMode.Bluetooth) R.string.connection_bluetooth else R.string.connection_wifi))
                        }
                    }
                }
                OutlinedTextField(
                    value = connectionPassword,
                    onValueChange = { connectionPassword = it },
                    label = { Text(stringResource(R.string.connection_password)) },
                    placeholder = if (passwordConfigured) {
                        { Text(stringResource(R.string.connection_password_unchanged)) }
                    } else null,
                    supportingText = {
                        Text(stringResource(
                            if (passwordConfigured) R.string.connection_password_configured
                            else R.string.connection_password_requirement,
                        ))
                    },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(
                    onClick = { connectionPassword = generateConnectionPassword() },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.connection_generate_password)) }
                Button(
                    onClick = {
                        settings.configureConnection(selectedHostMode, connectionPassword)
                        connectionPassword = ""
                        showConnectionSettings = false
                    },
                    enabled = supportsSecureWifi && (connectionPasswordValid || passwordConfigured),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.connection_apply)) }
                if (!supportsSecureWifi) Text(
                    stringResource(if (connected == null) R.string.connection_apply_requires_glass else R.string.connection_update_glass),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.feature_notifications), fontWeight = FontWeight.Medium)
            Text(
                stringResource(R.string.notification_apps_selected, notificationPackages.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = { showNotificationApps = true }) {
            Text(stringResource(R.string.action_choose_apps))
        }
        Switch(notifications, settings::setNotificationsEnabled)
    }
    if (showNotificationApps) NotificationAppsDialog(
        selected = notificationPackages,
        onChange = settings::setNotificationPackageAllowed,
        onDismiss = { showNotificationApps = false },
    )
    ScreenTimeoutSelector(screenTimeout) { seconds ->
        settings.setGlassScreenTimeoutSeconds(seconds)
        service?.setGlassScreenTimeout(seconds)
    }
    mediaState?.let { state ->
        MediaSyncModeSelector(state.mode) { service?.setMediaSyncMode(it) }
    }
    CollapsibleSettingsCard(
        title = stringResource(R.string.device_controls_title),
        summary = stringResource(R.string.device_controls_summary),
        icon = Icons.Default.Tune,
        expanded = showDeviceControls,
        onToggle = { showDeviceControls = !showDeviceControls },
    ) {
        DeviceControlRow(Icons.Default.Wifi, R.string.device_open_wifi) { service?.runDeviceCommand(DeviceCommand.Action.OpenWifi) }
        DeviceControlRow(Icons.Default.Bluetooth, R.string.device_open_bluetooth) { service?.runDeviceCommand(DeviceCommand.Action.OpenBluetooth) }
        DeviceControlRow(Icons.AutoMirrored.Filled.VolumeUp, R.string.device_open_sound) { service?.runDeviceCommand(DeviceCommand.Action.OpenSound) }
        DeviceControlRow(Icons.Default.Language, R.string.device_open_language) { service?.runDeviceCommand(DeviceCommand.Action.OpenLanguage) }
        DeviceControlRow(Icons.Default.DeveloperMode, R.string.device_open_developer) { service?.runDeviceCommand(DeviceCommand.Action.OpenDeveloperSettings) }
        DeviceControlRow(Icons.Default.NotificationsActive, R.string.feature_find_sound) { service?.runDeviceCommand(DeviceCommand.Action.FindSound) }
        DeviceControlRow(Icons.Default.ScreenshotMonitor, R.string.device_probe_screen) { service?.runDeviceCommand(DeviceCommand.Action.ProbeScreenCapture) }
        DeviceControlRow(Icons.Default.RestartAlt, R.string.device_restart_service) { service?.runDeviceCommand(DeviceCommand.Action.RestartGlassMate) }
        DeviceControlRow(Icons.Default.Event, R.string.device_sync_calendar) { calendarPermission.launch(Manifest.permission.READ_CALENDAR) }
        DeviceControlRow(Icons.Default.Save, R.string.backup_export) { exportBackup.launch("glassmate-settings.json") }
        DeviceControlRow(Icons.Default.Restore, R.string.backup_import) { importBackup.launch(arrayOf("application/json", "text/plain")) }
        if (showBackupStatus) Text(
            backupStatus.second?.let { stringResource(backupStatus.first, it) } ?: stringResource(backupStatus.first),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val result by service?.deviceCommandResult?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(null) }
        result?.let {
            Text(
                stringResource(if (it.success) R.string.device_command_success else R.string.device_command_failure, it.action.name, it.message),
                style = MaterialTheme.typography.bodySmall,
                color = if (it.success) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
        }
    }
    val diagnostics by service?.diagnostics?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(null) }
    CollapsibleSettingsCard(
        title = stringResource(R.string.diagnostics_title),
        summary = diagnostics?.let { stringResource(R.string.diagnostics_summary, it.transport.name, it.state.name) }
            ?: stringResource(R.string.diagnostics_unavailable),
        icon = Icons.Default.MonitorHeart,
        expanded = showDiagnostics,
        onToggle = { showDiagnostics = !showDiagnostics },
    ) {
        diagnostics?.let { DiagnosticsDetails(it) }
            ?: Text(stringResource(R.string.diagnostics_unavailable), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Card(shape = RoundedCornerShape(24.dp)) {
        Column(
            Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.settings_yandex_music), fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (yandex.authorized) Icons.Default.CheckCircle else Icons.Default.Info,
                    null,
                    tint = if (yandex.authorized) Color(0xFF18A83B) else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(10.dp))
                Text(stringResource(if (yandex.authorized) R.string.music_authorized else R.string.music_not_authorized))
            }
            if (!yandex.authorized) {
                Button(
                    onClick = { service?.authorizeOrPlayYandexMusic() },
                    enabled = !yandex.busy,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.action_sign_in_yandex)) }
            }
            if (yandex.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            yandex.userCode?.let {
                Text(stringResource(R.string.authorization_code, it), style = MaterialTheme.typography.titleLarge)
            }
            yandex.verificationUrl?.let { url ->
                TextButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }) {
                    Text(stringResource(R.string.action_open_authorization))
                }
            }
        }
    }
    LanguageSelector()
    Card(shape = RoundedCornerShape(20.dp)) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painterResource(R.drawable.author_avatar),
                    stringResource(R.string.author_avatar),
                    Modifier.size(44.dp)
                        .clip(CircleShape)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                    contentScale = ContentScale.Crop,
                )
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(stringResource(R.string.about_author), fontWeight = FontWeight.SemiBold)
                    Text(
                        stringResource(R.string.about_project_links),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    onClick = {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/irenica_ru")))
                    },
                    modifier = Modifier.weight(1f).height(60.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = Color.Transparent,
                    border = BorderStroke(.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .7f)),
                ) {
                    Row(
                        Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.Send,
                            null,
                            Modifier.size(17.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                stringResource(R.string.author_blog),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                            )
                            Text(
                                stringResource(R.string.telegram_name),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                Surface(
                    onClick = {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/irenicaa/GlassMate")))
                    },
                    modifier = Modifier.weight(1f).height(60.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = Color.Transparent,
                    border = BorderStroke(.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .7f)),
                ) {
                    Row(
                        Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Default.Code,
                            null,
                            Modifier.size(17.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                stringResource(R.string.project_github),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                            )
                            Text(
                                stringResource(R.string.github_name),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
    diagnostics?.lastError?.let { Text(stringResource(R.string.last_error, it), color = MaterialTheme.colorScheme.error) }
}

@Composable
private fun CollapsibleSettingsCard(
    title: String,
    summary: String,
    icon: ImageVector,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) = Card(shape = RoundedCornerShape(24.dp)) {
    Column(Modifier.fillMaxWidth()) {
        ListItem(
            headlineContent = { Text(title, fontWeight = FontWeight.Bold) },
            supportingContent = { Text(summary) },
            leadingContent = { Icon(icon, null) },
            trailingContent = { Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null) },
            modifier = Modifier.clickable(onClick = onToggle),
        )
        if (expanded) Column(
            Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            content = content,
        )
    }
}

@Composable
private fun DeviceControlRow(icon: ImageVector, @StringRes label: Int, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(14.dp), color = Color.Transparent) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(14.dp))
            Text(stringResource(label), Modifier.weight(1f))
            Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun DiagnosticsDetails(value: pro.irenica.glass.core.ConnectionDiagnostics) {
    val state = when (value.state) {
        ConnectionState.Waiting -> R.string.diagnostics_state_waiting
        ConnectionState.TransportConnected -> R.string.diagnostics_state_transport
        ConnectionState.GlassReady -> R.string.diagnostics_state_ready
        ConnectionState.Disconnected -> R.string.diagnostics_state_disconnected
        ConnectionState.Stopped -> R.string.diagnostics_state_stopped
    }
    val rows = listOf(
        R.string.diagnostics_transport to value.transport.name,
        R.string.diagnostics_state to stringResource(state),
        R.string.diagnostics_remote to value.remote.orEmpty(),
        R.string.diagnostics_saved_remote to value.savedRemote.orEmpty(),
        R.string.diagnostics_last_error to value.lastError.orEmpty(),
    )
    rows.filter { it.second.isNotBlank() }.forEach { (label, text) ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(label), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(text, fontWeight = FontWeight.Medium)
        }
    }
}

private fun generateConnectionPassword(): String {
    val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789"
    val random = SecureRandom()
    return buildString(20) { repeat(20) { append(alphabet[random.nextInt(alphabet.length)]) } }
}
