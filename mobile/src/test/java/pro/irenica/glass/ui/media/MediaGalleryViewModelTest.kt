package pro.irenica.glass.ui.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaGalleryViewModelTest {
    @Test fun selectionModeClearsSelectionWhenClosed() {
        val model = MediaGalleryViewModel()
        model.enterSelectionMode()
        model.toggleSelection("one")
        model.toggleSelection("two")
        assertEquals(setOf("one", "two"), model.state.value.selectedIds)
        model.leaveSelectionMode()
        assertFalse(model.state.value.selectionMode)
        assertTrue(model.state.value.selectedIds.isEmpty())
    }

    @Test fun pendingItemOpensOnlyAfterPhoneCopyAppears() {
        val model = MediaGalleryViewModel()
        model.requestOpen("one", availableOnPhone = false)
        model.openPendingWhenAvailable(setOf("two"))
        assertNull(model.state.value.selectedItemId)
        model.openPendingWhenAvailable(setOf("one", "two"))
        assertEquals("one", model.state.value.selectedItemId)
        assertNull(model.state.value.pendingOpenId)
    }

    @Test fun deleteRequestLeavesSelectionModeAndPreservesCandidates() {
        val model = MediaGalleryViewModel()
        model.enterSelectionMode()
        model.toggleSelection("one")
        model.requestDelete(model.state.value.selectedIds)
        assertFalse(model.state.value.selectionMode)
        assertTrue(model.state.value.selectedIds.isEmpty())
        assertEquals(setOf("one"), model.state.value.deleteCandidateIds)
    }
}
