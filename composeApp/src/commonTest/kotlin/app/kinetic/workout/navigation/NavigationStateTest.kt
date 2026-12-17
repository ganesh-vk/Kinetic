package app.kinetic.workout.navigation

import app.kinetic.workout.ui.components.BottomNavScreen
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

class NavigationStateTest {
    @Test
    fun completionReplacesActiveEntryAndBackDoesNotReopenIt() {
        val state = NavigationState()
        state.switchTab(BottomNavScreen.WORKOUT)
        state.navigateTo(NavDestination.ActiveWorkout)
        state.replaceWith(NavDestination.WorkoutSummary("completed"))
        assertTrue(state.goBack())
        assertSame(NavDestination.Workout, state.currentScreen)
        assertFalse(state.canGoBack)
    }

    @Test
    fun routeRoundTripRetainsIndependentTabsAndTemplateAttachment() {
        val state = NavigationState()
        state.navigateTo(NavDestination.HistoricWorkout("history"))
        state.switchTab(BottomNavScreen.WORKOUT)
        state.navigateTo(NavDestination.PlanEditor("plan"))
        state.navigateTo(NavDestination.TemplateEditor(attachToDay = 3))
        val restored = NavigationState.restore(state.save())
        val template = assertIs<NavDestination.TemplateEditor>(restored.currentScreen)
        assertEquals(3, template.attachToDay)
        assertEquals("plan", restored.parentPlan(template)?.planId)
        restored.switchTab(BottomNavScreen.HOME)
        assertEquals("history", assertIs<NavDestination.HistoricWorkout>(restored.currentScreen).sessionId)
    }

    @Test
    fun repeatedEditorsKeepDistinctIdentityAndRootPrunesOnlySelectedTab() {
        val state = NavigationState()
        state.navigateTo(NavDestination.HistoricWorkout("same"))
        state.navigateTo(NavDestination.HistoricWorkout("same"))
        val restored = NavigationState.restore(state.save())
        val top = restored.currentScreen
        restored.goBack()
        assertNotSame(top, restored.currentScreen)
        restored.switchTab(BottomNavScreen.DATA)
        restored.navigateTo(NavDestination.MonthlyReport)
        restored.returnToTabRoot()
        restored.switchTab(BottomNavScreen.HOME)
        assertIs<NavDestination.HistoricWorkout>(restored.currentScreen)
    }

    @Test
    fun malformedSavedStateFallsBackToHome() {
        assertSame(NavDestination.Home, NavigationState.restore("invalid").currentScreen)
    }

    @Test
    fun templateExerciseReorderDestinationRoundTripsAcrossSaveAndRestore() {
        val state = NavigationState()
        state.switchTab(BottomNavScreen.WORKOUT)
        state.navigateTo(NavDestination.TemplateEditor("tpl-1"))
        state.navigateTo(NavDestination.TemplateExerciseReorder("tpl-1"))
        val restored = NavigationState.restore(state.save())
        val reorder = assertIs<NavDestination.TemplateExerciseReorder>(restored.currentScreen)
        assertEquals("tpl-1", reorder.templateId)
        assertTrue(restored.goBack())
        val editor = assertIs<NavDestination.TemplateEditor>(restored.currentScreen)
        assertEquals("tpl-1", editor.templateId)
    }
}
