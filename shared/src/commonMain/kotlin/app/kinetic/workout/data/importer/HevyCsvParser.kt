package app.kinetic.workout.data.importer

import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SetType
import kotlin.time.Duration.Companion.seconds
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

data class HevyImportData(
    val workouts: List<HevyWorkout>,
    val warnings: List<String>,
    val skippedRows: Int,
) {
    val exerciseCount: Int = workouts.sumOf { it.exercises.size }
    val setCount: Int = workouts.sumOf { workout -> workout.exercises.sumOf { it.sets.size } }
}

data class HevyWorkout(
    val name: String,
    val description: String?,
    val startedAt: Instant,
    val endedAt: Instant,
    val exercises: List<HevyExercise>,
    val sessionId: String? = null,
)

data class HevyExercise(
    val name: String,
    val notes: String?,
    val sets: List<RecordedSet>,
    /** Source `superset_id`; consecutive exercises sharing one form a superset. */
    val supersetId: String? = null,
)

class HevyCsvParser {
    fun parse(
        csv: String,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
    ): HevyImportData {
        val rows = parseCsv(csv)
        require(rows.isNotEmpty()) { "The selected file is empty." }

        val headers = rows.first().mapIndexed { index, value ->
            value.removePrefix(if (index == 0) "\uFEFF" else "").trim().lowercase()
        }
        val columns = headers.withIndex().associate { it.value to it.index }
        REQUIRED_COLUMNS.forEach { column ->
            require(column in columns) { "This is not a Hevy CSV export. Missing column: $column" }
        }

        val workouts = linkedMapOf<WorkoutKey, MutableWorkout>()
        val warnings = linkedSetOf<String>()
        var skippedRows = 0

        rows.drop(1).forEachIndexed { rowIndex, row ->
            val lineNumber = rowIndex + 2
            if (row.all { it.isBlank() }) return@forEachIndexed

            fun value(column: String): String = columns[column]?.let { row.getOrNull(it) }.orEmpty().trim()

            val title = value("title")
            val exerciseTitle = value("exercise_title")
            val sessionId = value("session_id").ifBlank { null }
            val exerciseIndex = value("exercise_index").toIntOrNull()
            val startedAt = parseDate(value("start_time"), timeZone)
            val endedAt = parseDate(value("end_time"), timeZone)
            val setIndex = value("set_index").toIntOrNull()
            if (title.isBlank() || exerciseTitle.isBlank() || startedAt == null || endedAt == null || setIndex == null) {
                warnings += "Row $lineNumber was skipped because required workout or set data is invalid."
                skippedRows++
                return@forEachIndexed
            }
            if (endedAt < startedAt) {
                warnings += "Row $lineNumber was skipped because its workout ends before it starts."
                skippedRows++
                return@forEachIndexed
            }

            val key = WorkoutKey(title, startedAt, endedAt, sessionId)
            val workout = workouts.getOrPut(key) {
                MutableWorkout(title, value("description").ifBlank { null }, startedAt, endedAt, sessionId)
            }
            val exerciseNotes = value("exercise_notes").ifBlank { null }
            val exercise = workout.exercises.lastOrNull()?.takeIf {
                it.name == exerciseTitle && if (exerciseIndex != null) {
                    it.exportIndex == exerciseIndex
                } else {
                    setIndex > it.lastSourceSetIndex
                }
            } ?: MutableExercise(exerciseTitle, null, exerciseIndex).also(workout.exercises::add)
            exercise.lastSourceSetIndex = setIndex
            if (exerciseNotes != null && exerciseNotes !in exercise.notes) exercise.notes += exerciseNotes

            val weight = parseOptionalDouble(
                metricValue = value("weight_kg"),
                imperialValue = value("weight_lbs"),
                imperialToMetric = POUNDS_TO_KILOGRAMS,
            )
            val reps = value("reps").toIntOrNull()
            val bodyweight = parseOptionalDouble(value("bodyweight_kg"))
            val distanceMeters = parseOptionalDouble(
                metricValue = value("distance_km"),
                imperialValue = value("distance_miles"),
                imperialToMetric = METERS_PER_MILE / METERS_PER_KILOMETER,
            )
            val durationSeconds = parseOptionalDouble(value("duration_seconds"))
            val bodyweightKg = (bodyweight as? ValidNumber)?.value
            val hasInvalidNumber = listOf(weight, distanceMeters, durationSeconds, bodyweight).any { it == InvalidNumber } ||
                bodyweightKg?.let { it < 0.0 || (weight as? ValidNumber)?.value?.let { load -> load < it } != false } == true
            val hasInvalidReps = reps != null && reps < 0
            if (hasInvalidNumber || hasInvalidReps) {
                warnings += "Row $lineNumber was skipped because it contains an invalid negative or non-numeric value."
                skippedRows++
                return@forEachIndexed
            }

            val normalizedDistanceMeters = (distanceMeters as? ValidNumber)?.value?.times(METERS_PER_KILOMETER)
            val duration = (durationSeconds as? ValidNumber)
                ?.value
                ?.takeIf { it > 0.0 }
                ?.let { it.seconds }
                ?.takeIf { it.isFinite() }
            val normalizedReps = if (duration != null) {
                1
            } else {
                reps?.takeIf { it > 0 } ?: if (normalizedDistanceMeters != null) 1 else null
            }
            if (normalizedReps == null) {
                warnings += "Row $lineNumber was skipped because it does not contain a completed set."
                skippedRows++
                return@forEachIndexed
            }

            val rawRpe = parseOptionalDouble(value("rpe"))
            val rpe = (rawRpe as? ValidNumber)?.value?.takeIf { it in 0.0..10.0 }
            if (rawRpe == InvalidNumber || rawRpe is ValidNumber && rpe == null) {
                warnings += "Row $lineNumber has an invalid RPE, so its RPE was omitted."
            }

            val setType = when (value("set_type").lowercase()) {
                "", "normal" -> SetType.Normal
                "warmup" -> SetType.Warmup
                "dropset", "drop_set", "drop" -> SetType.Drop
                "failure" -> SetType.Failure
                "pr" -> SetType.PR
                else -> {
                    warnings += "Row $lineNumber uses an unsupported set type, so it was imported as normal."
                    SetType.Normal
                }
            }

            if (exercise.supersetId == null) exercise.supersetId = value("superset_id").ifBlank { null }

            exercise.sets += RecordedSet(
                id = setIndex,
                setType = setType,
                reps = normalizedReps,
                weightKg = (weight as? ValidNumber)?.value,
                bodyweightKg = bodyweightKg,
                duration = duration,
                rpe = rpe,
                distanceMeters = normalizedDistanceMeters,
            )
        }

        val validWorkouts = workouts.values.filter { workout -> workout.exercises.any { it.sets.isNotEmpty() } }
        require(validWorkouts.isNotEmpty()) { "No valid workouts were found in the selected file." }
        return HevyImportData(
            workouts = validWorkouts.map { workout ->
                HevyWorkout(
                    name = workout.name,
                    description = workout.description,
                    startedAt = workout.startedAt,
                    endedAt = workout.endedAt,
                    exercises = workout.exercises.filter { it.sets.isNotEmpty() }.map {
                        HevyExercise(it.name, it.notes.joinToString("\n").ifBlank { null }, it.sets.mapIndexed { index, set ->
                            set.copy(id = index + 1)
                        }, it.supersetId)
                    },
                    sessionId = workout.sessionId,
                )
            },
            warnings = warnings.toList(),
            skippedRows = skippedRows,
        )
    }

