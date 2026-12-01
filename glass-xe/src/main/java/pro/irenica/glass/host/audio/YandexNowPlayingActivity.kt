package pro.irenica.glass.host.audio

import android.app.Activity
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import com.google.android.glass.widget.CardBuilder
import pro.irenica.glass.host.R
import pro.irenica.glass.shared.audio.AudioStreamStart

class YandexNowPlayingActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        render()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        render()
    }

    private fun render() {
        val track = nowPlaying
        val cover = track?.coverJpeg?.takeIf { it.isNotEmpty() }?.let {
            BitmapFactory.decodeByteArray(it, 0, it.size)
        }
        val card = CardBuilder(
            this,
            if (cover == null) CardBuilder.Layout.TEXT else CardBuilder.Layout.CAPTION,
        ).setText(
            track?.title?.takeIf(String::isNotBlank) ?: getString(R.string.yandex_music_title)
        )
        track?.artist?.takeIf(String::isNotBlank)?.let(card::setFootnote)
        cover?.let(card::addImage)
        setContentView(card.getView())
    }

    companion object {
        @Volatile private var nowPlaying: AudioStreamStart? = null

        @JvmStatic fun update(track: AudioStreamStart?) {
            nowPlaying = track
        }
    }
}
