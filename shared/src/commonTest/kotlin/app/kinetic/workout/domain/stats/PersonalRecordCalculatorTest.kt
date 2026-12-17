package app.kinetic.workout.domain.stats

import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.preferences.OneRepMaxFormula
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.datetime.Instant

class PersonalRecordCalculatorTest {
    @Test
    fun `persisted ties never earn a trophy in any formula or legacy set type`() {
        for (formula in OneRepMaxFormula.entries) {
            val baseline = session("earlier", 1_000, listOf(RecordedSet(1, SetType.Normal, 8, 100.0)))
            val current = session("current", 2_000, listOf(
                RecordedSet(1, SetType.PR, 8, 100.0), RecordedSet(2, SetType.Drop, 8, 100.0)), SessionStatus.IN_PROGRESS)
            assertTrue(PersonalRecordCalculator.achievementsForSession(current, listOf(baseline), formula).isEmpty())
            val improved = current.copy(exercises = listOf(current.exercises.single().copy(sets = listOf(
                RecordedSet(1, SetType.PR, 8, 101.0), RecordedSet(2, SetType.Drop, 8, 101.0)))))
            val records = PersonalRecordCalculator.achievementsForSession(improved, listOf(baseline), formula)
            assertEquals(listOf(1), records.map { it.setId })
            assertEquals(PersonalRecordDimension.entries.toSet(), records.single().dimensions)
        }
    }

    @Test
    fun `same-session progression marks strict improvements by dimension and not ties`() {
        val session = session(
            id = "current",
            at = 2_000,
            sets = listOf(
                RecordedSet(1, SetType.Normal, 5, 100.0),
                RecordedSet(2, SetType.Normal, 5, 100.0),
                RecordedSet(3, SetType.Drop, 8, 90.0),
                RecordedSet(4, SetType.Failure, 3, 110.0),
            ),
        )

        val records = PersonalRecordCalculator.achievements(listOf(session), OneRepMaxFormula.EPLEY)

        assertEquals(listOf(1, 3, 4), records.map { it.setId })
        assertEquals(PersonalRecordDimension.entries.toSet(), records[0].dimensions)
        assertEquals(setOf(PersonalRecordDimension.SET_VOLUME), records[1].dimensions)
        assertEquals(setOf(PersonalRecordDimension.WEIGHT, PersonalRecordDimension.ESTIMATED_ONE_REP_MAX), records[2].dimensions)
    }

    @Test
    fun `only completed earlier sessions provide the baseline`() {
        val earlier = session("earlier", 1_000, listOf(RecordedSet(1, SetType.Normal, 5, 100.0)))
        val discarded = session("discarded", 1_500, listOf(RecordedSet(1, SetType.Normal, 5, 200.0)), SessionStatus.DISCARDED)
        val current = session("current", 2_000, listOf(RecordedSet(1, SetType.Normal, 5, 110.0)), SessionStatus.IN_PROGRESS)

        val record = PersonalRecordCalculator.achievementsForSession(current, listOf(earlier, discarded), OneRepMaxFormula.EPLEY).single()

        assertTrue(PersonalRecordDimension.WEIGHT in record.dimensions)
    }

    @Test
    fun `warmup bodyweight zero invalid reps and non-finite loads are ineligible`() {
        val session = session(
            "invalid",
            1_000,
            listOf(
                RecordedSet(1, SetType.Warmup, 5, 200.0),
                RecordedSet(2, SetType.Normal, 10, null),
                RecordedSet(3, SetType.Normal, 10, 0.0),
                RecordedSet(4, SetType.Normal, 0, 100.0),
                RecordedSet(5, SetType.Normal, 5, Double.NaN),
            ),
        )

        assertTrue(PersonalRecordCalculator.achievements(listOf(session), OneRepMaxFormula.EPLEY).isEmpty())
    }

    @Test
    fun `legacy PR imports remain eligible without being trusted as records`() {
        val earlier = session("earlier", 1_000, listOf(RecordedSet(1, SetType.Normal, 5, 100.0)))
        val imported = session("imported", 2_000, listOf(RecordedSet(1, SetType.PR, 5, 90.0)))

        assertTrue(PersonalRecordCalculator.achievements(listOf(earlier, imported), OneRepMaxFormula.EPLEY).none { it.sessionId == "imported" })
    }

    @Test
    fun `weight and volume records remain independent when formula cannot estimate one rep max`() {
        val record = PersonalRecordCalculator.achievements(
            listOf(session("high-reps", 1_000, listOf(RecordedSet(1, SetType.Normal, 40, 20.0)))),
            OneRepMaxFormula.BRZYCKI,
        ).single()

        assertEquals(
            setOf(PersonalRecordDimension.WEIGHT, PersonalRecordDimension.SET_VOLUME),
            record.dimensions,
        )
        assertEquals(null, record.estimatedOneRepMaxKg)
    }

    @Test
    fun `editing or deleting history recomputes later records`() {
        val high = session("high", 1_000, listOf(RecordedSet(1, SetType.Normal, 5, 120.0)))
        val later = session("later", 2_000, listOf(RecordedSet(1, SetType.Normal, 5, 110.0)))
        assertTrue(PersonalRecordCalculator.achievements(listOf(high, later), OneRepMaxFormula.EPLEY).none { it.sessionId == "later" })

        val edited = session("high", 1_000, listOf(RecordedSet(1, SetType.Normal, 5, 100.0)))
        assertTrue(PersonalRecordCalculator.achievements(listOf(edited, later), OneRepMaxFormula.EPLEY).any { it.sessionId == "later" })
        assertTrue(PersonalRecordCalculator.achievements(listOf(later), OneRepMaxFormula.EPLEY).any { it.sessionId == "later" })
    }