    private fun parseDate(value: String, timeZone: TimeZone): Instant? {
        val match = DATE_REGEX.matchEntire(value) ?: return null
        val (day, monthName, year, hour, minute) = match.destructured
        val month = MONTHS[monthName.lowercase()] ?: return null
        return runCatching {
            LocalDateTime(year.toInt(), month, day.toInt(), hour.toInt(), minute.toInt()).toInstant(timeZone)
        }.getOrNull()
    }

    private fun parseOptionalDouble(value: String): ParsedNumber {
        if (value.isBlank()) return MissingNumber
        val parsed = value.toDoubleOrNull()
        return if (parsed != null && parsed.isFinite() && parsed >= 0.0) ValidNumber(parsed) else InvalidNumber
    }

    private fun parseOptionalDouble(
        metricValue: String,
        imperialValue: String,
        imperialToMetric: Double,
    ): ParsedNumber = if (metricValue.isNotBlank()) {
        parseOptionalDouble(metricValue)
    } else {
        when (val imperial = parseOptionalDouble(imperialValue)) {
            is ValidNumber -> ValidNumber(imperial.value * imperialToMetric)
            else -> imperial
        }
    }

    private fun parseCsv(rawCsv: String): List<List<String>> {
        val csv = rawCsv.replace("\r\n", "\n").replace('\r', '\n')
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var index = 0

        fun finishField() {
            row += field.toString()
            field.clear()
        }

        fun finishRow() {
            finishField()
            rows += row
            row = mutableListOf()
        }

        while (index < csv.length) {
            when (val character = csv[index]) {
                '"' -> {
                    if (inQuotes && index + 1 < csv.length && csv[index + 1] == '"') {
                        field.append('"')
                        index++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                ',' -> if (inQuotes) field.append(character) else finishField()
                '\n' -> if (inQuotes) field.append(character) else finishRow()
                else -> field.append(character)
            }
            index++
        }
        require(!inQuotes) { "The selected CSV contains an unterminated quoted value." }
        if (field.isNotEmpty() || row.isNotEmpty()) finishRow()
        return rows
    }

    private data class WorkoutKey(
        val title: String,
        val startedAt: Instant,
        val endedAt: Instant,
        val sessionId: String?,
    )

    private data class MutableWorkout(
        val name: String,
        val description: String?,
        val startedAt: Instant,
        val endedAt: Instant,
        val sessionId: String?,
        val exercises: MutableList<MutableExercise> = mutableListOf(),
    )

    private data class MutableExercise(
        val name: String,
        val initialNotes: String?,
        val exportIndex: Int?,
        val sets: MutableList<RecordedSet> = mutableListOf(),
        val notes: MutableList<String> = mutableListOf<String>().apply { initialNotes?.let(::add) },
        var lastSourceSetIndex: Int = -1,
        var supersetId: String? = null,
    )

    private sealed interface ParsedNumber
    private data class ValidNumber(val value: Double) : ParsedNumber
    private data object MissingNumber : ParsedNumber
    private data object InvalidNumber : ParsedNumber

    private companion object {
        const val METERS_PER_KILOMETER = 1_000.0
        const val METERS_PER_MILE = 1_609.344
        const val POUNDS_TO_KILOGRAMS = 0.45359237
        val REQUIRED_COLUMNS = setOf("title", "start_time", "end_time", "exercise_title", "set_index", "set_type")
        val DATE_REGEX = Regex("""^(\d{1,2}) ([A-Za-z]{3}) (\d{4}), (\d{1,2}):(\d{2})$""")
        val MONTHS = mapOf(
            "jan" to 1,
            "feb" to 2,
            "mar" to 3,
            "apr" to 4,
            "may" to 5,
            "jun" to 6,
            "jul" to 7,
            "aug" to 8,
            "sep" to 9,
            "oct" to 10,
            "nov" to 11,
            "dec" to 12,
        )
    }
}
