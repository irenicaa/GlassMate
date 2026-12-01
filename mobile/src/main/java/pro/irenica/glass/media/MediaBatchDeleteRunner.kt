package pro.irenica.glass.media

import pro.irenica.glass.shared.media.sync.MediaItemData

enum class MediaDeleteTarget { Glass, Phone, Everywhere }

data class MediaDeleteAttempt(val success: Boolean, val detail: String? = null)

data class MediaDeleteSummary(
    val requested: Int,
    val glassDeleted: Int,
    val phoneDeleted: Int,
    val failures: List<String>,
) {
    val successful: Boolean get() = failures.isEmpty()
}

class MediaBatchDeleteRunner {
    suspend fun run(
        items: List<MediaItemData>,
        target: MediaDeleteTarget,
        onProgress: (completed: Int, total: Int, item: MediaItemData) -> Unit,
        deleteGlass: suspend (MediaItemData) -> MediaDeleteAttempt,
        deletePhone: suspend (MediaItemData) -> MediaDeleteAttempt,
    ): MediaDeleteSummary {
        var glassDeleted = 0
        var phoneDeleted = 0
        val failures = mutableListOf<String>()
        items.forEachIndexed { index, item ->
            if (target != MediaDeleteTarget.Phone) {
                val result = deleteGlass(item)
                if (result.success) glassDeleted++
                else failures += failure(item, "Glass", result.detail)
            }
            if (target != MediaDeleteTarget.Glass) {
                val result = deletePhone(item)
                if (result.success) phoneDeleted++
                else failures += failure(item, "phone", result.detail)
            }
            onProgress(index + 1, items.size, item)
        }
        return MediaDeleteSummary(items.size, glassDeleted, phoneDeleted, failures)
    }

    private fun failure(item: MediaItemData, destination: String, detail: String?): String =
        "${item.name} ($destination): ${detail.orEmpty()}".trimEnd()
}
