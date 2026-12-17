package app.kinetic.workout.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ChartPointSelectionTest {
    @Test
    fun `nearest uses both axes for sessions on the same date`() {
        val points = listOf(Offset(50f, 10f), Offset(50f, 80f))
        assertEquals(1, nearestChartPoint(Offset(51f, 78f), points, 24f))
        assertNull(nearestChartPoint(Offset(50f, 45f), points, 24f))
    }

    @Test
    fun `tolerance includes boundary but excludes remote taps and empty data`() {
        assertEquals(0, nearestChartPoint(Offset(24f, 0f), listOf(Offset.Zero), 24f))
        assertNull(nearestChartPoint(Offset(24.1f, 0f), listOf(Offset.Zero), 24f))
        assertNull(nearestChartPoint(Offset.Zero, emptyList(), 24f))
    }

    @Test
    fun `single point is centered with matching drawing insets`() {
        val points = lineChartCoordinates(listOf(10.0), listOf(0.5f), Size(100f, 160f),
            8f, 8f, 8f, 0.0, 10.0)
        assertEquals(listOf(Offset(50f, 8f)), points)
        assertEquals(0, nearestChartPoint(Offset(50f, 10f), points, 24f))
        assertNull(nearestChartPoint(Offset(8f, 8f), points, 24f))
    }

    @Test
    fun `changed values and width update hit coordinates`() {
        val fractions = listOf(0f, 1f)
        val old = lineChartCoordinates(listOf(10.0, 20.0), fractions, Size(288f, 160f),
            8f, 8f, 8f, 0.0, 20.0)
        val updated = lineChartCoordinates(listOf(20.0, 10.0), fractions, Size(200f, 160f),
            8f, 8f, 8f, 0.0, 20.0)
        assertEquals(Offset(280f, 8f), old.last())
        assertEquals(Offset(192f, 80f), updated.last())
        assertNull(nearestChartPoint(old.last(), updated, 24f))
        assertEquals(1, nearestChartPoint(updated.last(), updated, 24f))
    }
}
