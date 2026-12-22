package app.kinetic.workout.presentation.data

import app.kinetic.workout.domain.stats.RadarMuscle
import app.kinetic.workout.domain.model.BodyweightEntry
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.MuscleGroup
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.preferences.OneRepMaxFormula
import app.kinetic.workout.domain.model.preferences.FirstDayOfWeek
import app.kinetic.workout.domain.model.preferences.WeightUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlinx.datetime.TimeZone
import kotlin.time.Duration.Companion.seconds

class MonthlyProgressReportTest {
    @Test
    fun `expanded leg muscle groups retain labels and contribute to the legs radar only`() {
        val groups = listOf(MuscleGroup.ADDUCTORS, MuscleGroup.HIP_FLEXORS, MuscleGroup.TIBIALIS_ANTERIOR)
        val workout = session("legs", "2025-01-10T00:00:00Z", SessionStatus.COMPLETED).copy(
            exercises = groups.mapIndexed { index, group -> ExerciseInSession(
                exercise = Exercise(group.name, group.name, primaryMuscleGroup = group), order = index,
                sets = listOf(RecordedSet(id = 1, reps = 10, weightKg = 20.0)),
            ) },
        )
        val report = calculateMonthlyProgressReport(month = ReportMonth(2025, Month.JANUARY),
            completedSessions = listOf(workout), bodyweightEntries = emptyList(), measurementDefinitions = emptyList(),
            measurementCheckIns = emptyList(), timeZone = zone, weeklyGoal = 3, oneRepMaxFormula = OneRepMaxFormula.EPLEY)
        assertEquals(3.0, report.radarMuscles.single { it.muscle == RadarMuscle.LEGS }.currentMonthSets)
        assertEquals(true, report.radarMuscles.filter { it.muscle != RadarMuscle.LEGS }.all { it.currentMonthSets == 0.0 })
        assertEquals(setOf("Adductors", "Hip Flexors", "Tibialis Anterior"), groups.map(::formatMuscleGroupName).toSet())
    }

    private val zone = TimeZone.UTC
    private val exercise = Exercise("squat", "Squat")

    @Test
    fun `uses local month boundaries and excludes incomplete and unusable sets`() {
        val report = calculateMonthlyProgressReport(
            month = ReportMonth(2025, Month.JANUARY),
            completedSessions = listOf(
                session("jan", "2025-01-31T23:30:00Z", SessionStatus.COMPLETED, listOf(
                    RecordedSet(id = 1, reps = 5, weightKg = 100.0),
                    RecordedSet(id = 2, reps = 0, weightKg = 100.0),
                    RecordedSet(id = 3, reps = 5, weightKg = 100.0, setType = SetType.Warmup),
                )),
                session("feb", "2025-02-01T00:30:00Z", SessionStatus.COMPLETED),
                session("active", "2025-01-15T00:00:00Z", SessionStatus.IN_PROGRESS),
            ),
            bodyweightEntries = emptyList(),
            measurementDefinitions = emptyList(),
            measurementCheckIns = emptyList(),
            timeZone = zone,
            weeklyGoal = 3,
            oneRepMaxFormula = OneRepMaxFormula.EPLEY,
        )

        assertEquals(1, report.workoutCount)
        assertEquals(1, report.totalSets)
        assertEquals(500.0, report.volumeKg)
        assertEquals(1, report.trainingDays)
        assertEquals(2025, report.month.next().year)
        assertEquals(Month.FEBRUARY, report.month.next().month)
    }

    @Test
    fun `zero-load bodyweight sets count as working sets`() {
        val pushUp = Exercise("push-up", "Push-up", primaryMuscleGroup = MuscleGroup.CHEST)
        val workout = session("jan", "2025-01-10T00:00:00Z", SessionStatus.COMPLETED).copy(
            exercises = listOf(ExerciseInSession(exercise = pushUp, order = 0, sets = listOf(
                RecordedSet(id = 1, reps = 15, weightKg = 0.0, bodyweightKg = 0.0),
                RecordedSet(id = 2, reps = 12, weightKg = 0.0, bodyweightKg = 0.0),
            ))),
        )
        val report = calculateMonthlyProgressReport(month = ReportMonth(2025, Month.JANUARY),
            completedSessions = listOf(workout), bodyweightEntries = emptyList(), measurementDefinitions = emptyList(),
            measurementCheckIns = emptyList(), timeZone = zone, weeklyGoal = 3, oneRepMaxFormula = OneRepMaxFormula.EPLEY)

        assertEquals(2, report.totalSets)
        assertEquals(0.0, report.volumeKg)
        assertEquals(listOf(MonthlyRankedItem("Push-up", 2, 0.0)), report.topExercises)
        assertEquals(2, report.rolling12Months.last { it.isSelected }.totalSets)
        assertEquals(2.0, report.radarMuscles.single { it.muscle == RadarMuscle.CHEST }.currentMonthSets)
        assertEquals(2.0, report.mainMuscleGroups.single().sets)
    }

