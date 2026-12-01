package pro.irenica.glass.host.media

import android.app.PendingIntent
import android.content.Intent
import android.graphics.BitmapFactory
import android.widget.RemoteViews
import com.google.android.glass.timeline.LiveCard
import pro.irenica.glass.host.HostService
import pro.irenica.glass.host.R
import pro.irenica.glass.platform.media.MediaController
import pro.irenica.glass.shared.media.MediaStateData

class MediaCardController(private val host: HostService) {
    private var card: LiveCard? = null

    fun onServiceConnected() {
        MediaController.instance.onServiceConnected()
        remove()
    }

    fun onMediaStateUpdate(state: MediaStateData) {
        if (state.playbackState === MediaStateData.PlaybackStateValue.None) {
            remove(); return
        }
        val liveCard = card ?: LiveCard(host, CARD_ID).also { card = it }
        liveCard.setViews(state.toRemoteViews())
        liveCard.setAction(openPlayerIntent())
        if (!liveCard.isPublished) liveCard.publish(LiveCard.PublishMode.REVEAL)
    }

    fun remove() {
        card?.let { if (it.isPublished) it.unpublish() }
        card = null
    }

    private fun openPlayerIntent(): PendingIntent = PendingIntent.getActivity(
        host,
        PLAYER_REQUEST,
        Intent(host, MediaPlaybackActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
        0,
    )

    private fun MediaStateData.toRemoteViews(): RemoteViews {
        val source = sourceApp ?: sourcePackage.orEmpty()
        return RemoteViews(host.packageName, R.layout.layout_media_card).apply {
            setTextViewText(R.id.media_app, source)
            setTextViewText(R.id.media_title, title ?: source.ifBlank { host.getString(R.string.media_no_playback) })
            setTextViewText(R.id.media_artist, artist ?: source)
            setTextViewText(R.id.media_state, playbackLabel())
            setTextViewText(R.id.media_footer, source)
            val rawArtwork = artwork?.bytes
            val bitmap = rawArtwork?.takeIf(ByteArray::isNotEmpty)?.let {
                BitmapFactory.decodeByteArray(it, 0, it.size)
            }
            if (bitmap == null) setImageViewResource(R.id.media_artwork, R.drawable.ic_music_50)
            else setImageViewBitmap(R.id.media_artwork, bitmap)
        }
    }

    private fun MediaStateData.playbackLabel(): String = host.getString(when (playbackState) {
        MediaStateData.PlaybackStateValue.Playing -> R.string.media_state_playing
        MediaStateData.PlaybackStateValue.Paused -> R.string.media_state_paused
        MediaStateData.PlaybackStateValue.Buffering -> R.string.media_state_buffering
        MediaStateData.PlaybackStateValue.Stopped -> R.string.media_state_stopped
        MediaStateData.PlaybackStateValue.None -> R.string.media_state_none
    })

    private companion object {
        const val CARD_ID = "glassmate.media"
        const val PLAYER_REQUEST = 4107
    }
}
