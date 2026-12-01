package pro.irenica.glass.extensions.media

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.*
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import pro.irenica.glass.core.GlassService
import pro.irenica.glass.extensions.notifications.NotificationService
import pro.irenica.glass.shared.BinaryData
import pro.irenica.glass.shared.media.MediaAPI
import pro.irenica.glass.shared.media.MediaCommandData
import pro.irenica.glass.shared.media.MediaStateData
import pro.irenica.glass.shared.rpc.RPCMessage
import pro.irenica.glass.utility.InstalledAppCatalog
import pro.irenica.glass.utility.toJpegBinaryData
import kotlin.math.roundToInt

class PhoneMediaBridge(private val service: GlassService, private val observe: (MediaStateData) -> Unit) {
    private val sessions = service.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
    private val listener = ComponentName(service, NotificationService::class.java)
    private val appCatalog = InstalledAppCatalog(service)
    private val main = Handler(Looper.getMainLooper())
    private var running = false
    private var controller: MediaController? = null
    private var lastSignature: Signature? = null
    private var lastSentAt = 0L

    private val sessionsChanged = MediaSessionManager.OnActiveSessionsChangedListener { select(it.orEmpty()) }
    private val callback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = publish()
        override fun onMetadataChanged(metadata: MediaMetadata?) = publish()
        override fun onSessionDestroyed() { select(activeSessions()); publish(true) }
    }

    fun start() {
        if (running) return
        running = true
        try {
            sessions.addOnActiveSessionsChangedListener(sessionsChanged, listener)
            select(activeSessions())
            publish(true)
        } catch (_: SecurityException) { publishEmpty() }
    }

    fun stop() {
        if (!running) return
        running = false
        main.removeCallbacksAndMessages(null)
        runCatching { sessions.removeOnActiveSessionsChangedListener(sessionsChanged) }
        controller?.unregisterCallback(callback)
        controller = null
        publishEmpty()
    }

    fun execute(request: MediaCommandData) {
        val active = controller ?: return
        val controls = active.transportControls
        when (request.command) {
            MediaCommandData.Command.Play -> controls.play()
            MediaCommandData.Command.Pause -> controls.pause()
            MediaCommandData.Command.Next -> controls.skipToNext()
            MediaCommandData.Command.Previous -> controls.skipToPrevious()
            MediaCommandData.Command.SeekTo -> controls.seekTo(request.seekToMs)
            MediaCommandData.Command.TogglePlayPause -> if (active.isPlaying()) controls.pause() else controls.play()
        }
        publish(true)
        main.postDelayed({ publish(true) }, 250)
        main.postDelayed({ publish(true) }, 900)
    }

    private fun select(available: List<MediaController>) {
        val next = available.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: available.firstOrNull { it.playbackState?.state == PlaybackState.STATE_BUFFERING }
            ?: available.firstOrNull()
        if (next?.sessionToken == controller?.sessionToken) return
        controller?.unregisterCallback(callback)
        controller = next
        next?.registerCallback(callback)
        publish(true)
    }

    private fun publish(force: Boolean = false) {
        val state = controller.toWireState()
        val signature = Signature.from(state)
        val now = SystemClock.elapsedRealtime()
        if (!force && signature == lastSignature && now - lastSentAt < 1_000) return
        lastSignature = signature
        lastSentAt = now
        deliver(state)
    }

    private fun publishEmpty() {
        lastSignature = null
        deliver(MediaStateData(lastUpdatedMs = System.currentTimeMillis()))
    }

    private fun deliver(state: MediaStateData) {
        observe(state)
        service.send(RPCMessage(MediaAPI.ID, state))
    }

    private fun MediaController?.toWireState(): MediaStateData {
        this ?: return MediaStateData(lastUpdatedMs = System.currentTimeMillis())
        val play = playbackState
        val meta = metadata
        return MediaStateData(
            playbackState = play?.state.toWirePlayback(),
            title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE),
            artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST),
            album = meta?.getString(MediaMetadata.METADATA_KEY_ALBUM),
            artwork = meta?.squareArtwork(),
            sourceApp = appCatalog.find(packageName).displayName,
            sourcePackage = packageName,
            positionMs = play?.position ?: 0,
            durationMs = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0,
            actionsMask = play?.actions ?: 0,
            lastUpdatedMs = System.currentTimeMillis(),
        )
    }

    private fun Int?.toWirePlayback() = when (this) {
        PlaybackState.STATE_PLAYING -> MediaStateData.PlaybackStateValue.Playing
        PlaybackState.STATE_PAUSED -> MediaStateData.PlaybackStateValue.Paused
        PlaybackState.STATE_STOPPED -> MediaStateData.PlaybackStateValue.Stopped
        PlaybackState.STATE_BUFFERING, PlaybackState.STATE_CONNECTING,
        PlaybackState.STATE_FAST_FORWARDING, PlaybackState.STATE_REWINDING,
        PlaybackState.STATE_SKIPPING_TO_NEXT, PlaybackState.STATE_SKIPPING_TO_PREVIOUS,
        PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM -> MediaStateData.PlaybackStateValue.Buffering
        else -> MediaStateData.PlaybackStateValue.None
    }

    private fun MediaController.isPlaying() = playbackState?.state == PlaybackState.STATE_PLAYING ||
        playbackState?.state == PlaybackState.STATE_BUFFERING

    private fun MediaMetadata.squareArtwork(): BinaryData? {
        val original = getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON) ?: return null
        if (original.width <= 0 || original.height <= 0) return null
        var scaled: Bitmap? = null
        var square: Bitmap? = null
        return try {
            val scale = maxOf(ART_SIZE.toFloat() / original.width, ART_SIZE.toFloat() / original.height)
            val width = (original.width * scale).roundToInt().coerceAtLeast(ART_SIZE)
            val height = (original.height * scale).roundToInt().coerceAtLeast(ART_SIZE)
            scaled = if (width == original.width && height == original.height) original else Bitmap.createScaledBitmap(original, width, height, true)
            square = Bitmap.createBitmap(scaled, (width - ART_SIZE) / 2, (height - ART_SIZE) / 2, ART_SIZE, ART_SIZE)
            square.toJpegBinaryData(92)
        } catch (_: Throwable) { null } finally {
            if (square != null && square !== scaled && !square.isRecycled) square.recycle()
            if (scaled != null && scaled !== original && !scaled.isRecycled) scaled.recycle()
        }
    }

    private fun activeSessions(): List<MediaController> = try { sessions.getActiveSessions(listener) }
        catch (_: SecurityException) { emptyList() }

    private data class Signature(val state: MediaStateData.PlaybackStateValue, val title: String?, val artist: String?, val source: String?, val second: Long, val duration: Long, val art: Int) {
        companion object { fun from(value: MediaStateData) = Signature(value.playbackState, value.title, value.artist, value.sourcePackage, value.positionMs / 1000, value.durationMs, value.artwork?.bytes?.contentHashCode() ?: 0) }
    }

    private companion object { const val ART_SIZE = 360 }
}
