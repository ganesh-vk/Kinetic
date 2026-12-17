package app.kinetic.workout.domain.stats

import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.preferences.OneRepMaxFormula
import kotlinx.datetime.Instant

enum class PersonalRecordDimension {
    WEIGHT,
    ESTIMATED_ONE_REP_MAX,
    SET_VOLUME,
}

data class ExercisePrBaseline(
    val values: Map<PersonalRecordDimension, Double>,
)

data class PersonalRecordAchievement(
    val sessionId: String,
    val exerciseId: String,
    val exerciseName: String,
    val exerciseOrder: Int,
    val setId: Int,
    val set: RecordedSet,
    val achievedAt: Instant,
    val dimensions: Set<PersonalRecordDimension>,
    val estimatedOneRepMaxKg: Double?,
    val setVolumeKg: Double,
)

fun PersonalRecordAchievement.valueFor(dimension: PersonalRecordDimension): Double? = when (dimension) {
    PersonalRecordDimension.WEIGHT -> set.weightKg
    PersonalRecordDimension.ESTIMATED_ONE_REP_MAX -> estimatedOneRepMaxKg
    PersonalRecordDimension.SET_VOLUME -> setVolumeKg
}

/**
 * Derives records from source sessions so edits, deletions, and imports are reflected immediately.
 *
 * Sessions only compare with completed sessions at a strictly earlier start instant. Within one
 * session, sets compare in exercise/set order, allowing progressive sets to establish new records.
 * Sessions sharing an exact start instant are peers and do not compare with one another.
 */
object PersonalRecordCalculator {
    fun baselinesBefore(
        startedAt: Instant,
        completedHistory: List<WorkoutSession>,
        formula: OneRepMaxFormula,
        exerciseIds: Set<String> = emptySet(),
    ): Map<String, ExercisePrBaseline> {
        val bestByExercise = HashMap<String, MutableMap<PersonalRecordDimension, Double>>()
        for (session in completedHistory) {
            if (session.status != SessionStatus.COMPLETED || session.startedAt >= startedAt) continue
            for (exercise in session.exercises) {
                val exerciseId = exercise.exercise.id
                if (exerciseIds.isNotEmpty() && exerciseId !in exerciseIds) continue
                for (set in exercise.sets) {
                    val values = set.recordValues(formula) ?: continue
                    val best = bestByExercise.getOrPut(exerciseId) { mutableMapOf() }
                    values.metrics.forEach { (dimension, value) ->
                        best[dimension] = maxOf(best[dimension] ?: value, value)
                    }
                }
            }
        }
        return bestByExercise.mapValues { (_, values) -> ExercisePrBaseline(values) }
    }

    fun achievementsForSession(
        session: WorkoutSession,
        baselines: Map<String, ExercisePrBaseline>,
        formula: OneRepMaxFormula,
    ): List<PersonalRecordAchievement> {
        val achievements = mutableListOf<PersonalRecordAchievement>()
        val sessionBests = HashMap<String, MutableMap<PersonalRecordDimension, Double>>()
        collectSessionAchievements(
            session = session,
            formula = formula,
            achievements = achievements,
            priorLookup = { exerciseId ->
                sessionBests.getOrPut(exerciseId) {
                    baselines[exerciseId]?.values?.toMutableMap() ?: mutableMapOf()
                }
            },
        )
        return achievements
    }

    @Suppress("NestedBlockDepth")
    fun achievements(
        sessions: List<WorkoutSession>,
        formula: OneRepMaxFormula,
    ): List<PersonalRecordAchievement> {
        val bestByExercise = HashMap<String, MutableMap<PersonalRecordDimension, Double>>()
        val achievements = mutableListOf<PersonalRecordAchievement>()

        sessions
            .asSequence()
            .filter { it.status == SessionStatus.COMPLETED }
            .groupBy { it.startedAt }
            .entries
            .sortedBy { it.key }
            .forEach { (_, simultaneousSessions) ->
                if (simultaneousSessions.size == 1) {
                    collectSessionAchievements(
                        session = simultaneousSessions[0],
                        formula = formula,
                        achievements = achievements,
                        priorLookup = { exerciseId ->
                            bestByExercise.getOrPut(exerciseId) { mutableMapOf() }
                        },
                    )
                } else {
                    val peerUpdates = HashMap<String, MutableMap<PersonalRecordDimension, Double>>()
                    simultaneousSessions.sortedBy { it.sessionId }.forEach { session ->
                        val sessionBests = HashMap<String, MutableMap<PersonalRecordDimension, Double>>()
                        collectSessionAchievements(
                            session = session,
                            formula = formula,
                            achievements = achievements,
                            priorLookup = { exerciseId ->
                                sessionBests.getOrPut(exerciseId) {
                                    bestByExercise[exerciseId]?.toMutableMap() ?: mutableMapOf()
                                }
                            },
                        )
                        sessionBests.forEach { (exerciseId, updated) ->
                            val merged = peerUpdates.getOrPut(exerciseId) { mutableMapOf() }
                            updated.forEach { (dimension, value) ->
                                merged[dimension] = maxOf(merged[dimension] ?: value, value)
                            }
                        }
                    }
                    peerUpdates.forEach { (exerciseId, updated) ->
                        val best = bestByExercise.getOrPut(exerciseId) { mutableMapOf() }
                        updated.forEach { (dimension, value) ->
                            best[dimension] = maxOf(best[dimension] ?: value, value)
                        }
                    }
                }
            }
        return achievements
    }

