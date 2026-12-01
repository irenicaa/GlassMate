package pro.irenica.glass.ui.media

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Test

class MediaViewerTest {
    @Test
    fun `pan is locked at original scale`() {
        assertEquals(Offset.Zero, constrainedPan(Offset(40f, -30f), IntSize(200, 100), 1f))
    }

    @Test
    fun `pan is clamped to zoomed viewport bounds`() {
        assertEquals(
            Offset(100f, -50f),
            constrainedPan(Offset(500f, -500f), IntSize(200, 100), 2f),
        )
    }

    @Test
    fun `pan inside bounds is preserved`() {
        val pan = Offset(24f, -12f)
        assertEquals(pan, constrainedPan(pan, IntSize(200, 100), 3f))
    }
}