    @Test
    fun `comparison does not invent a percentage when previous month is empty`() {
        val report = calculateMonthlyProgressReport(
            month = ReportMonth(2025, Month.JANUARY),
            completedSessions = listOf(session("jan", "2025-01-10T00:00:00Z", SessionStatus.COMPLETED)),
            bodyweightEntries = emptyList(), measurementDefinitions = emptyList(), measurementCheckIns = emptyList(),
            timeZone = zone, weeklyGoal = 3, oneRepMaxFormula = OneRepMaxFormula.EPLEY,
        )
        assertEquals(1.0, report.previousWorkouts?.current)
        assertEquals(0.0, report.previousWorkouts?.previous)
        assertNull(report.previousWorkouts?.percent)
    }

    @Test
    fun `body changes require two chronological endpoints and share text respects units`() {
        val report = calculateMonthlyProgressReport(
            month = ReportMonth(2025, Month.JANUARY),
            completedSessions = listOf(session("jan", "2025-01-10T00:00:00Z", SessionStatus.COMPLETED)),
            bodyweightEntries = listOf(
                BodyweightEntry("one", Instant.parse("2025-01-02T00:00:00Z"), 80.0),
                BodyweightEntry("two", Instant.parse("2025-01-20T00:00:00Z"), 79.0),
            ),
            measurementDefinitions = emptyList(), measurementCheckIns = emptyList(), timeZone = zone,
            weeklyGoal = 3, oneRepMaxFormula = OneRepMaxFormula.EPLEY,
        )
        assertEquals(-1.0, report.bodyweightChangeKg?.change)
        assertEquals("Kinetic progress report — January 2025", report.shareText(WeightUnit.LBS).lineSequence().first())
        assertEquals(true, report.shareText(WeightUnit.LBS).contains("LBS"))
    }

    @Test
    fun `weekly goals honor first day and ignore arithmetic overflow`() {
        val report = calculateMonthlyProgressReport(
            month = ReportMonth(2025, Month.JANUARY),
            completedSessions = listOf(
                session("sun", "2025-01-05T00:00:00Z", SessionStatus.COMPLETED, listOf(
                    RecordedSet(id = 1, reps = Int.MAX_VALUE, weightKg = Double.MAX_VALUE),
                )),
                session("mon", "2025-01-06T00:00:00Z", SessionStatus.COMPLETED),
            ),
            bodyweightEntries = emptyList(), measurementDefinitions = emptyList(), measurementCheckIns = emptyList(),
            timeZone = zone, weeklyGoal = 2, oneRepMaxFormula = OneRepMaxFormula.EPLEY,
            firstDayOfWeek = FirstDayOfWeek.SUNDAY,
        )

        assertEquals(2, report.workoutCount)
        assertEquals(0, report.totalSets)
        assertEquals(0.0, report.volumeKg)
        assertEquals(1, report.goalWeeks)
        assertEquals(1, report.goalWeeksMet)
    }

    @Test
    fun `same-timestamp body endpoints use stable identities`() {
        val report = calculateMonthlyProgressReport(
            month = ReportMonth(2025, Month.JANUARY),
            completedSessions = emptyList(),
            bodyweightEntries = listOf(
                BodyweightEntry("b", Instant.parse("2025-01-01T00:00:00Z"), 79.0),
                BodyweightEntry("a", Instant.parse("2025-01-01T00:00:00Z"), 80.0),
            ),
            measurementDefinitions = emptyList(), measurementCheckIns = emptyList(), timeZone = zone,
            weeklyGoal = 3, oneRepMaxFormula = OneRepMaxFormula.EPLEY,
        )

        assertEquals(-1.0, report.bodyweightChangeKg?.change)
    }