    fun achievementsForSession(
        session: WorkoutSession,
        completedHistory: List<WorkoutSession>,
        formula: OneRepMaxFormula,
    ): List<PersonalRecordAchievement> {
        if (session.exercises.isEmpty()) return emptyList()
        val exerciseIds = session.exercises.mapTo(HashSet(session.exercises.size)) { it.exercise.id }
        val baselines = baselinesBefore(
            startedAt = session.startedAt,
            completedHistory = completedHistory.filter { it.sessionId != session.sessionId },
            formula = formula,
            exerciseIds = exerciseIds,
        )
        return achievementsForSession(session, baselines, formula)
    }

    private fun collectSessionAchievements(
        session: WorkoutSession,
        formula: OneRepMaxFormula,
        achievements: MutableList<PersonalRecordAchievement>,
        priorLookup: (String) -> MutableMap<PersonalRecordDimension, Double>,
    ) {
        session.exercises.sortedBy { it.order }.forEach { exercise ->
            val prior = priorLookup(exercise.exercise.id)
            exercise.sets.sortedBy { it.id }.forEachIndexed setLoop@{ setIndex, set ->
                val values = set.recordValues(formula) ?: return@setLoop
                val dimensions = values.metrics.filter { (dimension, value) ->
                    prior[dimension]?.let { value > it } ?: true
                }.keys
                if (dimensions.isNotEmpty()) {
                    achievements += PersonalRecordAchievement(
                        sessionId = session.sessionId,
                        exerciseId = exercise.exercise.id,
                        exerciseName = exercise.exercise.name,
                        exerciseOrder = exercise.order,
                        // A freshly created in-memory set can still have the domain
                        // default id of zero. The editor renders that row as one, so
                        // normalize only non-positive ids to the stable row key.
                        setId = set.id.takeIf { it > 0 } ?: setIndex + 1,
                        set = set,
                        achievedAt = session.endedAt ?: session.startedAt,
                        dimensions = dimensions,
                        estimatedOneRepMaxKg = values.estimatedOneRepMaxKg,
                        setVolumeKg = values.setVolumeKg,
                    )
                }
                values.metrics.forEach { (dimension, value) ->
                    prior[dimension] = maxOf(prior[dimension] ?: value, value)
                }
            }
        }
    }

    private fun RecordedSet.recordValues(
        formula: OneRepMaxFormula,
    ): RecordValues? {
        if (setType == SetType.Warmup || reps <= 0) return null
        val weight = weightKg?.takeIf { it.isFinite() && it > 0.0 } ?: return null
        val estimatedOneRepMax = OneRepMaxCalculator.calculate(weight, reps, formula)
            ?.takeIf { it.isFinite() }
        val volume = weight * reps
        if (!volume.isFinite()) return null
        return RecordValues(
            metrics = buildMap {
                put(PersonalRecordDimension.WEIGHT, weight)
                if (estimatedOneRepMax != null) put(PersonalRecordDimension.ESTIMATED_ONE_REP_MAX, estimatedOneRepMax)
                put(PersonalRecordDimension.SET_VOLUME, volume)
            },
            estimatedOneRepMaxKg = estimatedOneRepMax,
            setVolumeKg = volume,
        )
    }

    private data class RecordValues(
        val metrics: Map<PersonalRecordDimension, Double>,
        val estimatedOneRepMaxKg: Double?,
        val setVolumeKg: Double,
    )
}
