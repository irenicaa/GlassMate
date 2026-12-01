package pro.irenica.glass.media

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pro.irenica.glass.shared.media.sync.MediaItemData

class MediaBatchDeleteRunnerTest {
    private val items = listOf(
        MediaItemData("1", "one.jpg", "image/jpeg", 10, 1),
        MediaItemData("2", "two.jpg", "image/jpeg", 20, 2),
    )

    @Test fun everywhereRunsBothDestinationsSequentially() = runBlocking {
        val calls = mutableListOf<String>()
        val progress = mutableListOf<Int>()
        val summary = MediaBatchDeleteRunner().run(
            items, MediaDeleteTarget.Everywhere,
            onProgress = { completed, _, _ -> progress += completed },
            deleteGlass = { calls += "glass:${it.id}"; MediaDeleteAttempt(true) },
            deletePhone = { calls += "phone:${it.id}"; MediaDeleteAttempt(true) },
        )
        assertEquals(listOf("glass:1", "phone:1", "glass:2", "phone:2"), calls)
        assertEquals(listOf(1, 2), progress)
        assertEquals(2, summary.glassDeleted)
        assertEquals(2, summary.phoneDeleted)
        assertTrue(summary.successful)
    }

    @Test fun targetLimitsDestination() = runBlocking {
        var glassCalls = 0
        var phoneCalls = 0
        MediaBatchDeleteRunner().run(
            items, MediaDeleteTarget.Phone, { _, _, _ -> },
            deleteGlass = { glassCalls++; MediaDeleteAttempt(true) },
            deletePhone = { phoneCalls++; MediaDeleteAttempt(true) },
        )
        assertEquals(0, glassCalls)
        assertEquals(2, phoneCalls)
    }

    @Test fun failuresDoNotStopRemainingItems() = runBlocking {
        val summary = MediaBatchDeleteRunner().run(
            items, MediaDeleteTarget.Glass, { _, _, _ -> },
            deleteGlass = { MediaDeleteAttempt(it.id != "1", "denied") },
            deletePhone = { MediaDeleteAttempt(true) },
        )
        assertEquals(1, summary.glassDeleted)
        assertEquals(1, summary.failures.size)
        assertTrue(summary.failures.single().contains("one.jpg"))
        assertFalse(summary.successful)
    }
}
