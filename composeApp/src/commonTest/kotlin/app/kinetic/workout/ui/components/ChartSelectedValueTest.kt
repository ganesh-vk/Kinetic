package app.kinetic.workout.ui.components

import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.presentation.data.MonthlyReportMetric
import app.kinetic.workout.presentation.data.MonthlyTrendPoint
import app.kinetic.workout.presentation.data.ReportMonth
import app.kinetic.workout.ui.screens.data.components.monthlyPointReadout
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlin.test.Test
import kotlin.test.assertEquals

class ChartSelectedValueTest {
    @Test
    fun `dates keep an explicit year and natural month label`() {
        assertEquals("Oct 5, 2026", chartReadoutDate(LocalDate(2026, 10, 5)))
        assertEquals("Jan 1, 2027", chartReadoutDate(LocalDate(2027, 1, 1)))
        assertEquals("Dec 31, 2026", chartReadoutDate(LocalDate(2026, 12, 31)))
    }

    @Test
    fun `announcement includes context value and optional unit`() {
        assertEquals("Oct 5, 2026: 82.5 kg", ChartValue("Oct 5, 2026", "82.5", "kg").description)
        assertEquals("October 2026: —", ChartValue("October 2026", "—").description)
    }

    @Test
    fun `monthly readouts separate counts and converted volume from units`() {
        val point = MonthlyTrendPoint(ReportMonth(2026, Month.OCTOBER), "O", 5, 3600, 100.0, 10, true)
        assertEquals(ChartValue("October 2026", "5", "workouts"),
            monthlyPointReadout(point, MonthlyReportMetric.WORKOUTS, WeightUnit.KG))
        assertEquals(ChartValue("October 2026", "10", "sets"),
            monthlyPointReadout(point, MonthlyReportMetric.SETS, WeightUnit.KG))
        assertEquals(ChartValue("October 2026", "100", "KG"),
            monthlyPointReadout(point, MonthlyReportMetric.VOLUME, WeightUnit.KG))
        assertEquals(ChartValue("October 2026", "220.46", "LBS"),
            monthlyPointReadout(point, MonthlyReportMetric.VOLUME, WeightUnit.LBS))
    }

    @Test
    fun `duration readouts preserve rounding and missing versus zero`() {
        val point = MonthlyTrendPoint(ReportMonth(2026, Month.OCTOBER), "O", 0, null, 0.0, 0, true)
        assertEquals("—", monthlyPointReadout(point, MonthlyReportMetric.DURATION, WeightUnit.KG).value)
        assertEquals("0min", monthlyPointReadout(point.copy(durationSeconds = 0),
            MonthlyReportMetric.DURATION, WeightUnit.KG).value)
        assertEquals("1h 30min", monthlyPointReadout(point.copy(durationSeconds = 5400),
            MonthlyReportMetric.DURATION, WeightUnit.KG).value)
    }
}
