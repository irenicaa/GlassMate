package pro.irenica.glass.ui.media

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

data class MediaGalleryUiState(
    val selectedItemId: String? = null,
    val deleteCandidateIds: Set<String> = emptySet(),
    val selectionMode: Boolean = false,
    val selectedIds: Set<String> = emptySet(),
    val pendingOpenId: String? = null,
)

class MediaGalleryViewModel : ViewModel() {
    private val mutableState = MutableStateFlow(MediaGalleryUiState())
    val state: StateFlow<MediaGalleryUiState> = mutableState

    fun enterSelectionMode() = update { copy(selectionMode = true) }

    fun leaveSelectionMode() = update { copy(selectionMode = false, selectedIds = emptySet()) }

    fun toggleSelection(id: String) = update {
        copy(selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id)
    }

    fun requestOpen(id: String, availableOnPhone: Boolean) = update {
        if (availableOnPhone) copy(selectedItemId = id) else copy(pendingOpenId = id)
    }

    fun openPendingWhenAvailable(availableIds: Set<String>) = update {
        val pending = pendingOpenId
        if (pending != null && pending in availableIds) {
            copy(selectedItemId = pending, pendingOpenId = null)
        } else this
    }

    fun closeViewer() = update { copy(selectedItemId = null) }

    fun requestDelete(ids: Collection<String>) = update {
        copy(deleteCandidateIds = ids.toSet(), selectionMode = false, selectedIds = emptySet())
    }

    fun closeDeleteDialog() = update { copy(deleteCandidateIds = emptySet()) }

    fun deletionStarted() = update {
        copy(deleteCandidateIds = emptySet(), selectedItemId = null)
    }

    private inline fun update(transform: MediaGalleryUiState.() -> MediaGalleryUiState) {
        mutableState.update(transform)
    }
}
