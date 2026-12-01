package pro.irenica.glass.shared.media.sync

import java.io.Serializable

class MediaDeleteRequest(@JvmField val id: String) : Serializable
class MediaDownloadRequest(@JvmField val id: String) : Serializable
class MediaListRequest(@JvmField val requestedAt: Long) : Serializable

class MediaItemData @JvmOverloads constructor(
    @JvmField val id: String,
    @JvmField val name: String,
    @JvmField val mimeType: String,
    @JvmField val size: Long,
    @JvmField val modifiedAt: Long,
    @JvmField val thumbnailJpeg: ByteArray? = null
) : Serializable

class MediaListResponse(items: Array<MediaItemData>?, @JvmField val error: String?) : Serializable {
    @JvmField val items: Array<MediaItemData> = items ?: emptyArray()
}

class MediaDownloadReady(
    @JvmField val id: String,
    @JvmField val url: String?,
    @JvmField val size: Long,
    @JvmField val sha256: String?,
    @JvmField val error: String?
) : Serializable

class MediaOperationResult(
    @JvmField val id: String,
    @JvmField val success: Boolean,
    message: String?
) : Serializable {
    @JvmField val message: String = message.orEmpty()
}

object MediaSyncAPI { const val ID = "media_sync" }
