@file:Suppress("WrongConstant")

package pro.irenica.glass.host.media

import android.app.Activity
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.os.Bundle
import android.view.MotionEvent
import android.widget.ImageView
import android.widget.TextView
import com.google.android.glass.media.Sounds
import com.google.android.glass.touchpad.Gesture
import com.google.android.glass.touchpad.GestureDetector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import pro.irenica.glass.host.R
import pro.irenica.glass.platform.media.MediaController
import pro.irenica.glass.shared.media.MediaCommandData
import pro.irenica.glass.shared.media.MediaStateData

class MediaPlaybackActivity : Activity() {
    private val uiScope = CoroutineScope(Job() + Dispatchers.Main)
    private lateinit var gestures: GestureDetector
    private lateinit var sounds: AudioManager

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setContentView(R.layout.layout_media_card)
        sounds = getSystemService(AUDIO_SERVICE) as AudioManager
        gestures = GestureDetector(this).setBaseListener(::onGesture)

        val initial = MediaController.instance.getState().value
        if (initial == null || !initial.isAvailable()) { finish(); return }
        render(initial)
        uiScope.launch {
            MediaController.instance.getState().collect { media ->
                if (media == null || !media.isAvailable()) finish() else render(media)
            }
        }
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean =
        gestures.onMotionEvent(event) || super.onGenericMotionEvent(event)

    private fun onGesture(gesture: Gesture): Boolean = when (gesture) {
        Gesture.TAP -> issue(MediaCommandData.Command.TogglePlayPause, Sounds.TAP)
        Gesture.SWIPE_LEFT -> issue(MediaCommandData.Command.Next, Sounds.SELECTED)
        Gesture.SWIPE_RIGHT -> issue(MediaCommandData.Command.Previous, Sounds.DISMISSED)
        Gesture.SWIPE_DOWN -> { finish(); true }
        else -> false
    }

    private fun issue(command: MediaCommandData.Command, sound: Int): Boolean {
        MediaController.instance.sendCommand(MediaCommandData(command))
        sounds.playSoundEffect(sound)
        return true
    }

    private fun render(state: MediaStateData) {
        val source = state.sourceApp ?: state.sourcePackage.orEmpty()
        findViewById<TextView>(R.id.media_app).text = source
        findViewById<TextView>(R.id.media_title).text = state.title ?: getString(R.string.media_no_playback)
        findViewById<TextView>(R.id.media_artist).text = state.artist ?: source
        findViewById<TextView>(R.id.media_state).text = state.stateLabel()
        findViewById<TextView>(R.id.media_footer).text = getString(R.string.media_center_hint)

        val artwork = state.artwork?.bytes
        val bitmap = artwork?.takeIf(ByteArray::isNotEmpty)?.let {
            BitmapFactory.decodeByteArray(it, 0, it.size)
        }
        findViewById<ImageView>(R.id.media_artwork).apply {
            if (bitmap == null) setImageResource(R.drawable.ic_music_50) else setImageBitmap(bitmap)
        }
    }

    private fun MediaStateData.stateLabel(): String = getString(when (playbackState) {
        MediaStateData.PlaybackStateValue.Playing -> R.string.media_state_playing
        MediaStateData.PlaybackStateValue.Paused -> R.string.media_state_paused
        MediaStateData.PlaybackStateValue.Buffering -> R.string.media_state_buffering
        MediaStateData.PlaybackStateValue.Stopped -> R.string.media_state_stopped
        MediaStateData.PlaybackStateValue.None -> R.string.media_state_none
    })

    private fun MediaStateData.isAvailable(): Boolean =
        playbackState !== MediaStateData.PlaybackStateValue.None

    override fun onDestroy() {
        uiScope.cancel()
        super.onDestroy()
    }
}
