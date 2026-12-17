package app.kinetic.workout.data.mapper

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val scheduleJson = Json { ignoreUnknownKeys = false }

@Serializable
private data class PeriodicDeloadSchedule(
    val mode: String,
    val everyWeeks: Int,
)

internal fun decodePlanDeloadSchedule(value: String, durationWeeks: Int?): Pair<Set<Int>, Int?> {
    val trimmed = value.trimStart()
    if (trimmed.startsWith("[")) {
        val weeks = scheduleJson.decodeFromString<List<Int>>(value)
        require(weeks.distinct().size == weeks.size && weeks.all { it > 0 && (durationWeeks == null || it <= durationWeeks) })
        return weeks.toSet() to null
    }
    val periodic = scheduleJson.decodeFromString<PeriodicDeloadSchedule>(value)
    require(periodic.mode == "periodic" && periodic.everyWeeks > 0)
    return emptySet<Int>() to periodic.everyWeeks
}

internal fun encodePlanDeloadSchedule(weeks: Set<Int>, everyWeeks: Int?): String =
    if (everyWeeks == null) scheduleJson.encodeToString(weeks.sorted())
    else scheduleJson.encodeToString(PeriodicDeloadSchedule("periodic", everyWeeks))