    @Test
    fun `rolling 12 months generates 12 points ending at target month with correct initials and selection`() {
        val target = ReportMonth(2026, Month.AUGUST)
        val report = calculateMonthlyProgressReport(
            month = target,
            completedSessions = listOf(
                session("aug", "2026-08-15T10:00:00Z", SessionStatus.COMPLETED, listOf(
                    RecordedSet(id = 1, reps = 10, weightKg = 50.0),
                )),
                session("jul", "2026-07-20T10:00:00Z", SessionStatus.COMPLETED, listOf(
                    RecordedSet(id = 2, reps = 8, weightKg = 40.0),
                )),
            ),
            bodyweightEntries = emptyList(),
            measurementDefinitions = emptyList(),
            measurementCheckIns = emptyList(),
            timeZone = zone,
            weeklyGoal = 3,
            oneRepMaxFormula = OneRepMaxFormula.EPLEY,
            today = LocalDate(2026, 8, 15),
        )

        assertEquals(12, report.rolling12Months.size)
        assertEquals(true, report.rolling12Months.last().isSelected)
        assertEquals(target, report.rolling12Months.last().month)
        assertEquals(1, report.rolling12Months.last().workouts)
        assertEquals(500.0, report.rolling12Months.last().volumeKg)
        assertEquals("A", report.rolling12Months.last().initial)
        assertEquals(false, report.rolling12Months[10].isSelected)
        assertEquals(1, report.rolling12Months[10].workouts)
        assertEquals("J", report.rolling12Months[10].initial)
        assertEquals(Month.SEPTEMBER, report.rolling12Months.first().month.month)
        assertEquals(2025, report.rolling12Months.first().month.year)
    }

    @Test
    fun `rolling 12 months anchors to latest month when viewing previous month within 11 months`() {
        val today = LocalDate(2026, 8, 15)
        val target = ReportMonth(2026, Month.JULY)
        val report = calculateMonthlyProgressReport(
            month = target,
            completedSessions = listOf(
                session("aug", "2026-08-15T10:00:00Z", SessionStatus.COMPLETED),
                session("jul", "2026-07-20T10:00:00Z", SessionStatus.COMPLETED),
            ),
            bodyweightEntries = emptyList(),
            measurementDefinitions = emptyList(),
            measurementCheckIns = emptyList(),
            timeZone = zone,
            weeklyGoal = 3,
            oneRepMaxFormula = OneRepMaxFormula.EPLEY,
            today = today,
        )

        assertEquals(12, report.rolling12Months.size)
        assertEquals(ReportMonth(2026, Month.AUGUST), report.rolling12Months.last().month)
        assertEquals(false, report.rolling12Months.last().isSelected)
        assertEquals(target, report.rolling12Months[10].month)
        assertEquals(true, report.rolling12Months[10].isSelected)
        assertEquals(1, report.rolling12Months[10].workouts)
    }

    @Test
    fun `rolling 12 months anchors to target month when browsing more than 1 year back`() {
        val today = LocalDate(2026, 8, 15)
        val target = ReportMonth(2025, Month.JUNE)
        val report = calculateMonthlyProgressReport(
            month = target,
            completedSessions = listOf(
                session("aug", "2026-08-15T10:00:00Z", SessionStatus.COMPLETED),
                session("old", "2025-06-10T10:00:00Z", SessionStatus.COMPLETED),
            ),
            bodyweightEntries = emptyList(),
            measurementDefinitions = emptyList(),
            measurementCheckIns = emptyList(),
            timeZone = zone,
            weeklyGoal = 3,
            oneRepMaxFormula = OneRepMaxFormula.EPLEY,
            today = today,
        )

        assertEquals(12, report.rolling12Months.size)
        assertEquals(target, report.rolling12Months.last().month)
        assertEquals(true, report.rolling12Months.last().isSelected)
        assertEquals(ReportMonth(2024, Month.JULY), report.rolling12Months.first().month)
    }

