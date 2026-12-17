package app.kinetic.workout.domain.model

import kotlin.jvm.JvmName

/** Where an exercise sits in its superset. Ungrouped exercises have no position. */
enum class SupersetPosition { FIRST, MIDDLE, LAST }

/**
 * A superset is a run of two or more consecutive exercises sharing a non-null group id.
 * Returns the ids renumbered 1..n in list order; single or separated members become ungrouped.
 */
fun normalizeSupersetGroups(groups: List<Int?>): List<Int?> {
    val result = MutableList<Int?>(groups.size) { null }
    var nextGroup = 1
    var start = 0
    while (start < groups.size) {
        val group = groups[start]
        var end = start + 1
        while (group != null && end < groups.size && groups[end] == group) end++
        if (group != null && end - start >= 2) {
            for (index in start until end) result[index] = nextGroup
            nextGroup++
        }
        start = end
    }
    return result
}

/** Joins the exercise at [index] and the next one, merging any group either already belongs to. */
fun supersetWithNext(groups: List<Int?>, index: Int): List<Int?> {
    val normalized = normalizeSupersetGroups(groups)
    if (index !in 0 until normalized.lastIndex) return normalized
    val current = normalized[index]
    val next = normalized[index + 1]
    val target = current ?: next ?: ((normalized.filterNotNull().maxOrNull() ?: 0) + 1)
    val merged = setOfNotNull(current, next)
    return normalizeSupersetGroups(
        normalized.mapIndexed { position, group ->
            if (position == index || position == index + 1 || group in merged) target else group
        },
    )
}

/** Ungroups the exercise at [index]; a group left with one member, or split apart, dissolves. */
fun removeFromSuperset(groups: List<Int?>, index: Int): List<Int?> =
    normalizeSupersetGroups(groups.mapIndexed { position, group -> if (position == index) null else group })

fun supersetPosition(groups: List<Int?>, index: Int): SupersetPosition? {
    val group = groups.getOrNull(index) ?: return null
    val joinsPrevious = groups.getOrNull(index - 1) == group
    val joinsNext = groups.getOrNull(index + 1) == group
    return when {
        joinsPrevious && joinsNext -> SupersetPosition.MIDDLE
        joinsNext -> SupersetPosition.FIRST
        joinsPrevious -> SupersetPosition.LAST
        else -> null
    }
}

/** Rest follows a round of a superset, so only its last exercise (or an ungrouped one) starts it. */
fun startsRestAfterSet(groups: List<Int?>, index: Int): Boolean =
    supersetPosition(groups, index).let { it == null || it == SupersetPosition.LAST }

@JvmName("normalizedTemplateSupersets")
fun List<ExerciseInTemplate>.withNormalizedSupersets(): List<ExerciseInTemplate> =
    normalizedBy({ it.order }, { it.supersetGroup }) { item, group -> item.copy(supersetGroup = group) }

@JvmName("normalizedSessionSupersets")
fun List<ExerciseInSession>.withNormalizedSupersets(): List<ExerciseInSession> =
    normalizedBy({ it.order }, { it.supersetGroup }) { item, group -> item.copy(supersetGroup = group) }

/** Groups are evaluated in exercise order; the list keeps its own order. */
private fun <T> List<T>.normalizedBy(order: (T) -> Int, group: (T) -> Int?, copy: (T, Int?) -> T): List<T> {
    val sortedIndices = indices.sortedBy { order(this[it]) }
    val normalized = normalizeSupersetGroups(sortedIndices.map { group(this[it]) })
    val groupsByIndex = sortedIndices.zip(normalized).toMap()
    return mapIndexed { index, item ->
        val normalizedGroup = groupsByIndex.getValue(index)
        if (group(item) == normalizedGroup) item else copy(item, normalizedGroup)
    }
}
