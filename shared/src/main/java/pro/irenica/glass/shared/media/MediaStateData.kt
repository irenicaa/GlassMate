package pro.irenica.glass.shared.media

import pro.irenica.glass.shared.BinaryData
import java.io.Serializable

class MediaStateData @JvmOverloads constructor(
    val playbackState: PlaybackStateValue = PlaybackStateValue.None,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val artwork: BinaryData? = null,
    val sourceApp: String? = null,
    val sourcePackage: String? = null,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val actionsMask: Long = 0,
    val lastUpdatedMs: Long = 0,
) : Serializable {
    enum class PlaybackStateValue { None, Playing, Paused, Stopped, Buffering }

    val isPlaying: Boolean
        get() = playbackState === PlaybackStateValue.Playing

    val progress: Float
        get() {
            if (durationMs <= 0) return 0f
            return (positionMs.toDouble() / durationMs.toDouble()).coerceIn(0.0, 1.0).toFloat()
        }
}