    @Test
    fun `muscle distribution calculates primary as 1 and secondary as 0_5 and populates radar`() {
        val chestTricepsExercise = Exercise(
            id = "bench",
            name = "Bench Press",
            primaryMuscleGroup = app.kinetic.workout.domain.model.MuscleGroup.CHEST,
            secondaryMuscleGroups = setOf(app.kinetic.workout.domain.model.MuscleGroup.TRICEPS),
        )
        val target = ReportMonth(2026, Month.AUGUST)
        val report = calculateMonthlyProgressReport(
            month = target,
            completedSessions = listOf(
                WorkoutSession(
                    sessionId = "session1",
                    name = "Push",
                    startedAt = Instant.parse("2026-08-10T10:00:00Z"),
                    status = SessionStatus.COMPLETED,
                    exercises = listOf(
                        ExerciseInSession(
                            exercise = chestTricepsExercise,
                            order = 0,
                            sets = listOf(
                                RecordedSet(id = 1, reps = 10, weightKg = 80.0),
                                RecordedSet(id = 2, reps = 8, weightKg = 85.0),
                            ),
                        ),
                    ),
                ),
            ),
            bodyweightEntries = emptyList(),
            measurementDefinitions = emptyList(),
            measurementCheckIns = emptyList(),
            timeZone = zone,
            weeklyGoal = 3,
            oneRepMaxFormula = OneRepMaxFormula.EPLEY,
        )

        val chestMain = report.mainMuscleGroups.firstOrNull { it.muscleGroup == app.kinetic.workout.domain.model.MuscleGroup.CHEST }
        val tricepsMain = report.mainMuscleGroups.firstOrNull { it.muscleGroup == app.kinetic.workout.domain.model.MuscleGroup.TRICEPS }
        assertEquals(2.0, chestMain?.sets)
        assertEquals(1.0, tricepsMain?.sets)

        val chestRadar = report.radarMuscles.firstOrNull { it.muscle == RadarMuscle.CHEST }
        val armsRadar = report.radarMuscles.firstOrNull { it.muscle == RadarMuscle.ARMS }
        assertEquals(2.0, chestRadar?.currentMonthSets)
        assertEquals(1.0, armsRadar?.currentMonthSets)
    }

    @Test
    fun `delta calculates difference and workout dates populate for calendar`() {
        val target = ReportMonth(2026, Month.AUGUST)
        val report = calculateMonthlyProgressReport(
            month = target,
            completedSessions = listOf(
                session("aug", "2026-08-15T10:00:00Z", SessionStatus.COMPLETED, listOf(
                    RecordedSet(id = 1, reps = 10, weightKg = 50.0),
                )),
                session("jul1", "2026-07-10T10:00:00Z", SessionStatus.COMPLETED),
                session("jul2", "2026-07-20T10:00:00Z", SessionStatus.COMPLETED),
            ),
            bodyweightEntries = emptyList(),
            measurementDefinitions = emptyList(),
            measurementCheckIns = emptyList(),
            timeZone = zone,
            weeklyGoal = 3,
            oneRepMaxFormula = OneRepMaxFormula.EPLEY,
        )

        assertEquals(-1.0, report.previousWorkouts?.diff)
        assertEquals(1, report.workoutDates.size)
        assertEquals(true, report.workoutDates.contains(kotlinx.datetime.LocalDate(2026, 8, 15)))
    }

    @Test
    fun `duration stays unavailable when any completed session has no reliable end time`() {
        val target = ReportMonth(2026, Month.AUGUST)
        val report = calculateMonthlyProgressReport(
            month = target,
            completedSessions = listOf(
                session("known", "2026-08-10T10:00:00Z", SessionStatus.COMPLETED),
                session("unknown", "2026-08-11T10:00:00Z", SessionStatus.COMPLETED).copy(endedAt = null),
            ),
            bodyweightEntries = emptyList(),
            measurementDefinitions = emptyList(),
            measurementCheckIns = emptyList(),
            timeZone = zone,
            weeklyGoal = 3,
            oneRepMaxFormula = OneRepMaxFormula.EPLEY,
            today = LocalDate(2026, 8, 15),
        )

        assertNull(report.durationSeconds)
        assertNull(report.rolling12Months.last().durationSeconds)
    }

    @Test
    fun `personal record count is not limited by displayed achievement count`() {
        val report = calculateMonthlyProgressReport(
            month = ReportMonth(2026, Month.AUGUST),
            completedSessions = listOf(
                session(
                    "records",
                    "2026-08-10T10:00:00Z",
                    SessionStatus.COMPLETED,
                    (1..6).map { RecordedSet(id = it, reps = 1, weightKg = it.toDouble()) },
                ),
            ),
            bodyweightEntries = emptyList(),
            measurementDefinitions = emptyList(),
            measurementCheckIns = emptyList(),
            timeZone = zone,
            weeklyGoal = 3,
            oneRepMaxFormula = OneRepMaxFormula.EPLEY,
        )

        assertEquals(6, report.personalRecordCount)
        assertEquals(5, report.personalRecords.size)
    }

