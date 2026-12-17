package app.kinetic.workout.ui.screens.data

import app.kinetic.workout.domain.stats.PlanAdherencePeriod
import app.kinetic.workout.domain.stats.PlanAdherenceReport
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.ui.screens.data.components.formatReportDuration
import app.kinetic.workout.ui.screens.data.components.formatSummaryVolume
import app.kinetic.workout.ui.screens.data.components.monthlyTrendDescription
import app.kinetic.workout.ui.screens.data.components.formatMonthlyAxisTick
import app.kinetic.workout.presentation.data.MonthlyReportMetric
import app.kinetic.workout.presentation.data.MonthlyTrendPoint
import app.kinetic.workout.presentation.data.ReportMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month

class DataScreenTest {
    @Test
    fun `weekly goal progress is bounded without hiding extra workouts`() {
        assertEquals(0f, weeklyGoalProgress(0, 3))
        assertEquals(0.5f, weeklyGoalProgress(2, 4))
        assertEquals(1f, weeklyGoalProgress(3, 3))
        assertEquals(1f, weeklyGoalProgress(5, 3))
        assertEquals(0f, weeklyGoalProgress(-1, 3))
        assertEquals(1f, weeklyGoalProgress(1, 0))
    }

    @Test
    fun `dated weeks include month and year boundaries`() {
        assertEquals("Sep 21–27, 2026", dateRangeLabel(LocalDate(2026, 9, 21), LocalDate(2026, 9, 27)))
        assertEquals("Sep 28 – Oct 4, 2026", dateRangeLabel(LocalDate(2026, 9, 28), LocalDate(2026, 10, 4)))
        assertEquals("Dec 28, 2026 – Jan 3, 2027", dateRangeLabel(LocalDate(2026, 12, 28), LocalDate(2027, 1, 3)))
    }

    @Test
    fun `compact volume keeps large values readable`() {
        assertEquals("999", formatCompactVolume(999.0, WeightUnit.KG))
        assertEquals("1k", formatCompactVolume(999.5, WeightUnit.KG))
        assertEquals("1k", formatCompactVolume(1_000.0, WeightUnit.KG))
        assertEquals("1M", formatCompactVolume(999_999.0, WeightUnit.KG))
        assertEquals("1M", formatCompactVolume(999_950.0, WeightUnit.KG))
        assertEquals("1B", formatCompactVolume(999_950_000.0, WeightUnit.KG))
        assertEquals("1T", formatCompactVolume(999_950_000_000.0, WeightUnit.KG))
        assertEquals("1.2M", formatCompactVolume(1_234_567.0, WeightUnit.KG))
        assertEquals("2.2M", formatCompactVolume(1_000_000.0, WeightUnit.LBS))
        assertEquals("1k", formatCompactVolume(1_000.0 / 2.20462, WeightUnit.LBS))
    }

    @Test
    fun `compact volume handles empty and non finite values`() {
        assertEquals("0", formatCompactVolume(0.0, WeightUnit.KG))
        assertEquals("0", formatCompactVolume(Double.NaN, WeightUnit.KG))
        assertEquals("∞", formatCompactVolume(Double.POSITIVE_INFINITY, WeightUnit.KG))
    }

    @Test
    fun `monthly summary formatters handle rounded unit boundaries and saturated duration`() {
        assertEquals("1M", formatSummaryVolume(999_999.0, WeightUnit.KG))
        assertNotEquals("0min", formatReportDuration(Long.MAX_VALUE))
    }

    @Test
    fun `plan adherence accessibility summary stays concise`() {
        val summary = adherenceContentDescription(
            PlanAdherenceReport(
                period = PlanAdherencePeriod(LocalDate(2025, 1, 1), LocalDate(2025, 1, 31)),
                plannedCompletions = 3,
                skippedOccurrences = 1,
                rescheduledOccurrences = 1,
                manualCompletions = 2,
                plannedOccurrences = 4,
            ),
        )

        assertEquals("Plan adherence: 75 percent, 4 planned, 1 skipped, 1 moved, 2 manual.", summary)
        assertFalse(summary.contains("across"))
        assertFalse(summary.contains("2025"))
    }

    @Test
    fun `monthly chart accessibility keeps full month names counts and units`() {
        val month = ReportMonth(2026, Month.SEPTEMBER)
        val points = listOf(MonthlyTrendPoint(month, "S", 4, 3600, 100.0, 12, true))

        assertEquals("Workouts, monthly trend. September 2026: 4",
            monthlyTrendDescription(points, MonthlyReportMetric.WORKOUTS, WeightUnit.KG))
        assertEquals("Sets, monthly trend. September 2026: 12",
            monthlyTrendDescription(points, MonthlyReportMetric.SETS, WeightUnit.KG))
        assertEquals("Volume, monthly trend. September 2026: 100 KG",
            monthlyTrendDescription(points, MonthlyReportMetric.VOLUME, WeightUnit.KG))
        assertEquals("Volume, monthly trend. September 2026: 220.46 LBS",
            monthlyTrendDescription(points, MonthlyReportMetric.VOLUME, WeightUnit.LBS))
    }

    @Test
    fun `monthly chart distinguishes missing duration from zero`() {
        val month = ReportMonth(2026, Month.SEPTEMBER)
        val point = MonthlyTrendPoint(month, "S", 0, null, 0.0, 0, true)

        assertEquals("Duration, monthly trend. September 2026: —",
            monthlyTrendDescription(listOf(point), MonthlyReportMetric.DURATION, WeightUnit.KG))
        assertEquals("Duration, monthly trend. September 2026: 0min",
            monthlyTrendDescription(listOf(point.copy(durationSeconds = 0)), MonthlyReportMetric.DURATION, WeightUnit.KG))
    }

    @Test
    fun `monthly chart axis labels retain fractional grid values`() {
        assertEquals("2.5", formatMonthlyAxisTick(2.5, MonthlyReportMetric.WORKOUTS))
        assertEquals("0.5h", formatMonthlyAxisTick(0.5, MonthlyReportMetric.DURATION))
        assertEquals("2.5k", formatMonthlyAxisTick(2500.0, MonthlyReportMetric.VOLUME))
        assertEquals("10", formatMonthlyAxisTick(10.0, MonthlyReportMetric.SETS))
    }
}
