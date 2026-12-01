package pro.irenica.glass.shared.audio

import java.io.Serializable

class AudioPlaybackCommand @JvmOverloads constructor(
    @JvmField val action: Action,
    @JvmField val volumePercent: Int = -1
) : Serializable {
    enum class Action { Pause, Resume, Stop, SetVolume, Next, Previous }
}

class AudioStreamStart @JvmOverloads constructor(
    @JvmField var transferId: String = "",
    @JvmField var title: String = "",
    @JvmField var artist: String = "",
    @JvmField var url: String = "",
    @JvmField var coverJpeg: ByteArray? = null,
    @JvmField var queued: Boolean = false
) : Serializable

class AudioTransferStart @JvmOverloads constructor(
    @JvmField var transferId: String = "",
    @JvmField var title: String = "",
    @JvmField var artist: String = "",
    @JvmField var fileExtension: String = "",
    @JvmField var totalBytes: Long = 0,
    @JvmField var sha256: String = ""
) : Serializable

class AudioTransferChunk @JvmOverloads constructor(
    @JvmField var transferId: String = "",
    @JvmField var sequence: Int = 0,
    @JvmField var data: ByteArray = byteArrayOf()
) : Serializable

class AudioTransferEnd @JvmOverloads constructor(
    @JvmField var transferId: String = "",
    @JvmField var chunkCount: Int = 0
) : Serializable

class AudioTransferResult @JvmOverloads constructor(
    @JvmField var transferId: String = "",
    @JvmField var success: Boolean = false,
    message: String? = ""
) : Serializable {
    @JvmField var message: String = message.orEmpty()
}

object AudioTransferAPI {
    const val ID = "YandexAudio"
}
