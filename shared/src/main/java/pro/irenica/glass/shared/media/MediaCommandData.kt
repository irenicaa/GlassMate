package pro.irenica.glass.shared.media

import java.io.Serializable

class MediaCommandData @JvmOverloads constructor(
    val command: Command,
    val seekToMs: Long = NO_POSITION,
) : Serializable {
    enum class Command { Play, Pause, TogglePlayPause, Next, Previous, SeekTo }

    val requiresPosition: Boolean
        get() = command === Command.SeekTo

    companion object {
        private const val NO_POSITION = 0L
    }
}
