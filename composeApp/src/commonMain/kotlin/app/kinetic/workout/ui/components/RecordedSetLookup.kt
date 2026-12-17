package app.kinetic.workout.ui.components

import app.kinetic.workout.domain.model.RecordedSet

// Build once per history/suggestion change, rather than scanning both lists for every rendered row.
internal class RecordedSetLookup(private val sets: List<RecordedSet>) {
    private val hasOrders = sets.any { it.id > 0 }
    private val byOrder = buildMap {
        sets.forEach { set -> if (set.id !in this) put(set.id, set) }
    }

    fun matchingSet(setOrder: Int?, fallbackIndex: Int): RecordedSet? =
        if (setOrder != null && hasOrders) byOrder[setOrder] else sets.getOrNull(fallbackIndex)
}
