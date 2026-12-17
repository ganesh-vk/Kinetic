package app.kinetic.workout.ui.components

import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.assertFalse

class WorkoutRedesignTest {
    @Test
    fun criticalSetControlsKeepMinimumTouchWidths() {
        assertTrue(SetTableLayout.SetWidth.value >= 48f)
        assertTrue(SetTableLayout.CompleteWidth.value >= 48f)
    }

    @Test
    fun normalTableKeepsNumericColumnsAtLeast48Dp() {
        val flexibleWidth = flexibleWidth(360f, columnCount = 5)
        val totalWeight = SetTableLayout.PreviousWeight + SetTableLayout.WeightWeight + SetTableLayout.RepsWeight
        assertTrue(flexibleWidth * SetTableLayout.WeightWeight / totalWeight >= 48f)
        assertTrue(flexibleWidth * SetTableLayout.RepsWeight / totalWeight >= 48f)
    }

    @Test
    fun advancedTableKeepsTrackingAndNumericColumnsAtLeast48Dp() {
        val flexibleWidth = flexibleWidth(480f, columnCount = 6)
        val totalWeight = SetTableLayout.PreviousWeight + SetTableLayout.WeightWeight +
            SetTableLayout.RepsWeight + SetTableLayout.TrackingWeight
        assertTrue(flexibleWidth * SetTableLayout.WeightWeight / totalWeight >= 48f)
        assertTrue(flexibleWidth * SetTableLayout.RepsWeight / totalWeight >= 48f)
        assertTrue(flexibleWidth * SetTableLayout.TrackingWeight / totalWeight >= 48f)
    }

    @Test
    fun narrowAdvancedTableFitsAllColumnsWithLoadDigits() {
        val flexibleWidth = flexibleWidth(288f, columnCount = 6)
        val totalWeight = SetTableLayout.PreviousWeight + SetTableLayout.WeightWeight +
            SetTableLayout.RepsWeight + SetTableLayout.TrackingWeight
        // 36 dp holds "102.5" in the 14 sp tabular field font.
        assertTrue(flexibleWidth * SetTableLayout.WeightWeight / totalWeight >= 36f)
        assertFalse(useStackedSetLayout(288f, 1f, true))
    }

    private fun flexibleWidth(tableWidth: Float, columnCount: Int): Float = tableWidth -
        SetTableLayout.HorizontalPadding.value * 2 -
        SetTableLayout.ColumnSpacing.value * (columnCount - 1) -
        SetTableLayout.SetWidth.value - SetTableLayout.CompleteWidth.value
}