    @Test
    fun `muscle distribution excludes malformed duration sets`() {
        val durationExercise = Exercise(
            id = "plank",
            name = "Plank",
            primaryMuscleGroup = MuscleGroup.ABS,
            trackingType = ExerciseTrackingType.DURATION,
        )
        val report = calculateMonthlyProgressReport(
            month = ReportMonth(2026, Month.AUGUST),
            completedSessions = listOf(
                WorkoutSession(
                    sessionId = "duration",
                    name = "Core",
                    startedAt = Instant.parse("2026-08-10T10:00:00Z"),
                    endedAt = Instant.parse("2026-08-10T10:01:00Z"),
                    status = SessionStatus.COMPLETED,
                    exercises = listOf(
                        ExerciseInSession(
                            exercise = durationExercise,
                            order = 0,
                            sets = listOf(
                                RecordedSet(id = 1, reps = 1, weightKg = null),
                                RecordedSet(id = 2, reps = 1, weightKg = null, duration = 30.seconds),
                            ),
                        ),
                    ),
                ),
            ),
            bodyweightEntries = emptyList(),
            measurementDefinitions = emptyList(),
            measurementCheckIns = emptyList(),
            timeZone = zone,
            weeklyGoal = 3,
            oneRepMaxFormula = OneRepMaxFormula.EPLEY,
        )

        assertEquals(1.0, report.mainMuscleGroups.single().sets)
    }

    @Test
    fun `month-over-month changes leave deloads out while totals include them`() {
        val sessions = listOf(
            session("jan", "2025-01-10T00:00:00Z", SessionStatus.COMPLETED, listOf(RecordedSet(id = 1, reps = 5, weightKg = 100.0))),
            session("jan-deload", "2025-01-17T00:00:00Z", SessionStatus.COMPLETED, listOf(RecordedSet(id = 2, reps = 5, weightKg = 60.0))),
            session("feb", "2025-02-10T00:00:00Z", SessionStatus.COMPLETED, listOf(RecordedSet(id = 3, reps = 5, weightKg = 110.0))),
            session("feb-deload", "2025-02-17T00:00:00Z", SessionStatus.COMPLETED, listOf(RecordedSet(id = 4, reps = 5, weightKg = 60.0))),
        )
        fun report(deloads: Set<String>) = calculateMonthlyProgressReport(
            month = ReportMonth(2025, Month.FEBRUARY),
            completedSessions = sessions,
            bodyweightEntries = emptyList(),
            measurementDefinitions = emptyList(),
            measurementCheckIns = emptyList(),
            timeZone = zone,
            weeklyGoal = 3,
            oneRepMaxFormula = OneRepMaxFormula.EPLEY,
            deloadSessionIds = deloads,
        )

        val report = report(setOf("jan-deload", "feb-deload"))
        assertEquals(2, report.workoutCount)
        assertEquals(850.0, report.volumeKg)
        assertEquals(120L, report.durationSeconds)
        assertEquals(550.0, report.previousVolume?.current)
        assertEquals(500.0, report.previousVolume?.previous)
        assertEquals(0.0, report.previousWorkouts?.diff)
        assertEquals(1.0, report.previousSets?.current)
        assertEquals(60.0, report.previousDurationSeconds?.current)

        // A month with only deloads has nothing to compare.
        val deloadOnly = report(setOf("feb", "feb-deload"))
        assertEquals(2, deloadOnly.workoutCount)
        assertNull(deloadOnly.previousVolume)
        assertNull(deloadOnly.previousWorkouts)
    }

    private fun session(id: String, startedAt: String, status: SessionStatus, sets: List<RecordedSet> = emptyList()) =
        WorkoutSession(
            sessionId = id,
            name = id,
            startedAt = Instant.parse(startedAt),
            endedAt = Instant.parse(startedAt).plus(60.seconds),
            status = status,
            exercises = listOf(ExerciseInSession(exercise = exercise, order = 0, sets = sets)),
        )
}