    @Test
    fun `sessions at the same instant compare only with strictly earlier history`() {
        val earlier = session("earlier", 1_000, listOf(RecordedSet(1, SetType.Normal, 5, 80.0)))
        val first = session("a", 2_000, listOf(RecordedSet(1, SetType.Normal, 5, 100.0)))
        val strongerPeer = session("b", 2_000, listOf(RecordedSet(1, SetType.Normal, 5, 120.0)))
        val later = session("later", 3_000, listOf(RecordedSet(1, SetType.Normal, 5, 200.0)))

        val records = PersonalRecordCalculator.achievementsForSession(
            first,
            listOf(earlier, strongerPeer, later),
            OneRepMaxFormula.EPLEY,
        )

        assertEquals(listOf("a"), records.map { it.sessionId })
        assertEquals(PersonalRecordDimension.entries.toSet(), records.single().dimensions)
    }

    @Test
    fun `duplicate exercise rows share the session local baseline`() {
        val exercise = Exercise(id = "bench", name = "Bench Press")
        val session = WorkoutSession(
            sessionId = "duplicates",
            name = "duplicates",
            exercises = listOf(
                ExerciseInSession(
                    exercise = exercise,
                    order = 1,
                    sets = listOf(RecordedSet(1, SetType.Normal, 5, 100.0)),
                ),
                ExerciseInSession(
                    exercise = exercise,
                    order = 2,
                    sets = listOf(
                        RecordedSet(1, SetType.Normal, 5, 100.0),
                        RecordedSet(2, SetType.Normal, 5, 110.0),
                    ),
                ),
            ),
            startedAt = Instant.fromEpochMilliseconds(1_000),
            endedAt = Instant.fromEpochMilliseconds(1_500),
            status = SessionStatus.COMPLETED,
        )

        val records = PersonalRecordCalculator.achievements(listOf(session), OneRepMaxFormula.EPLEY)

        assertEquals(listOf(1 to 1, 2 to 2), records.map { it.exerciseOrder to it.setId })
    }

    @Test
    fun `non-positive set ids normalize to the editor row key`() {
        val records = PersonalRecordCalculator.achievements(
            listOf(
                session(
                    id = "current",
                    at = 1_000,
                    sets = listOf(
                        RecordedSet(reps = 5, weightKg = 100.0),
                        RecordedSet(reps = 5, weightKg = 110.0),
                    ),
                ),
            ),
            OneRepMaxFormula.EPLEY,
        )

        assertEquals(listOf(1, 2), records.map { it.setId })
    }

    @Test
    fun `changing the one rep max formula changes only the derived one rep max`() {
        val session = session(
            id = "current",
            at = 1_000,
            sets = listOf(RecordedSet(1, SetType.Normal, 10, 100.0)),
        )

        val epley = PersonalRecordCalculator.achievements(listOf(session), OneRepMaxFormula.EPLEY).single()
        val brzycki = PersonalRecordCalculator.achievements(listOf(session), OneRepMaxFormula.BRZYCKI).single()

        assertEquals(epley.set.weightKg, brzycki.set.weightKg)
        assertEquals(epley.setVolumeKg, brzycki.setVolumeKg)
        assertTrue(epley.estimatedOneRepMaxKg != brzycki.estimatedOneRepMaxKg)
    }

    @Test
    fun `precomputed baselines match full history achievements for active session`() {
        val earlier = session(id = "earlier", at = 1_000, sets = listOf(RecordedSet(1, SetType.Normal, 5, 100.0)))
        val peer = session(id = "peer", at = 2_000, sets = listOf(RecordedSet(1, SetType.Normal, 5, 150.0)))
        val later = session(id = "later", at = 3_000, sets = listOf(RecordedSet(1, SetType.Normal, 5, 200.0)))
        val active = session(
            id = "active",
            at = 2_000,
            sets = listOf(
                RecordedSet(1, SetType.Normal, 5, 100.0),
                RecordedSet(2, SetType.Normal, 5, 105.0),
            ),
            status = SessionStatus.IN_PROGRESS,
        )
        val history = listOf(earlier, peer, later)

        val baselines = PersonalRecordCalculator.baselinesBefore(
            startedAt = active.startedAt,
            completedHistory = history,
            formula = OneRepMaxFormula.EPLEY,
            exerciseIds = setOf("bench"),
        )
        val fromBaselines = PersonalRecordCalculator.achievementsForSession(active, baselines, OneRepMaxFormula.EPLEY)
        val fromHistory = PersonalRecordCalculator.achievementsForSession(active, history, OneRepMaxFormula.EPLEY)

        assertEquals(fromHistory, fromBaselines)
        assertEquals(listOf(2), fromBaselines.map { it.setId })
    }

    private fun session(
        id: String,
        at: Long,
        sets: List<RecordedSet>,
        status: SessionStatus = SessionStatus.COMPLETED,
    ) = WorkoutSession(
        sessionId = id,
        name = id,
        exercises = listOf(
            ExerciseInSession(
                exercise = Exercise(id = "bench", name = "Bench Press"),
                order = 1,
                sets = sets,
            ),
        ),
        startedAt = Instant.fromEpochMilliseconds(at),
        endedAt = Instant.fromEpochMilliseconds(at + 500),
        status = status,
    )
}
