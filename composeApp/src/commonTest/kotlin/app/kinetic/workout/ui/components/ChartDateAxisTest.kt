package app.kinetic.workout.ui.components

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate

class ChartDateAxisTest {
    @Test
    fun `session ticks follow elapsed time and retain year context`() {
        val dates = listOf(
            LocalDate(2025, 12, 30),
            LocalDate(2026, 1, 1),
            LocalDate(2026, 1, 1),
            LocalDate(2026, 4, 30),
        )

        val ticks = sessionDateTicks(dates, maxTicks = 3)

        assertEquals(listOf(0, 3), ticks.map { it.index })
        assertEquals(listOf("30 Dec 25", "30 Apr 26"), ticks.map { it.label })
        assertTrue(ticks.zipWithNext().all { (left, right) -> right.fraction - left.fraction >= 1f / 3f })
    }

    @Test
    fun `same-day sessions share one centered date tick and x position`() {
        val dates = List(4) { LocalDate(2026, 8, 10) }

        assertEquals(listOf(0.5f, 0.5f, 0.5f, 0.5f), dateFractions(dates))
        assertEquals(
            listOf(ChartDateTick(3, 0.5f, "10 Aug 26")),
            sessionDateTicks(dates, maxTicks = 4),
        )
    }

    @Test
    fun `weekly ticks align to sparse month transitions across years`() {
        val dates = generateSequence(LocalDate(2025, 10, 6)) { date ->
            kotlinx.datetime.LocalDate.fromEpochDays(date.toEpochDays() + 7)
        }.take(40).toList()

        val ticks = weeklyDateTicks(dates, maxTicks = 5)

        assertEquals(5, ticks.size)
        assertEquals(0, ticks.first().index)
        assertEquals(dates.lastIndex, ticks.last().index)
        assertEquals("Oct 25", ticks.first().label)
        assertTrue(ticks.any { it.label.endsWith("26") })
        assertTrue(ticks.zipWithNext().all { (left, right) -> left.index < right.index })
    }

    @Test
    fun `short weekly range still has meaningful endpoints`() {
        val dates = listOf(
            LocalDate(2026, 7, 6),
            LocalDate(2026, 7, 13),
            LocalDate(2026, 7, 20),
            LocalDate(2026, 7, 27),
        )

        assertEquals(listOf("Jul 26", "27 Jul"), weeklyDateTicks(dates, maxTicks = 5).map { it.label })
    }
}
