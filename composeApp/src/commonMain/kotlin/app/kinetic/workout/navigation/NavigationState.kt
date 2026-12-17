package app.kinetic.workout.navigation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.kinetic.workout.ui.components.BottomNavScreen
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal const val NAVIGATION_STATE_KEY = "kinetic-navigation"

/** Route arguments are saved; repository data is reloaded after process recreation. */
internal class NavigationState {
    private var stacks by mutableStateOf(BottomNavScreen.entries.associateWith { listOf(Entry(it.ordinal.toLong(), root(it))) })
    private var nextKey = BottomNavScreen.entries.size.toLong()
    var currentTab by mutableStateOf(BottomNavScreen.HOME)
        private set
    val currentScreen: NavDestination get() = stacks.getValue(currentTab).last().destination
    val currentTabEntries: List<NavDestination> get() = stacks.getValue(currentTab).map { it.destination }
    val canGoBack: Boolean get() = stacks.getValue(currentTab).size > 1
    val liveEntries: Set<NavDestination> get() = stacks.values.flatten().map { it.destination }.toSet()

    val currentEntryKey: Long get() = stacks.getValue(currentTab).last().key
    val liveEntryKeys: Set<Long> get() = stacks.values.flatten().map { it.key }.toSet()

    fun navigateTo(destination: NavDestination) {
        stacks = stacks + (currentTab to (stacks.getValue(currentTab) + Entry(nextKey++, destination)))
    }

    fun replaceWith(destination: NavDestination) {
        stacks = stacks + (currentTab to (stacks.getValue(currentTab).dropLast(1) + Entry(nextKey++, destination)))
    }

    fun returnToTabRoot() {
        stacks = stacks + (currentTab to listOf(stacks.getValue(currentTab).first()))
    }

    fun switchTab(tab: BottomNavScreen) { currentTab = tab }

    fun goBack(): Boolean {
        if (!canGoBack) return false
        stacks = stacks + (currentTab to stacks.getValue(currentTab).dropLast(1))
        return true
    }

    fun parentPlan(destination: NavDestination.TemplateEditor): NavDestination.PlanEditor? =
        stacks.getValue(currentTab).map { it.destination }.takeWhile { it !== destination }.filterIsInstance<NavDestination.PlanEditor>().lastOrNull()

    fun save(): String = Json.encodeToString(
        Snapshot(currentTab.name, BottomNavScreen.entries.map { stacks.getValue(it) }, nextKey),
    )

    @Serializable
    private data class Snapshot(val tab: String, val stacks: List<List<Entry>>, val nextKey: Long)

    @Serializable
    private data class Entry(val key: Long, val destination: NavDestination)

    companion object {
        fun restore(saved: String?): NavigationState = runCatching {
            val state = NavigationState()
            if (saved != null) {
                val snapshot = Json.decodeFromString<Snapshot>(saved)
                val tab = BottomNavScreen.valueOf(snapshot.tab)
                require(snapshot.stacks.size == BottomNavScreen.entries.size)
                val entries = snapshot.stacks.flatten()
                require(entries.map { it.key }.distinct().size == entries.size)
                require(entries.all { it.key < snapshot.nextKey })
                snapshot.stacks.forEachIndexed { index, stack ->
                    require(stack.firstOrNull()?.destination == root(BottomNavScreen.entries[index]))
                }
                state.stacks = BottomNavScreen.entries.zip(snapshot.stacks).toMap()
                state.nextKey = snapshot.nextKey
                state.currentTab = tab
            }
            state
        }.getOrElse { NavigationState() }

        private fun root(tab: BottomNavScreen): NavDestination = when (tab) {
            BottomNavScreen.HOME -> NavDestination.Home
            BottomNavScreen.WORKOUT -> NavDestination.Workout
            BottomNavScreen.DATA -> NavDestination.Data
            BottomNavScreen.SETTINGS -> NavDestination.Settings
        }
    }
}
