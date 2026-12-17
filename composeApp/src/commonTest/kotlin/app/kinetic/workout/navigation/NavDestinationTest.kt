package app.kinetic.workout.navigation

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertSame

class NavDestinationTest {
    @Test
    fun `editor destinations retain per-entry identity`() {
        val planEntry = NavDestination.PlanEditor()
        val templateEntry = NavDestination.TemplateEditor()
        val historyEntry = NavDestination.HistoricWorkout("session")

        assertSame(planEntry, planEntry)
        assertSame(templateEntry, templateEntry)
        assertSame(historyEntry, historyEntry)
        assertFalse(planEntry == NavDestination.PlanEditor())
        assertFalse(templateEntry == NavDestination.TemplateEditor())
        assertFalse(historyEntry == NavDestination.HistoricWorkout("session"))
    }
}
