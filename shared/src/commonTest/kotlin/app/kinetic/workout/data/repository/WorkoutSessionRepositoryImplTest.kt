package app.kinetic.workout.data.repository

import app.kinetic.workout.domain.model.CompletedPlanSession
import app.kinetic.workout.domain.model.WorkoutActivity
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.core.time.ClockProvider
import app.kinetic.workout.data.local.dao.ExerciseDao
import app.kinetic.workout.data.local.dao.WorkoutSessionDao
import app.kinetic.workout.data.local.dao.WorkoutTemplateDao
import app.kinetic.workout.data.local.entity.ExerciseEntity
import app.kinetic.workout.data.local.entity.RecordedSetEntity
import app.kinetic.workout.data.local.entity.SessionExerciseEntity
import app.kinetic.workout.data.local.entity.SessionPlannedSetTargetEntity
import app.kinetic.workout.data.local.entity.SessionSummaryEntity
import app.kinetic.workout.data.local.entity.TemplateExerciseEntity
import app.kinetic.workout.data.local.entity.TemplateSetTargetEntity
import app.kinetic.workout.data.local.entity.WorkoutSessionEntity
import app.kinetic.workout.data.local.entity.WorkoutTemplateEntity
import app.kinetic.workout.data.mapper.toDomain
import app.kinetic.workout.data.mapper.toEntity
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.ExerciseInTemplate
import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.repository.SessionImportResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.datetime.Instant

class WorkoutSessionRepositoryImplTest {
    private val now = Instant.fromEpochMilliseconds(1_000)

    @Test
    fun `zero load logs edits completes and exports without changing legacy validation`() = kotlinx.coroutines.test.runTest {
        val exercise = Exercise("exercise", "Exercise")
        val repository = testRepository(FakeWorkoutSessionDao(), WorkoutSessionFakeExerciseDao(exercise.toEntity()), FakeWorkoutTemplateDao(), WorkoutSessionFixedClock(now))
        val started = assertIs<AppResult.Success<WorkoutSession>>(repository.startSession(name = "Zero load")).data
        repository.addExerciseToSession(started.sessionId, exercise.id, 0)
        val zero = RecordedSet(id = 1, reps = 8, weightKg = 0.0, rpe = 8.0)
        val logged = assertIs<AppResult.Success<WorkoutSession>>(repository.logSet(started.sessionId, 0, zero)).data
        assertEquals(zero, logged.exercises.single().sets.single())
        val edited = zero.copy(reps = 10, rpe = 8.5)
        assertIs<AppResult.Success<WorkoutSession>>(repository.logSet(started.sessionId, 0, edited))
        val completed = assertIs<AppResult.Success<WorkoutSession>>(repository.completeSession(started.sessionId, now + 60.seconds)).data
        assertEquals(edited, completed.exercises.single().sets.single())
        val csv = app.kinetic.workout.data.importer.HevyCsvExporter().export(listOf(completed), kotlinx.datetime.TimeZone.UTC)
        val parsed = app.kinetic.workout.data.importer.HevyCsvParser().parse(csv, kotlinx.datetime.TimeZone.UTC)
        assertEquals(0.0, parsed.workouts.single().exercises.single().sets.single().weightKg)
    }

    @Test
    fun `planned load create and update accept zero optional and positive but reject unsafe values before writes`() = kotlinx.coroutines.test.runTest {
        var writes = 0
        var savedLoad: Double? = null
        val dao = object : WorkoutTemplateDao by FakeWorkoutTemplateDao() {
            override suspend fun getTemplateById(id: String) = WorkoutTemplateEntity(id, "Template", null, null, null)
            override suspend fun insertTemplateWithExercises(template: WorkoutTemplateEntity, exercises: List<TemplateExerciseEntity>, setTargets: List<TemplateSetTargetEntity>) {
                writes++
                savedLoad = exercises.single().targetWeightKg
            }
            override suspend fun updateTemplateWithExercises(template: WorkoutTemplateEntity, exercises: List<TemplateExerciseEntity>, setTargets: List<TemplateSetTargetEntity>) {
                writes++
                savedLoad = exercises.single().targetWeightKg
            }
        }
        val exercise = Exercise("exercise", "Exercise")
        val repository = WorkoutTemplateRepositoryImpl(dao, WorkoutSessionFakeExerciseDao(exercise.toEntity()))
        for (load in listOf(null, 0.0, 60.0)) {
            val template = WorkoutTemplate("template", "Template", exercises = listOf(ExerciseInTemplate(exercise, 0, targetWeightKg = load)))
            assertIs<AppResult.Success<Unit>>(repository.createTemplate(template))
            assertEquals(load, savedLoad)
            assertIs<AppResult.Success<Unit>>(repository.updateTemplate(template))
            assertEquals(load, savedLoad)
        }
        assertEquals(6, writes)
        for (load in listOf(-1.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
            val template = WorkoutTemplate("template", "Template", exercises = listOf(ExerciseInTemplate(exercise, 0, targetWeightKg = load)))
            assertEquals(AppResult.Error(DomainError.SessionError.InvalidWeight), repository.createTemplate(template))
            assertEquals(AppResult.Error(DomainError.SessionError.InvalidWeight), repository.updateTemplate(template))
        }
        assertEquals(6, writes)
    }

    @Test
    fun `deleting a template clears plan day references and versions only the referencing plans`() = kotlinx.coroutines.test.runTest {
        val dao = InMemoryTemplateDao()
        dao.templates["gone"] = WorkoutTemplateEntity("gone", "Gone", null, null, null)
        dao.templates["kept"] = WorkoutTemplateEntity("kept", "Kept", null, null, null)
        dao.planVersions += mapOf("uses" to 3L, "other" to 5L)
        dao.planDays = listOf(
            app.kinetic.workout.data.local.entity.PlanDayEntity(planId = "uses", dayNumber = 1, label = null, templateId = "gone"),
            app.kinetic.workout.data.local.entity.PlanDayEntity(planId = "uses", dayNumber = 2, label = null, templateId = "kept"),
            app.kinetic.workout.data.local.entity.PlanDayEntity(planId = "uses", dayNumber = 3, label = null, templateId = "gone"),
            app.kinetic.workout.data.local.entity.PlanDayEntity(planId = "other", dayNumber = 1, label = null, templateId = "kept"),
        )
        val repository = WorkoutTemplateRepositoryImpl(dao, WorkoutSessionFakeExerciseDao())

        assertEquals(AppResult.Success(Unit), repository.deleteTemplate("gone"))

        assertEquals(listOf(null, "kept", null, "kept"), dao.planDays.map { it.templateId })
        assertEquals(mapOf("uses" to 4L, "other" to 5L), dao.planVersions.toMap())
        assertEquals(setOf("kept"), dao.templates.keys)
    }

    @Test
    fun `updating a deleted template reports not found without writing`() = kotlinx.coroutines.test.runTest {
        val dao = InMemoryTemplateDao()
        val exercise = Exercise("exercise", "Exercise")
        val repository = WorkoutTemplateRepositoryImpl(dao, WorkoutSessionFakeExerciseDao(exercise.toEntity()))

        assertEquals(AppResult.Error(DomainError.TemplateError.NotFound), repository.updateTemplate(WorkoutTemplate("gone", "Gone")))
        assertEquals(
            AppResult.Error(DomainError.TemplateError.NotFound),
            repository.updateTemplate(WorkoutTemplate("gone", "Gone", exercises = listOf(ExerciseInTemplate(exercise, 0)))),
        )
        assertEquals(0, dao.writes)
    }

    @Test
    fun `template graphs with duplicate exercise or target orders are rejected before writing`() = kotlinx.coroutines.test.runTest {
        val dao = InMemoryTemplateDao()
        val exercise = Exercise("exercise", "Exercise")
        val repository = WorkoutTemplateRepositoryImpl(dao, WorkoutSessionFakeExerciseDao(exercise.toEntity()))
        val duplicateExercises = WorkoutTemplate("template", "Template", exercises = listOf(
            ExerciseInTemplate(exercise, 0), ExerciseInTemplate(exercise, 0),
        ))
        val duplicateTargets = WorkoutTemplate("template", "Template", exercises = listOf(
            ExerciseInTemplate(exercise, 0, setTargets = listOf(
                app.kinetic.workout.domain.model.TemplateSetTarget(order = 1),
                app.kinetic.workout.domain.model.TemplateSetTarget(order = 1),
            )),
        ))

        for (invalid in listOf(duplicateExercises, duplicateTargets)) {
            assertEquals(AppResult.Error(DomainError.SessionError.InvalidExerciseOrder), repository.createTemplate(invalid))
        }
        assertEquals(0, dao.writes)
        val valid = WorkoutTemplate("template", "Template", exercises = listOf(ExerciseInTemplate(exercise, 0)))
        assertEquals(AppResult.Success(Unit), repository.createTemplate(valid))
        val writesAfterCreate = dao.writes
        for (invalid in listOf(duplicateExercises, duplicateTargets)) {
            assertEquals(AppResult.Error(DomainError.SessionError.InvalidExerciseOrder), repository.updateTemplate(invalid))
        }
        assertEquals(writesAfterCreate, dao.writes)
        assertEquals(listOf(1, 2, 3), dao.targets.map { it.setOrder })
    }

    @Test
    fun `individually finite sets cannot overflow stored session volume`() = kotlinx.coroutines.test.runTest {
        val exercise = Exercise("exercise", "Exercise")
        val repository = testRepository(FakeWorkoutSessionDao(), WorkoutSessionFakeExerciseDao(exercise.toEntity()), FakeWorkoutTemplateDao(), WorkoutSessionFixedClock(now))
        val started = assertIs<AppResult.Success<WorkoutSession>>(repository.startSession(name = "Workout")).data
        repository.addExerciseToSession(started.sessionId, exercise.id, 0)
        val first = RecordedSet(id = 1, reps = 1, weightKg = Double.MAX_VALUE)
        val logged = assertIs<AppResult.Success<WorkoutSession>>(repository.logSet(started.sessionId, 0, first)).data
        assertEquals(AppResult.Error(DomainError.SessionError.InvalidWeight), repository.logSet(started.sessionId, 0, first.copy(id = 2)))
        assertEquals(logged, repository.getActiveSession())
        assertIs<AppResult.Success<WorkoutSession>>(repository.logSet(started.sessionId, 0, first))
        val unsafeHistory = logged.copy(status = SessionStatus.COMPLETED, endedAt = now, exercises = logged.exercises.map {
            it.copy(sets = listOf(first, first.copy(id = 2)))
        })
        assertEquals(AppResult.Error(DomainError.SessionError.InvalidWeight), repository.updateSession(unsafeHistory))
        assertEquals(AppResult.Error(DomainError.SessionError.InvalidWeight), repository.importCompletedSessions(listOf(unsafeHistory.copy(sessionId = "import"))))
    }

    @Test
    fun `accepted logs persist complete and export while rejected optional values leave graph unchanged`() = kotlinx.coroutines.test.runTest {
        for (type in ExerciseTrackingType.entries) {
            val exercise = Exercise("exercise", "Exercise", trackingType = type)
            val dao = FakeWorkoutSessionDao()
            val repository = testRepository(dao, WorkoutSessionFakeExerciseDao(exercise.toEntity()), FakeWorkoutTemplateDao(), WorkoutSessionFixedClock(now))
            val started = assertIs<AppResult.Success<WorkoutSession>>(repository.startSession(name = "Workout")).data
            repository.addExerciseToSession(started.sessionId, exercise.id, 0)
            val valid = if (type == ExerciseTrackingType.DURATION) {
                RecordedSet(id = 1, reps = 1, weightKg = null, duration = 1.seconds, rpe = 10.0, distanceMeters = 0.0)
            } else RecordedSet(id = 1, reps = 8, weightKg = 60.0, rpe = 0.0, distanceMeters = 0.0)
            val before = repository.getActiveSession()!!
            for (invalid in listOf(valid.copy(rpe = Double.NaN), valid.copy(rpe = 10.1), valid.copy(distanceMeters = -1.0))) {
                assertIs<AppResult.Error>(repository.logSet(started.sessionId, 0, invalid))
                assertEquals(before, repository.getActiveSession())
            }
            val logged = assertIs<AppResult.Success<WorkoutSession>>(repository.logSet(started.sessionId, 0, valid)).data
            assertEquals(valid, logged.exercises.single().sets.single())
            val completed = assertIs<AppResult.Success<WorkoutSession>>(repository.completeSession(started.sessionId, now + 60.seconds)).data
            val csv = app.kinetic.workout.data.importer.HevyCsvExporter().export(listOf(completed), kotlinx.datetime.TimeZone.UTC)
            val parsed = app.kinetic.workout.data.importer.HevyCsvParser().parse(csv, kotlinx.datetime.TimeZone.UTC)
            val roundTrip = parsed.workouts.single().exercises.single().sets.single()
            assertEquals(valid.reps, roundTrip.reps)
            assertEquals(valid.weightKg, roundTrip.weightKg)
            assertEquals(valid.duration, roundTrip.duration)
            assertEquals(valid.rpe, roundTrip.rpe)
        }
    }

    @Test
    fun `intervening child edits invalidate snapshots even with independent repository mutexes`() = kotlinx.coroutines.test.runTest {
        val exercise = Exercise("bench", "Bench")
        val dao = FakeWorkoutSessionDao()
        val definitions = WorkoutSessionFakeExerciseDao(exercise.toEntity())
        val templates = FakeWorkoutTemplateDao()
        val reader = testRepository(dao, definitions, templates, WorkoutSessionFixedClock(now))
        val writer = testRepository(dao, definitions, templates, WorkoutSessionFixedClock(now))
        val started = assertIs<AppResult.Success<WorkoutSession>>(reader.startSession(name = "Workout")).data
        writer.addExerciseToSession(started.sessionId, exercise.id, 0)
        val beforeLog = reader.getActiveSession()!!
        val logged = assertIs<AppResult.Success<WorkoutSession>>(writer.logSet(started.sessionId, 0, RecordedSet(id = 1, reps = 8, weightKg = 60.0))).data
        assertEquals(beforeLog.version + 1, logged.version)
        assertEquals(AppResult.Error(DomainError.SessionError.VersionConflict), reader.updateSession(beforeLog.copy(name = "Stale")))
        val noted = assertIs<AppResult.Success<WorkoutSession>>(writer.updateExerciseNotesById(started.sessionId, logged.exercises.first().sessionExerciseId, "Keep")).data
        assertEquals(logged.version + 1, noted.version)
        assertEquals(AppResult.Error(DomainError.SessionError.VersionConflict), reader.updateSession(logged.copy(notes = "Stale")))
        val deleted = assertIs<AppResult.Success<WorkoutSession>>(writer.deleteSet(started.sessionId, 0, 1)).data
        assertEquals(noted.version + 1, deleted.version)
        assertEquals(AppResult.Error(DomainError.SessionError.VersionConflict), reader.updateSession(noted))
        assertEquals(deleted, reader.getActiveSession())
    }

    @Test
    fun `replacement rechecks freshness after precheck before replacing any children`() = kotlinx.coroutines.test.runTest {
        val exercise = Exercise("bench", "Bench")
        val dao = FakeWorkoutSessionDao()
        val definitions = WorkoutSessionFakeExerciseDao(exercise.toEntity())
        val templates = FakeWorkoutTemplateDao()
        val writer = testRepository(dao, definitions, templates, WorkoutSessionFixedClock(now))
        val started = assertIs<AppResult.Success<WorkoutSession>>(writer.startSession(name = "Workout")).data
        val stale = assertIs<AppResult.Success<WorkoutSession>>(writer.addExerciseToSession(started.sessionId, exercise.id, 0)).data
        val intercepted = object : WorkoutSessionDao by dao {
            override suspend fun replaceSession(graph: app.kinetic.workout.data.local.dao.SessionReplacementGraph): Boolean {
                writer.updateExerciseNotesById(stale.sessionId, stale.exercises.first().sessionExerciseId, "Keep")
                return dao.replaceSession(graph)
            }
        }
        val reader = testRepository(intercepted, definitions, templates, WorkoutSessionFixedClock(now))
        assertEquals(AppResult.Error(DomainError.SessionError.VersionConflict), reader.updateSession(stale.copy(name = "Stale")))
        val retained = reader.getActiveSession()!!
        assertEquals("Workout", retained.name)
        assertEquals("Keep", retained.exercises.single().notes)
        assertEquals(stale.version + 1, retained.version)
    }

    @Test
    fun `rest updates exercise default and only the chosen active occurrence`() = kotlinx.coroutines.test.runTest {
        val exercise = Exercise("bench", "Bench")
        val dao = FakeWorkoutSessionDao()
        val repository = testRepository(dao, WorkoutSessionFakeExerciseDao(exercise.toEntity()),
            FakeWorkoutTemplateDao(null, emptyList(), emptyList()), WorkoutSessionFixedClock(now))
        val session = assertIs<AppResult.Success<WorkoutSession>>(repository.startSession(name = "Workout")).data
        repository.addExerciseToSession(session.sessionId, exercise.id, 0)
        val withRows = assertIs<AppResult.Success<WorkoutSession>>(repository.addExerciseToSession(session.sessionId, exercise.id, 1)).data
        val firstId = withRows.exercises.first().sessionExerciseId
        val updated = assertIs<AppResult.Success<WorkoutSession>>(repository.updateExerciseRest(session.sessionId, firstId, 180)).data
        assertEquals(180.seconds, updated.exercises.first().restBetweenSets)
        assertEquals(0.seconds, updated.exercises.last().restBetweenSets)
        assertEquals(mapOf("bench" to 180), dao.defaultRestWrites)
        val cleared = assertIs<AppResult.Success<WorkoutSession>>(repository.updateExerciseRest(session.sessionId, firstId, 0)).data
        assertEquals(0.seconds, cleared.exercises.first().restBetweenSets)
        assertEquals(mapOf("bench" to 0), dao.defaultRestWrites)
        assertIs<AppResult.Error>(repository.updateExerciseRest(session.sessionId, 999, 60))
    }

    @Test
    fun `notes by occurrence identity survive reorder without changing logs or sibling notes`() = kotlinx.coroutines.test.runTest {
        val exercise = Exercise("bench", "Bench")
        val dao = FakeWorkoutSessionDao()
        val repository = testRepository(dao, WorkoutSessionFakeExerciseDao(exercise.toEntity()),
            FakeWorkoutTemplateDao(null, emptyList(), emptyList()), WorkoutSessionFixedClock(now))
        val session = assertIs<AppResult.Success<WorkoutSession>>(repository.startSession(name = "Workout")).data
        repository.addExerciseToSession(session.sessionId, exercise.id, 0)
        val rows = assertIs<AppResult.Success<WorkoutSession>>(repository.addExerciseToSession(session.sessionId, exercise.id, 1)).data.exercises
        repository.logSet(session.sessionId, 0, RecordedSet(id = 1, reps = 8, weightKg = 60.0))
        repository.updateExerciseNotesById(session.sessionId, rows.last().sessionExerciseId, "Sibling")
        dao.setExerciseOrder(rows.first().sessionExerciseId, 1)
        dao.setExerciseOrder(rows.last().sessionExerciseId, 0)
        repository.updateExerciseNotesById(session.sessionId, rows.first().sessionExerciseId, "New")
        val cleared = assertIs<AppResult.Success<WorkoutSession>>(repository.updateExerciseNotesById(session.sessionId, rows.first().sessionExerciseId, null)).data
        assertEquals("Sibling", cleared.exercises.first { it.sessionExerciseId == rows.last().sessionExerciseId }.notes)
        assertEquals(null, cleared.exercises.first { it.sessionExerciseId == rows.first().sessionExerciseId }.notes)
        assertEquals(1, cleared.exercises.sumOf { it.sets.size })
        assertIs<AppResult.Error>(repository.updateExerciseNotesById(session.sessionId, 999, "Missing"))
    }

    @Test
    fun `prior notes are deduplicated and read in bounded batches including missing notes`() = kotlinx.coroutines.test.runTest {
        val batches = mutableListOf<List<String>>()
        val dao = object : WorkoutSessionDao by FakeWorkoutSessionDao() {
            override suspend fun getLastExerciseNotes(exerciseIds: List<String>): List<app.kinetic.workout.data.local.dao.ExerciseNotes> {
                batches += exerciseIds
                return exerciseIds.filter { it != "missing" }.map {
                    app.kinetic.workout.data.local.dao.ExerciseNotes(it, "Note $it")
                }
            }
        }
        val repository = testRepository(
            dao, WorkoutSessionFakeExerciseDao(), FakeWorkoutTemplateDao(), WorkoutSessionFixedClock(now),
        )
        assertEquals(emptyMap(), repository.getLastExerciseNotes(emptyList()))
        assertEquals(0, batches.size)
        assertEquals(mapOf("bench" to "Note bench", "missing" to null), repository.getLastExerciseNotes(listOf("bench", "bench", "missing")))
        assertEquals(listOf(listOf("bench", "missing")), batches)
        batches.clear()
        val ids = List(1_001) { "exercise-$it" }
        assertEquals(ids.size, repository.getLastExerciseNotes(ids).size)
        assertEquals(listOf(900, 101), batches.map { it.size })
    }

    @Test
    fun `storage failure is distinct from absent session and cancellation propagates`() = kotlinx.coroutines.test.runTest {
        val exercise = Exercise(id = "exercise-1", name = "Bench", createdAt = now, updatedAt = now)
        var failure: Exception? = null
        val dao = object : WorkoutSessionDao by FakeWorkoutSessionDao() {
            override suspend fun getSessionById(sessionId: String): WorkoutSessionEntity? {
                failure?.let { throw it }
                return null
            }
            override suspend fun getActiveSessionGraph(): app.kinetic.workout.data.local.dao.SessionReadGraph? {
                failure?.let { throw it }
                return null
            }
        }
        val repository = testRepository(
            dao, WorkoutSessionFakeExerciseDao(exercise.toEntity()), FakeWorkoutTemplateDao(),
            object : ClockProvider { override fun now(): Instant = now },
        )
        assertEquals(AppResult.Error(DomainError.SessionError.NotFound), repository.getSessionById("missing"))
        assertEquals(null, repository.getActiveSession())
        failure = IllegalStateException("database unavailable")
        assertEquals(AppResult.Error(DomainError.StorageError), repository.getSessionById("missing"))
        kotlin.test.assertFailsWith<IllegalStateException> { repository.getActiveSession() }
        failure = kotlinx.coroutines.CancellationException("cancelled")
        kotlin.test.assertFailsWith<kotlinx.coroutines.CancellationException> { repository.getSessionById("missing") }
        kotlin.test.assertFailsWith<kotlinx.coroutines.CancellationException> { repository.getActiveSession() }
    }

    @Test
    fun `starting a template exposes planned targets without creating recorded sets`() = kotlinx.coroutines.test.runTest {
        val exercise = Exercise(id = "exercise-1", name = "Bench Press", createdAt = now, updatedAt = now)
        val sessionDao = FakeWorkoutSessionDao()
        val repository = testRepository(
            sessionDao = sessionDao,
            exerciseDao = WorkoutSessionFakeExerciseDao(exercise.toEntity()),
            templateDao = FakeWorkoutTemplateDao(
                template = WorkoutTemplateEntity(
                    id = "template-1",
                    name = "Push Day",
                    description = null,
                    estimatedDurationSeconds = null,
                    notes = null,
                ),
                exercises = listOf(
                    TemplateExerciseEntity(
                        templateId = "template-1",
                        exerciseId = exercise.id,
                        exerciseOrder = 1,
                        targetSets = 3,
                        targetReps = 8,
                        targetWeightKg = 60.0,
                        restBetweenSetsSeconds = 90,
                        notes = "User-authored instructions or imported history",
                    ),
                ),
                setTargets = listOf(
                    target(order = 1, type = "WARMUP", reps = 10),
                    target(order = 2, type = "NORMAL", reps = 8),
                    target(order = 3, type = "FAILURE", reps = 6),
                ),
            ),
            clockProvider = WorkoutSessionFixedClock(now),
        )

        val result = repository.startSession(templateId = "template-1", name = "Push Day", planId = "plan-1")

        val session = assertIs<AppResult.Success<WorkoutSession>>(result).data
        assertEquals("plan-1", session.planId)
        val sessionExercise = session.exercises.single()
        assertEquals(3, sessionExercise.plannedSetTargets.size)
        assertEquals(listOf(10, 8, 6), sessionExercise.plannedSetTargets.map { it.targetReps })
        assertEquals(listOf(SetType.Warmup, SetType.Normal, SetType.Failure), sessionExercise.plannedSetTargets.map { it.setType })
        assertEquals(emptyList(), sessionExercise.sets)
        assertEquals(emptyList(), sessionDao.insertedSets)
        assertEquals(null, sessionExercise.notes)
    }

    @Test
    @Suppress("LongMethod") // One legacy template followed from start through edit and reviewed finish.
    fun `legacy grouped rows start edit and finish without a conflict and are written back ungrouped`() =
        kotlinx.coroutines.test.runTest {
            val exercise = Exercise(id = "exercise-1", name = "Bench Press", createdAt = now, updatedAt = now)
            val templateEntity = WorkoutTemplateEntity("template-1", "Push Day", null, null, null)
            val templateRows = listOf(0, 1).map { order ->
                TemplateExerciseEntity(
                    templateId = "template-1", exerciseId = exercise.id, exerciseOrder = order, targetSets = 1,
                    targetReps = 8, targetWeightKg = null, restBetweenSetsSeconds = 90, notes = null, supersetGroup = 7,
                )
            }
            val targets = listOf(target(1, "NORMAL", 8, 0), target(1, "NORMAL", 8, 1))
            val sessionDao = FakeWorkoutSessionDao()
            sessionDao.insertTemplateForImport(templateEntity)
            val repository = testRepository(
                sessionDao,
                WorkoutSessionFakeExerciseDao(exercise.toEntity()),
                FakeWorkoutTemplateDao(templateEntity, templateRows, targets),
                WorkoutSessionFixedClock(now),
            )
            val loaded = templateEntity.toDomain(
                templateRows.mapIndexed { index, row -> row.toDomain(exercise, listOf(targets[index].toDomain())) },
            )
            val started = assertIs<AppResult.Success<WorkoutSession>>(
                repository.startSession(templateId = "template-1", name = "Push Day"),
            ).data
            suspend fun groups() = sessionDao.getExercisesForSession(started.sessionId).map { it.supersetGroup }
            assertEquals(listOf<Int?>(null, null), groups())

            // A workout already in progress before the update still holds groups in its rows.
            sessionDao.setLegacySupersetGroup(3)
            val active = assertIs<AppResult.Success<WorkoutSession>>(repository.getSessionById(started.sessionId)).data
            val edited = active.copy(exercises = active.exercises.map { it.copy(notes = "Edited") })
            assertIs<AppResult.Success<WorkoutSession>>(repository.updateSession(edited))
            assertEquals(listOf<Int?>(null, null), groups())

            sessionDao.setLegacySupersetGroup(3)
            assertIs<AppResult.Success<WorkoutSession>>(
                repository.logSet(started.sessionId, 0, RecordedSet(id = 1, reps = 8, weightKg = 60.0)),
            )
            val completed = repository.completeReviewedSession(
                started.sessionId, now + 60.seconds, "Push Day", null, template = loaded, expectedTemplate = loaded,
            )
            assertEquals(SessionStatus.COMPLETED, assertIs<AppResult.Success<WorkoutSession>>(completed).data.status)
            assertEquals(listOf<Int?>(null, null), sessionDao.importedTemplateExercises.map { it.supersetGroup })
        }

    @Test
    fun `saving a template with legacy grouped rows writes them ungrouped`() = kotlinx.coroutines.test.runTest {
        val dao = InMemoryTemplateDao()
        val exercise = Exercise("exercise", "Exercise")
        val entity = WorkoutTemplateEntity("template", "Template", null, null, null)
        dao.templates["template"] = entity
        dao.exercises = listOf(0, 1).map { order ->
            ExerciseInTemplate(exercise, order).toEntity("template").copy(supersetGroup = 2)
        }
        val repository = WorkoutTemplateRepositoryImpl(dao, WorkoutSessionFakeExerciseDao(exercise.toEntity()))
        val loaded = entity.toDomain(dao.exercises.map { it.toDomain(exercise) })

        assertEquals(AppResult.Success(Unit), repository.updateTemplate(loaded))

        assertEquals(listOf<Int?>(null, null), dao.exercises.map { it.supersetGroup })
    }

    @Test
    fun `completing without recorded sets returns guidance error and keeps the session active`() =
        kotlinx.coroutines.test.runTest {
            val sessionDao = FakeWorkoutSessionDao()
            val repository = testRepository(
                sessionDao = sessionDao,
                exerciseDao = WorkoutSessionFakeExerciseDao(),
                templateDao = FakeWorkoutTemplateDao(null, emptyList(), emptyList()),
                clockProvider = WorkoutSessionFixedClock(now),
            )
            val started = assertIs<AppResult.Success<WorkoutSession>>(
                repository.startSession(name = "Freestyle Workout"),
            ).data

            val result = repository.completeSession(started.sessionId, endedAt = now)

            assertEquals(AppResult.Error(DomainError.SessionError.NoSetsLogged), result)
            assertEquals(SessionStatus.IN_PROGRESS, repository.getActiveSession()?.status)
            assertEquals(null, sessionDao.summary)
        }

    @Test
    fun `logging rejects missing negative and non-finite weight before persistence`() =
        kotlinx.coroutines.test.runTest {
            val sessionDao = FakeWorkoutSessionDao()
            val repository = testRepository(
                sessionDao = sessionDao,
                exerciseDao = WorkoutSessionFakeExerciseDao(),
                templateDao = FakeWorkoutTemplateDao(null, emptyList(), emptyList()),
                clockProvider = WorkoutSessionFixedClock(now),
            )

            listOf(null, -1.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY).forEach { weightKg ->
                assertEquals(
                    AppResult.Error(DomainError.SessionError.InvalidWeight),
                    repository.logSet("session", 0, RecordedSet(reps = 8, weightKg = weightKg)),
                )
            }
            assertEquals(emptyList(), sessionDao.insertedSets)
        }

    @Test
    fun `logging a duration exercise persists a positive duration with internal one repetition`() =
        kotlinx.coroutines.test.runTest {
            val exercise = Exercise(
                id = "exercise-duration",
                name = "Treadmill Run",
                trackingType = ExerciseTrackingType.DURATION,
                createdAt = now,
                updatedAt = now,
            )
            val sessionDao = FakeWorkoutSessionDao()
            val repository = testRepository(
                sessionDao = sessionDao,
                exerciseDao = WorkoutSessionFakeExerciseDao(exercise.toEntity()),
                templateDao = FakeWorkoutTemplateDao(null, emptyList(), emptyList()),
                clockProvider = WorkoutSessionFixedClock(now),
            )
            val started = assertIs<AppResult.Success<WorkoutSession>>(
                repository.startSession(name = "Cardio"),
            ).data
            assertIs<AppResult.Success<WorkoutSession>>(
                repository.addExerciseToSession(started.sessionId, exercise.id, order = 0),
            )

            val result = repository.logSet(
                started.sessionId,
                exerciseOrder = 0,
                set = RecordedSet(reps = 1, weightKg = null, duration = 45.seconds),
            )

            assertIs<AppResult.Success<WorkoutSession>>(result)
            assertEquals(1, sessionDao.insertedSets.single().reps)
            assertEquals(null, sessionDao.insertedSets.single().weightKg)
            assertEquals(45L, sessionDao.insertedSets.single().durationSeconds)
        }

    @Test
    fun `logging an invalid duration exercise returns a precise duration error`() =
        kotlinx.coroutines.test.runTest {
            val exercise = Exercise(
                id = "exercise-duration",
                name = "Dead Hang",
                trackingType = ExerciseTrackingType.DURATION,
                createdAt = now,
                updatedAt = now,
            )
            val sessionDao = FakeWorkoutSessionDao()
            val repository = testRepository(
                sessionDao = sessionDao,
                exerciseDao = WorkoutSessionFakeExerciseDao(exercise.toEntity()),
                templateDao = FakeWorkoutTemplateDao(null, emptyList(), emptyList()),
                clockProvider = WorkoutSessionFixedClock(now),
            )
            val started = assertIs<AppResult.Success<WorkoutSession>>(
                repository.startSession(name = "Grip"),
            ).data
            assertIs<AppResult.Success<WorkoutSession>>(
                repository.addExerciseToSession(started.sessionId, exercise.id, order = 0),
            )

            val result = repository.logSet(
                started.sessionId,
                exerciseOrder = 0,
                set = RecordedSet(reps = 1, weightKg = null),
            )

            assertEquals(AppResult.Error(DomainError.SessionError.InvalidDuration), result)
            assertEquals(emptyList(), sessionDao.insertedSets)
        }

    @Test
    fun `historic duration validation reports the duration-specific error`() =
        kotlinx.coroutines.test.runTest {
            val exercise = Exercise(
                id = "exercise-duration",
                name = "Plank",
                trackingType = ExerciseTrackingType.DURATION,
                createdAt = now,
                updatedAt = now,
            )
            val repository = testRepository(
                sessionDao = FakeWorkoutSessionDao(),
                exerciseDao = WorkoutSessionFakeExerciseDao(exercise.toEntity()),
                templateDao = FakeWorkoutTemplateDao(null, emptyList(), emptyList()),
                clockProvider = WorkoutSessionFixedClock(now),
            )

            val result = repository.createHistoricSession(
                completedSession(
                    exercise,
                    listOf(RecordedSet(reps = 1, weightKg = null)),
                ),
            )

            assertEquals(AppResult.Error(DomainError.SessionError.InvalidDuration), result)
        }

    @Test
    fun `deleting an active set survives reload and excludes it from the completion summary`() =
        kotlinx.coroutines.test.runTest {
            val exercise = Exercise(id = "exercise-1", name = "Bench Press", createdAt = now, updatedAt = now)
            val sessionDao = FakeWorkoutSessionDao()
            val repository = testRepository(
                sessionDao = sessionDao,
                exerciseDao = WorkoutSessionFakeExerciseDao(exercise.toEntity()),
                templateDao = FakeWorkoutTemplateDao(null, emptyList(), emptyList()),
                clockProvider = WorkoutSessionFixedClock(now),
            )
            val started = assertIs<AppResult.Success<WorkoutSession>>(
                repository.startSession(name = "Freestyle Workout"),
            ).data
            assertIs<AppResult.Success<WorkoutSession>>(
                repository.addExerciseToSession(started.sessionId, exercise.id, order = 0),
            )
            repository.logSet(started.sessionId, 0, RecordedSet(id = 1, reps = 8, weightKg = 50.0))
            repository.logSet(started.sessionId, 0, RecordedSet(id = 2, reps = 6, weightKg = 40.0))

            assertIs<AppResult.Success<WorkoutSession>>(
                repository.deleteSet(started.sessionId, exerciseOrder = 0, setOrder = 1),
            )

            val reloaded = requireNotNull(repository.getActiveSession())
            assertEquals(listOf(2), reloaded.exercises.single().sets.map { it.id })
            assertEquals(listOf(6), reloaded.exercises.single().sets.map { it.reps })

            val completed = assertIs<AppResult.Success<WorkoutSession>>(
                repository.completeSession(started.sessionId, endedAt = now),
            ).data
            assertEquals(listOf(2), completed.exercises.single().sets.map { it.id })
            assertEquals(1, sessionDao.summary?.totalSets)
            assertEquals(1, sessionDao.summary?.completedSets)
            assertEquals(240.0, sessionDao.summary?.totalVolumeKg)
        }

    @Test
    fun `completed summary volume excludes warmup sets`() = kotlinx.coroutines.test.runTest {
        val exercise = Exercise(id = "exercise-1", name = "Bench Press", createdAt = now, updatedAt = now)
        val sessionDao = FakeWorkoutSessionDao()
        val repository = testRepository(
            sessionDao = sessionDao,
            exerciseDao = WorkoutSessionFakeExerciseDao(exercise.toEntity()),
            templateDao = FakeWorkoutTemplateDao(null, emptyList(), emptyList()),
            clockProvider = WorkoutSessionFixedClock(now),
        )
        val started = assertIs<AppResult.Success<WorkoutSession>>(
            repository.startSession(name = "Freestyle Workout"),
        ).data
        assertIs<AppResult.Success<WorkoutSession>>(
            repository.addExerciseToSession(started.sessionId, exercise.id, order = 0),
        )
        repository.logSet(started.sessionId, 0, RecordedSet(id = 1, reps = 10, weightKg = 20.0, setType = SetType.Warmup))
        repository.logSet(started.sessionId, 0, RecordedSet(id = 2, reps = 6, weightKg = 40.0))

        assertIs<AppResult.Success<WorkoutSession>>(repository.completeSession(started.sessionId, endedAt = now))

        assertEquals(2, sessionDao.summary?.totalSets)
        assertEquals(1, sessionDao.summary?.completedSets)
        assertEquals(240.0, sessionDao.summary?.totalVolumeKg)
    }

    @Test
    fun `deleting a missing active set returns not found`() = kotlinx.coroutines.test.runTest {
        val exercise = Exercise(id = "exercise-1", name = "Bench Press", createdAt = now, updatedAt = now)
        val repository = testRepository(
            sessionDao = FakeWorkoutSessionDao(),
            exerciseDao = WorkoutSessionFakeExerciseDao(exercise.toEntity()),
            templateDao = FakeWorkoutTemplateDao(null, emptyList(), emptyList()),
            clockProvider = WorkoutSessionFixedClock(now),
        )
        val started = assertIs<AppResult.Success<WorkoutSession>>(
            repository.startSession(name = "Freestyle Workout"),
        ).data
        assertIs<AppResult.Success<WorkoutSession>>(
            repository.addExerciseToSession(started.sessionId, exercise.id, order = 0),
        )

        val result = repository.deleteSet(started.sessionId, exerciseOrder = 0, setOrder = 1)

        assertEquals(AppResult.Error(DomainError.SessionError.NotFound), result)
    }

    @Test
    fun `planned targets survive reload source template mutation and exercise reorder`() = kotlinx.coroutines.test.runTest {
        val exercise = Exercise(id = "exercise-1", name = "Bench Press", createdAt = now, updatedAt = now)
        val sessionDao = FakeWorkoutSessionDao()
        val templateDao = FakeWorkoutTemplateDao(
            template = WorkoutTemplateEntity("template-1", "Push Day", null, null, null),
            exercises = listOf(
                TemplateExerciseEntity(
                    templateId = "template-1",
                    exerciseId = exercise.id,
                    exerciseOrder = 7,
                    targetSets = 2,
                    targetReps = 8,
                    targetWeightKg = 60.0,
                    restBetweenSetsSeconds = 90,
                    notes = null,
                ),
            ),
            setTargets = listOf(target(1, "WARMUP", 10, exerciseOrder = 7), target(2, "NORMAL", 8, exerciseOrder = 7)),
        )
        val repository = testRepository(
            sessionDao,
            WorkoutSessionFakeExerciseDao(exercise.toEntity()),
            templateDao,
            WorkoutSessionFixedClock(now),
        )

        val started = assertIs<AppResult.Success<WorkoutSession>>(
            repository.startSession(templateId = "template-1", name = "Push Day"),
        ).data
        sessionDao.setExerciseOrder(started.exercises.single().sessionExerciseId, 4)
        templateDao.setTargets(emptyList())
        templateDao.deleteSource()

        val reloaded = requireNotNull(repository.getActiveSession()).exercises.single()
        assertEquals(4, reloaded.order)
        assertEquals(listOf(10, 8), reloaded.plannedSetTargets.map { it.targetReps })
    }

    @Test
    fun `adding exercise uses persisted max order and planned sets log by row identity`() = kotlinx.coroutines.test.runTest {
        val first = Exercise(id = "exercise-1", name = "Bench Press", createdAt = now, updatedAt = now)
        val added = Exercise(id = "exercise-2", name = "Row", createdAt = now, updatedAt = now)
        val sessionDao = FakeWorkoutSessionDao()
        val templateDao = FakeWorkoutTemplateDao(
            template = WorkoutTemplateEntity("template-1", "Push Day", null, null, null),
            exercises = listOf(
                TemplateExerciseEntity(
                    templateId = "template-1",
                    exerciseId = first.id,
                    exerciseOrder = 1,
                    targetSets = 3,
                    targetReps = 8,
                    targetWeightKg = 60.0,
                    restBetweenSetsSeconds = 90,
                    notes = null,
                ),
            ),
            setTargets = listOf(target(1, "NORMAL", 8), target(2, "NORMAL", 9), target(3, "NORMAL", 10)),
        )
        val repository = testRepository(
            sessionDao,
            WorkoutSessionFakeExerciseDao(first.toEntity(), added.toEntity()),
            templateDao,
            WorkoutSessionFixedClock(now),
        )
        val session = assertIs<AppResult.Success<WorkoutSession>>(
            repository.startSession(templateId = "template-1", name = "Push Day"),
        ).data
        sessionDao.setExerciseOrder(session.exercises.single().sessionExerciseId, 4)

        val withAdded = assertIs<AppResult.Success<WorkoutSession>>(
            repository.addExerciseToSession(session.sessionId, added.id, order = 1),
        ).data
        assertEquals(listOf(4, 5), withAdded.exercises.map { it.order })

        repository.logSet(session.sessionId, 4, app.kinetic.workout.domain.model.RecordedSet(3, SetType.Normal, 10, 60.0))
        repository.logSet(session.sessionId, 4, app.kinetic.workout.domain.model.RecordedSet(1, SetType.Normal, 8, 50.0))
        val reloaded = requireNotNull(repository.getActiveSession()).exercises.first { it.order == 4 }
        assertEquals(listOf(1, 3), reloaded.sets.map { it.id })
        assertEquals(listOf(8, 10), reloaded.sets.map { it.reps })
    }

    @Test
    fun `active swap delegates all mutation to the atomic dao operation`() = kotlinx.coroutines.test.runTest {
        val original = Exercise(id = "exercise-1", name = "Bench Press", createdAt = now, updatedAt = now)
        val replacement = Exercise(id = "exercise-2", name = "Incline Press", createdAt = now, updatedAt = now)
        val sessionDao = FakeWorkoutSessionDao()
        val repository = testRepository(
            sessionDao,
            WorkoutSessionFakeExerciseDao(original.toEntity(), replacement.toEntity()),
            FakeWorkoutTemplateDao(
                WorkoutTemplateEntity("template-1", "Push Day", null, null, null),
                listOf(
                    TemplateExerciseEntity(
                        templateId = "template-1",
                        exerciseId = original.id,
                        exerciseOrder = 0,
                        targetSets = 3,
                        targetReps = 8,
                        targetWeightKg = null,
                        restBetweenSetsSeconds = 0,
                        notes = null,
                    ),
                ),
                emptyList(),
            ),
            WorkoutSessionFixedClock(now),
        )
        val started = assertIs<AppResult.Success<WorkoutSession>>(
            repository.startSession(templateId = "template-1", name = "Push Day"),
        ).data

        val result = repository.swapExerciseInSession(started.sessionId, 0, replacement.id)

        assertEquals(1, sessionDao.atomicSwapCalls)
        assertEquals(replacement.id, assertIs<AppResult.Success<WorkoutSession>>(result).data.exercises.single().exercise.id)
    }

    @Test
    fun `import normalizes zero based and colliding source set ids`() = kotlinx.coroutines.test.runTest {
        val exercise = Exercise(id = "exercise-1", name = "Bench Press", createdAt = now, updatedAt = now)
        val sessionDao = FakeWorkoutSessionDao()
        val repository = testRepository(
            sessionDao,
            WorkoutSessionFakeExerciseDao(exercise.toEntity()),
            FakeWorkoutTemplateDao(null, emptyList(), emptyList()),
            WorkoutSessionFixedClock(now),
        )
        val imported = completedSession(
            exercise,
            sets = listOf(
                RecordedSet(id = 0, reps = 5, weightKg = null),
                RecordedSet(id = 1, reps = 6, weightKg = null),
                RecordedSet(id = 1, reps = 7, weightKg = null),
            ),
        )

        assertIs<AppResult.Success<*>>(repository.importCompletedSessions(listOf(imported)))

        assertEquals(listOf(1, 2, 3), sessionDao.insertedSets.map { it.setOrder })
        assertEquals(listOf(5, 6, 7), sessionDao.insertedSets.map { it.reps })
    }

    @Test
    fun `aggregate import persists history and a complete standalone template graph`() = kotlinx.coroutines.test.runTest {
        val exercise = Exercise(id = "exercise-1", name = "Bench Press", createdAt = now, updatedAt = now)
        val sessionDao = FakeWorkoutSessionDao()
        val repository = testRepository(
            sessionDao,
            WorkoutSessionFakeExerciseDao(exercise.toEntity()),
            FakeWorkoutTemplateDao(null, emptyList(), emptyList()),
            WorkoutSessionFixedClock(now),
        )
        val template = WorkoutTemplate(
            id = "hevy-template-upper",
            name = "Upper",
            exercises = listOf(
                ExerciseInTemplate(
                    exercise = exercise,
                    order = 0,
                    targetSets = 2,
                    targetReps = 8,
                    targetWeightKg = 70.0,
                    setTargets = listOf(
                        app.kinetic.workout.domain.model.TemplateSetTarget(1, SetType.Warmup, 10),
                        app.kinetic.workout.domain.model.TemplateSetTarget(2, SetType.Normal, 8),
                    ),
                ),
            ),
        )
        val result = assertIs<AppResult.Success<SessionImportResult>>(
            repository.importCompletedSessionsAndTemplates(
                listOf(completedSession(exercise, listOf(RecordedSet(reps = 8, weightKg = 70.0)))),
                listOf(template),
            ),
        ).data

        assertEquals(1, result.importedWorkouts)
        assertEquals(1, result.importedTemplates)
        assertEquals("hevy-template-upper", sessionDao.importedTemplate?.id)
        assertEquals(listOf(0), sessionDao.importedTemplateExercises.map { it.exerciseOrder })
        assertEquals(listOf("WARMUP", "NORMAL"), sessionDao.importedTemplateTargets.map { it.setType })
    }

    @Test
    fun `inferred template whose name is already taken is skipped without failing the import`() =
        kotlinx.coroutines.test.runTest {
            val exercise = Exercise(id = "exercise-1", name = "Bench Press", createdAt = now, updatedAt = now)
            val sessionDao = FakeWorkoutSessionDao()
            val repository = testRepository(
                sessionDao,
                WorkoutSessionFakeExerciseDao(exercise.toEntity()),
                FakeWorkoutTemplateDao(WorkoutTemplateEntity("user-template", "upper", null, null, null)),
                WorkoutSessionFixedClock(now),
            )
            val inferred = WorkoutTemplate(
                id = "hevy-template-upper",
                name = "Upper",
                exercises = listOf(ExerciseInTemplate(exercise = exercise, order = 0)),
            )

            val result = assertIs<AppResult.Success<SessionImportResult>>(
                repository.importCompletedSessionsAndTemplates(
                    listOf(completedSession(exercise, listOf(RecordedSet(reps = 8, weightKg = 70.0)))),
                    listOf(inferred),
                ),
            ).data

            assertEquals(1, result.importedWorkouts)
            assertEquals(0, result.importedTemplates)
            assertNull(sessionDao.importedTemplate)
        }

    @Test
    fun `inferred template whose taken name differs only by surrounding spaces is skipped`() =
        kotlinx.coroutines.test.runTest {
            val exercise = Exercise(id = "exercise-1", name = "Bench Press", createdAt = now, updatedAt = now)
            val sessionDao = FakeWorkoutSessionDao()
            val repository = testRepository(
                sessionDao,
                WorkoutSessionFakeExerciseDao(exercise.toEntity()),
                FakeWorkoutTemplateDao(WorkoutTemplateEntity("user-template", "Upper", null, null, null)),
                WorkoutSessionFixedClock(now),
            )
            val inferred = WorkoutTemplate("hevy-template-upper", " upper ", exercises = listOf(ExerciseInTemplate(exercise, 0)))

            val result = assertIs<AppResult.Success<SessionImportResult>>(
                repository.importCompletedSessionsAndTemplates(emptyList(), listOf(inferred)),
            ).data

            assertEquals(0, result.importedTemplates)
            assertNull(sessionDao.importedTemplate)
        }

    @Test
    fun `imported template whose exercise no longer exists is skipped without failing the import`() =
        kotlinx.coroutines.test.runTest {
            val catalog = Exercise(id = "exercise-1", name = "Bench Press", createdAt = now, updatedAt = now)
            val mergedAway = Exercise(id = "hevy-custom", name = "Custom", createdAt = now, updatedAt = now)
            val sessionDao = FakeWorkoutSessionDao()
            val repository = testRepository(
                sessionDao,
                WorkoutSessionFakeExerciseDao(catalog.toEntity()),
                FakeWorkoutTemplateDao(null, emptyList(), emptyList()),
                WorkoutSessionFixedClock(now),
            )
            val stale = WorkoutTemplate("hevy-template-stale", "Stale", exercises = listOf(ExerciseInTemplate(mergedAway, 0)))
            val valid = WorkoutTemplate("hevy-template-valid", "Valid", exercises = listOf(ExerciseInTemplate(catalog, 0)))

            val result = assertIs<AppResult.Success<SessionImportResult>>(
                repository.importCompletedSessionsAndTemplates(emptyList(), listOf(stale, valid)),
            ).data

            assertEquals(1, result.importedTemplates)
            assertEquals("hevy-template-valid", sessionDao.importedTemplate?.id)
            assertEquals(listOf(catalog.id), sessionDao.importedTemplateExercises.map { it.exerciseId })
        }

    @Test
    fun `historic save rejects a tracking change when other workouts log the exercise`() =
        kotlinx.coroutines.test.runTest {
            val exercise = Exercise(id = "exercise-1", name = "Bench Press", createdAt = now, updatedAt = now)
            val exerciseDao = WorkoutSessionFakeExerciseDao(exercise.toEntity())
            val repository = testRepository(FakeWorkoutSessionDao(), exerciseDao,
                FakeWorkoutTemplateDao(null, emptyList(), emptyList()), WorkoutSessionFixedClock(now))
            val timed = exercise.copy(trackingType = ExerciseTrackingType.DURATION)
            val draft = completedSession(timed, listOf(RecordedSet(id = 1, reps = 1, weightKg = null, duration = 30.seconds)))
            exerciseDao.setsOutsideSession = 2
            assertEquals(AppResult.Error(DomainError.ExerciseError.IncompatibleTrackingType),
                repository.saveHistoricDraft(draft, mapOf(exercise.id to exercise), mapOf(exercise.id to timed), isNew = false))
            assertEquals(listOf(exercise.id to draft.sessionId), exerciseDao.outsideSessionQueries)
            // A rename alone, or sets only in this workout, do not trigger the guard.
            val renamed = exercise.copy(name = "Renamed")
            val renameResult = repository.saveHistoricDraft(completedSession(renamed, listOf(RecordedSet(id = 1, reps = 8, weightKg = 50.0))),
                mapOf(exercise.id to exercise), mapOf(exercise.id to renamed), isNew = false)
            assertNotEquals<AppResult<*>>(AppResult.Error(DomainError.ExerciseError.IncompatibleTrackingType), renameResult)
            exerciseDao.setsOutsideSession = 0
            val ownSetsResult = repository.saveHistoricDraft(draft, mapOf(exercise.id to exercise), mapOf(exercise.id to timed), isNew = false)
            assertNotEquals<AppResult<*>>(AppResult.Error(DomainError.ExerciseError.IncompatibleTrackingType), ownSetsResult)
        }

    @Test
    fun `replacement graphs with duplicate exercise or set orders are rejected before replacing rows`() =
        kotlinx.coroutines.test.runTest {
            val exercise = Exercise(id = "exercise-1", name = "Bench Press", createdAt = now, updatedAt = now)
            val sessionDao = FakeWorkoutSessionDao()
            val repository = testRepository(
                sessionDao,
                WorkoutSessionFakeExerciseDao(exercise.toEntity()),
                FakeWorkoutTemplateDao(null, emptyList(), emptyList()),
                WorkoutSessionFixedClock(now),
            )
            val imported = completedSession(exercise, listOf(RecordedSet(id = 1, reps = 8, weightKg = 50.0)))
            repository.importCompletedSessions(listOf(imported))
            val occurrence = imported.exercises.single()
            val duplicateSets = imported.copy(exercises = listOf(occurrence.copy(sets = listOf(
                RecordedSet(id = 1, reps = 10, weightKg = 60.0),
                RecordedSet(id = 1, reps = 5, weightKg = 40.0),
            ))))
            val duplicateExercises = imported.copy(exercises = listOf(occurrence, occurrence.copy(sessionExerciseId = 8)))

            for (invalid in listOf(duplicateSets, duplicateExercises)) {
                assertEquals(AppResult.Error(DomainError.SessionError.InvalidExerciseOrder), repository.updateSession(invalid))
                assertEquals(
                    AppResult.Error(DomainError.SessionError.InvalidExerciseOrder),
                    repository.saveHistoricDraft(invalid, emptyMap(), emptyMap(), isNew = false),
                )
            }
            assertNull(sessionDao.updatedParentRowId)
            assertEquals(listOf(8), sessionDao.insertedSets.map { it.reps })
        }

    @Test
    fun `repeat aggregate import preserves edited template graph and reports no template change`() =
        kotlinx.coroutines.test.runTest {
            val exercise = Exercise(id = "exercise-1", name = "Bench Press", createdAt = now, updatedAt = now)
            val sessionDao = FakeWorkoutSessionDao()
            val repository = testRepository(
                sessionDao,
                WorkoutSessionFakeExerciseDao(exercise.toEntity()),
                FakeWorkoutTemplateDao(null, emptyList(), emptyList()),
                WorkoutSessionFixedClock(now),
            )
            val template = WorkoutTemplate(
                id = "hevy-template-upper",
                name = "Upper",
                exercises = listOf(ExerciseInTemplate(exercise = exercise, order = 0)),
            )
            assertEquals(
                1,
                assertIs<AppResult.Success<SessionImportResult>>(
                    repository.importCompletedSessionsAndTemplates(emptyList(), listOf(template)),
                ).data.importedTemplates,
            )
            sessionDao.simulateImportedTemplateEdit()

            val repeated = assertIs<AppResult.Success<SessionImportResult>>(
                repository.importCompletedSessionsAndTemplates(emptyList(), listOf(template.copy(name = "New CSV name"))),
            ).data

            assertEquals(0, repeated.importedTemplates)
            assertEquals("User edited template", sessionDao.importedTemplate?.name)
        }

    @Test
    fun `completed replacement preserves parent row and refreshes normalized sets and summary`() =
        kotlinx.coroutines.test.runTest {
            val exercise = Exercise(id = "exercise-1", name = "Bench Press", createdAt = now, updatedAt = now)
            val sessionDao = FakeWorkoutSessionDao()
            val repository = testRepository(
                sessionDao,
                WorkoutSessionFakeExerciseDao(exercise.toEntity()),
                FakeWorkoutTemplateDao(null, emptyList(), emptyList()),
                WorkoutSessionFixedClock(now),
            )
            val imported = completedSession(exercise, listOf(RecordedSet(id = 1, reps = 8, weightKg = 50.0)))
            repository.importCompletedSessions(listOf(imported))

            val result = repository.updateSession(
                imported.copy(
                    exercises = listOf(
                        imported.exercises.single().copy(
                            sets = listOf(
                                RecordedSet(id = 3, reps = 10, weightKg = 60.0),
                                RecordedSet(id = 1, reps = 5, weightKg = 40.0, setType = SetType.PR),
                                RecordedSet(id = 4, reps = 10, weightKg = 20.0, setType = SetType.Warmup),
                            ),
                        ),
                    ),
                ),
            )

            assertIs<AppResult.Success<WorkoutSession>>(result)
            assertEquals(42L, sessionDao.updatedParentRowId)
            assertEquals(listOf(3, 1, 4), sessionDao.insertedSets.map { it.setOrder })
            assertEquals(800.0, sessionDao.summary?.totalVolumeKg)
            assertEquals(3, sessionDao.summary?.totalSets)
            assertEquals(0, sessionDao.summary?.personalRecordsHit)
        }

    @Test
    fun `completed replacement rejects a stale version before replacing child rows`() =
        kotlinx.coroutines.test.runTest {
            val exercise = Exercise(id = "exercise-1", name = "Bench Press", createdAt = now, updatedAt = now)
            val sessionDao = FakeWorkoutSessionDao()
            val repository = testRepository(
                sessionDao,
                WorkoutSessionFakeExerciseDao(exercise.toEntity()),
                FakeWorkoutTemplateDao(null, emptyList(), emptyList()),
                WorkoutSessionFixedClock(now),
            )
            val imported = completedSession(exercise, listOf(RecordedSet(id = 1, reps = 8, weightKg = 50.0)))
            repository.importCompletedSessions(listOf(imported))

            val stored = assertIs<AppResult.Success<WorkoutSession>>(repository.getSessionById(imported.sessionId)).data
            // An unchanged recap must neither advance the version nor write through the notes DAO.
            assertEquals(AppResult.Success(stored), repository.updateSession(stored))
            assertEquals(stored.version, sessionDao.getSessionById(stored.sessionId)?.version)
            val result = repository.updateSession(stored.copy(version = 0))

            assertEquals(AppResult.Error(DomainError.SessionError.VersionConflict), result)
            assertEquals(listOf(8), sessionDao.insertedSets.map { it.reps })
        }

    @Test
    fun `completed replacement rejects non finite set values before writing`() =
        kotlinx.coroutines.test.runTest {
            val exercise = Exercise(id = "exercise-1", name = "Bench Press", createdAt = now, updatedAt = now)
            val sessionDao = FakeWorkoutSessionDao()
            val repository = testRepository(
                sessionDao,
                WorkoutSessionFakeExerciseDao(exercise.toEntity()),
                FakeWorkoutTemplateDao(null, emptyList(), emptyList()),
                WorkoutSessionFixedClock(now),
            )
            val imported = completedSession(exercise, listOf(RecordedSet(id = 1, reps = 8, weightKg = 50.0)))
            repository.importCompletedSessions(listOf(imported))

            val invalid = imported.copy(
                exercises = listOf(
                    imported.exercises.single().copy(sets = listOf(RecordedSet(id = 1, reps = 8, weightKg = Double.NaN))),
                ),
            )

            assertEquals(AppResult.Error(DomainError.SessionError.InvalidWeight), repository.updateSession(invalid))
            assertEquals(listOf(50.0), sessionDao.insertedSets.map { it.weightKg })
        }

    @Test
    fun `historic creation rejects inverted time without replacing an active session`() =
        kotlinx.coroutines.test.runTest {
            val exercise = Exercise(id = "exercise-1", name = "Bench Press", createdAt = now, updatedAt = now)
            val sessionDao = FakeWorkoutSessionDao()
            val repository = testRepository(
                sessionDao,
                WorkoutSessionFakeExerciseDao(exercise.toEntity()),
                FakeWorkoutTemplateDao(null, emptyList(), emptyList()),
                WorkoutSessionFixedClock(now),
            )
            repository.startSession(name = "Active")
            val activeId = repository.getActiveSession()?.sessionId
            val invalidHistoric = completedSession(exercise, listOf(RecordedSet(reps = 5, weightKg = 50.0))).copy(
                sessionId = "historic",
                startedAt = now,
                endedAt = Instant.fromEpochMilliseconds(now.toEpochMilliseconds() - 1),
            )

            assertEquals(
                AppResult.Error(DomainError.SessionError.InvalidTime),
                repository.createHistoricSession(invalidHistoric),
            )
            assertEquals(activeId, repository.getActiveSession()?.sessionId)
        }

    @Test
    fun `reviewed completion accepts an unchanged template whose stored target set count disagrees with its rows`() =
        kotlinx.coroutines.test.runTest {
            val exercise = Exercise(id = "exercise-1", name = "Bench Press", createdAt = now, updatedAt = now)
            val templateEntity = WorkoutTemplateEntity("template-1", "Push Day", null, null, null)
            // Save-as-template for a skipped exercise stores targetSets = 1 beside three default target rows.
            val templateExercise = TemplateExerciseEntity(
                templateId = "template-1",
                exerciseId = exercise.id,
                exerciseOrder = 0,
                targetSets = 1,
                targetReps = 8,
                targetWeightKg = null,
                restBetweenSetsSeconds = 90,
                notes = null,
            )
            val rows = listOf(target(1, "NORMAL", 8, 0), target(2, "NORMAL", 8, 0), target(3, "NORMAL", 8, 0))
            val sessionDao = FakeWorkoutSessionDao()
            val repository = testRepository(
                sessionDao,
                WorkoutSessionFakeExerciseDao(exercise.toEntity()),
                FakeWorkoutTemplateDao(templateEntity, listOf(templateExercise), rows),
                WorkoutSessionFixedClock(now),
            )
            // The template exactly as the read model loads it (target sets derived from rows).
            val loaded = templateEntity.toDomain(
                listOf(templateExercise.toDomain(exercise, rows.map { it.toDomain() })),
            )
            val started = assertIs<AppResult.Success<WorkoutSession>>(
                repository.startSession(templateId = "template-1", name = "Push Day"),
            ).data
            repository.logSet(started.sessionId, 0, RecordedSet(id = 1, reps = 8, weightKg = 60.0))

            val completed = repository.completeReviewedSession(
                started.sessionId, now + 60.seconds, "Push Day", null, template = null, expectedTemplate = loaded,
            )

            assertEquals(SessionStatus.COMPLETED, assertIs<AppResult.Success<WorkoutSession>>(completed).data.status)
        }

    private fun target(order: Int, type: String, reps: Int, exerciseOrder: Int = 1) = TemplateSetTargetEntity(
        templateId = "template-1",
        exerciseOrder = exerciseOrder,
        setOrder = order,
        setType = type,
        targetReps = reps,
    )

    private fun completedSession(exercise: Exercise, sets: List<RecordedSet>) = WorkoutSession(
        sessionId = "imported-session",
        name = "Imported",
        exercises = listOf(
            ExerciseInSession(
                sessionExerciseId = 7,
                exercise = exercise,
                order = 0,
                sets = sets,
            ),
        ),
        startedAt = Instant.fromEpochMilliseconds(0),
        endedAt = now,
        status = SessionStatus.COMPLETED,
        version = 1,
    )
}

/** Template rows plus the plan-day columns template deletion touches, modelled like the Room queries. */
private class InMemoryTemplateDao : WorkoutTemplateDao {
    val templates = mutableMapOf<String, WorkoutTemplateEntity>()
    var exercises = listOf<TemplateExerciseEntity>()
    var targets = listOf<TemplateSetTargetEntity>()
    val planVersions = mutableMapOf<String, Long>()
    var planDays = listOf<app.kinetic.workout.data.local.entity.PlanDayEntity>()
    var writes = 0
        private set

    override fun getAllTemplates(): Flow<List<app.kinetic.workout.data.local.dao.TemplateReadGraph>> = emptyFlow()
    override suspend fun getTemplateNames(): List<String> = templates.values.map { it.name }
    override suspend fun getTemplateById(id: String): WorkoutTemplateEntity? = templates[id]
    override suspend fun getTemplateGraphById(id: String): app.kinetic.workout.data.local.dao.TemplateReadGraph? = null
    override suspend fun getTemplateByName(name: String): WorkoutTemplateEntity? =
        templates.values.firstOrNull { it.name.trim().equals(name.trim(), ignoreCase = true) }
    override suspend fun getExercisesForTemplate(templateId: String) = exercises.filter { it.templateId == templateId }
    override suspend fun getSetTargetsForTemplate(templateId: String) = targets.filter { it.templateId == templateId }
    override suspend fun getCatalogExercise(id: String): ExerciseEntity? = error("unused")
    override suspend fun insertNewCatalogExercises(exercises: List<ExerciseEntity>) = error("unused")
    override suspend fun insertTemplate(template: WorkoutTemplateEntity) {
        check(template.id !in templates)
        writes++
        templates[template.id] = template
    }
    override suspend fun insertExercises(exercises: List<TemplateExerciseEntity>) {
        writes++
        this.exercises = this.exercises.filterNot { old ->
            exercises.any { it.templateId == old.templateId && it.exerciseOrder == old.exerciseOrder }
        } + exercises
    }
    override suspend fun insertSetTargets(setTargets: List<TemplateSetTargetEntity>) {
        writes++
        targets = targets.filterNot { old ->
            setTargets.any { it.templateId == old.templateId && it.exerciseOrder == old.exerciseOrder && it.setOrder == old.setOrder }
        } + setTargets
    }
    override suspend fun deleteExercisesForTemplate(templateId: String) {
        writes++
        exercises = exercises.filterNot { it.templateId == templateId }
    }
    override suspend fun deleteSetTargetsForTemplate(templateId: String) {
        writes++
        targets = targets.filterNot { it.templateId == templateId }
    }
    override suspend fun updateTemplate(id: String, name: String, description: String?, estimatedDurationSeconds: Long?, notes: String?) {
        writes++
        templates[id]?.let { templates[id] = it.copy(name = name, description = description, notes = notes) }
    }
    override suspend fun deleteTemplate(template: WorkoutTemplateEntity) {
        writes++
        templates.remove(template.id)
        exercises = exercises.filterNot { it.templateId == template.id }
        targets = targets.filterNot { it.templateId == template.id }
    }
    override suspend fun advancePlanVersionsReferencingTemplate(templateId: String) {
        planDays.filter { it.templateId == templateId }.map { it.planId }.toSet().forEach { planId ->
            planVersions[planId] = planVersions.getValue(planId) + 1
        }
    }
    override suspend fun clearPlanDayTemplateReferences(templateId: String) {
        planDays = planDays.map { if (it.templateId == templateId) it.copy(templateId = null) else it }
    }
}

private class WorkoutSessionFixedClock(private val instant: Instant) : ClockProvider {
    override fun now(): Instant = instant
}

private fun testRepository(
    sessionDao: WorkoutSessionDao,
    exerciseDao: ExerciseDao,
    templateDao: WorkoutTemplateDao,
    clockProvider: ClockProvider,
): WorkoutSessionRepositoryImpl {
    if (sessionDao is FakeWorkoutSessionDao) sessionDao.exerciseLookup = { exerciseDao.getExerciseById(it) }
    return WorkoutSessionRepositoryImpl(sessionDao, exerciseDao, templateDao, clockProvider)
}

private class FakeWorkoutTemplateDao(
    private var template: WorkoutTemplateEntity? = null,
    private val exercises: List<TemplateExerciseEntity> = emptyList(),
    private var setTargets: List<TemplateSetTargetEntity> = emptyList(),
) : WorkoutTemplateDao {
    override suspend fun getCatalogExercise(id: String): ExerciseEntity? = error("unused")
    override suspend fun insertNewCatalogExercises(exercises: List<ExerciseEntity>) = error("unused")
    override fun getAllTemplates(): Flow<List<app.kinetic.workout.data.local.dao.TemplateReadGraph>> = emptyFlow()
    override suspend fun getTemplateNames(): List<String> = listOfNotNull(template?.name)

    override suspend fun getTemplateById(id: String): WorkoutTemplateEntity? = template?.takeIf { it.id == id }
    override suspend fun getTemplateGraphById(id: String): app.kinetic.workout.data.local.dao.TemplateReadGraph? = null

    override suspend fun getTemplateByName(name: String): WorkoutTemplateEntity? =
        template?.takeIf { it.name.equals(name, ignoreCase = true) }

    override suspend fun getExercisesForTemplate(templateId: String): List<TemplateExerciseEntity> =
        exercises.filter { it.templateId == templateId }

    override suspend fun getSetTargetsForTemplate(templateId: String): List<TemplateSetTargetEntity> =
        setTargets.filter { it.templateId == templateId }

    override suspend fun insertTemplate(template: WorkoutTemplateEntity) = error("unused")

    override suspend fun insertExercises(exercises: List<TemplateExerciseEntity>) = error("unused")

    override suspend fun insertSetTargets(setTargets: List<TemplateSetTargetEntity>) = error("unused")

    override suspend fun deleteExercisesForTemplate(templateId: String) = error("unused")

    override suspend fun deleteSetTargetsForTemplate(templateId: String) = error("unused")

    override suspend fun updateTemplate(
        id: String,
        name: String,
        description: String?,
        estimatedDurationSeconds: Long?,
        notes: String?,
    ) = error("unused")

    override suspend fun deleteTemplate(template: WorkoutTemplateEntity) = error("unused")
    override suspend fun advancePlanVersionsReferencingTemplate(templateId: String) = error("unused")
    override suspend fun clearPlanDayTemplateReferences(templateId: String) = error("unused")

    fun setTargets(targets: List<TemplateSetTargetEntity>) {
        setTargets = targets
    }

    fun deleteSource() {
        template = null
    }
}

private class WorkoutSessionFakeExerciseDao(
    vararg entities: ExerciseEntity,
) : ExerciseDao {
    private val entities = entities.toList()
    override fun getAllExercises(): Flow<List<ExerciseEntity>> = emptyFlow()
    override suspend fun getExercisesSnapshot(): List<ExerciseEntity> = entities

    override suspend fun getExerciseById(id: String): ExerciseEntity? = entities.firstOrNull { it.id == id }

    override suspend fun getExerciseCount(): Int = error("unused")

    override suspend fun getExerciseIds(): List<String> = entities.map { it.id }

    override suspend fun searchExercises(query: String): List<ExerciseEntity> = error("unused")

    override suspend fun insertExerciseRaw(exercise: ExerciseEntity) = error("unused")
    override suspend fun advanceSessionVersions(exerciseId: String) = Unit

    override suspend fun insertExercisesRaw(exercises: List<ExerciseEntity>) = error("unused")

    override suspend fun replaceSessionExerciseReferencesRaw(sourceExerciseId: String, targetExerciseId: String) = error("unused")

    override suspend fun replaceTemplateExerciseReferences(sourceExerciseId: String, targetExerciseId: String) = error("unused")

    override suspend fun countSessionsContainingBoth(sourceExerciseId: String, targetExerciseId: String): Int = error("unused")

    override suspend fun countTemplatesContainingBoth(sourceExerciseId: String, targetExerciseId: String): Int = error("unused")

    override suspend fun countRecordedSets(exerciseId: String): Int = error("unused")

    var setsOutsideSession = 0
    val outsideSessionQueries = mutableListOf<Pair<String, String>>()
    override suspend fun countRecordedSetsOutsideSession(exerciseId: String, sessionId: String): Int {
        outsideSessionQueries += exerciseId to sessionId
        return setsOutsideSession
    }

    override suspend fun deleteExerciseByIdRaw(exerciseId: String) = error("unused")

    override suspend fun updateAliasesRaw(exerciseId: String, aliasesJson: String, updatedAt: Instant) = error("unused")

    override suspend fun deleteExercise(exercise: ExerciseEntity) = error("unused")
}

private class FakeWorkoutSessionDao : WorkoutSessionDao {
    override suspend fun upsertHistoricExercise(exercise: ExerciseEntity) = error("unused")

    override suspend fun getActiveSessionGraph() = getActiveSession()?.let { getSessionGraph(it.sessionId) }
    var exerciseLookup: suspend (String) -> ExerciseEntity? = { null }
    override suspend fun getSessionGraph(sessionId: String): app.kinetic.workout.data.local.dao.SessionReadGraph? {
        val parent = getSessionById(sessionId) ?: return null
        return app.kinetic.workout.data.local.dao.SessionReadGraph(parent, exercises.map { row ->
            app.kinetic.workout.data.local.dao.SessionExerciseReadGraph(
                row, checkNotNull(exerciseLookup(row.exerciseId)), getSetsForExercise(row.id), getPlannedSetTargetsForExercise(row.id),
            )
        })
    }
    override suspend fun advanceVersion(sessionId: String) { session = session?.copy(version = session!!.version + 1) }
    override suspend fun advanceVersionForOccurrence(occurrenceId: Long) {
        exercises.firstOrNull { it.id == occurrenceId }?.let { advanceVersion(it.sessionId) }
    }
    override suspend fun advanceVersionsForDefinition(exerciseId: String) {
        if (exercises.any { it.exerciseId == exerciseId }) advanceVersion(session!!.sessionId)
    }
    override suspend fun updateSessionPhotos(sessionId: String, photos: String): Int {
        session = session?.copy(photoUris = photos, version = session!!.version + 1)
        return if (session == null) 0 else 1
    }
    override suspend fun updateReviewedNameRaw(sessionId: String, name: String) { session = session?.copy(name = name) }
    override suspend fun deleteReviewedTemplateExercises(templateId: String) { importedTemplateExercises = emptyList() }
    override suspend fun deleteReviewedTemplateTargets(templateId: String) { importedTemplateTargets = emptyList() }
    val defaultRestWrites = mutableMapOf<String, Int>()
    private var session: WorkoutSessionEntity? = null
    private var exercises: List<SessionExerciseEntity> = emptyList()
    private var plannedTargets: List<SessionPlannedSetTargetEntity> = emptyList()
    private var nextExerciseId = 1L
    var insertedSets: List<RecordedSetEntity> = emptyList()
        private set
    var updatedParentRowId: Long? = null
        private set
    var summary: SessionSummaryEntity? = null
        private set
    var atomicSwapCalls: Int = 0
        private set

    fun simulateImportedTemplateEdit() {
        importedTemplate = importedTemplate?.copy(name = "User edited template")
    }
    var importedTemplate: WorkoutTemplateEntity? = null
        private set
    var importedTemplateExercises: List<TemplateExerciseEntity> = emptyList()
        private set
    var importedTemplateTargets: List<TemplateSetTargetEntity> = emptyList()
        private set
    override suspend fun getActiveSession(): WorkoutSessionEntity? = session?.takeIf { it.status == SessionStatus.IN_PROGRESS.name }

    override fun getActiveSessionFlow(): Flow<app.kinetic.workout.data.local.dao.SessionReadGraph?> = emptyFlow()

    override suspend fun completedPlanSessions(): List<CompletedPlanSession> = emptyList()
    override suspend fun completedActivity(): List<WorkoutActivity> = emptyList()
    override fun observeActiveSessionHeader(): Flow<app.kinetic.workout.data.local.dao.ActiveSessionHeaderRow?> = emptyFlow()

    override fun observeCompletedHistoryTrigger(): Flow<Int> = emptyFlow()

    override suspend fun getSessionById(sessionId: String): WorkoutSessionEntity? = session?.takeIf { it.sessionId == sessionId }

    override fun observeHistoryGraphs(
        start: Instant?, end: Instant?, templateId: String?, status: String?,
        search: String?, limit: Int, offset: Int,
    ): Flow<List<app.kinetic.workout.data.local.dao.SessionReadGraph>> = emptyFlow()

    override suspend fun getHistoryGraphs(
        start: Instant?, end: Instant?, templateId: String?, status: String?,
        search: String?, limit: Int, offset: Int,
    ): List<app.kinetic.workout.data.local.dao.SessionReadGraph> = emptyList()

    override suspend fun getCompletedSessionGraphsForExercise(
        exerciseId: String,
    ): List<app.kinetic.workout.data.local.dao.SessionReadGraph> = emptyList()

    override suspend fun getSessionsInRange(start: Instant, end: Instant): List<WorkoutSessionEntity> = emptyList()

    override suspend fun getExercisesForSession(sessionId: String): List<SessionExerciseEntity> =
        if (session?.sessionId == sessionId) exercises else emptyList()

    override suspend fun getSessionExerciseByOrder(sessionId: String, exerciseOrder: Int): SessionExerciseEntity? =
        getExercisesForSession(sessionId).find { it.exerciseOrder == exerciseOrder }

    override suspend fun getSetsForExercise(exerciseId: Long): List<RecordedSetEntity> =
        insertedSets.filter { it.sessionExerciseId == exerciseId }.sortedBy { it.setOrder }

    override suspend fun getSetsForSession(sessionId: String): List<RecordedSetEntity> {
        val exerciseIds = getExercisesForSession(sessionId).mapTo(HashSet()) { it.id }
        return insertedSets.filter { it.sessionExerciseId in exerciseIds }.sortedBy { it.setOrder }
    }

    override suspend fun getOtherSetsVolumeSum(sessionId: String, occurrenceId: Long, setOrder: Int): Double =
        getSetsForSession(sessionId)
            .filterNot { it.sessionExerciseId == occurrenceId && it.setOrder == setOrder }
            .sumOf { (it.weightKg ?: 0.0) * it.reps }

    override suspend fun getPlannedSetTargetsForExercise(exerciseId: Long): List<SessionPlannedSetTargetEntity> =
        plannedTargets.filter { it.sessionExerciseId == exerciseId }.sortedBy { it.setOrder }

    override suspend fun getPlannedSetTargetsForSession(sessionId: String): List<SessionPlannedSetTargetEntity> {
        val exerciseIds = getExercisesForSession(sessionId).mapTo(HashSet()) { it.id }
        return plannedTargets.filter { it.sessionExerciseId in exerciseIds }.sortedBy { it.setOrder }
    }

    override suspend fun getLastSetsForExercise(exerciseId: String): List<RecordedSetEntity> = error("unused")

    override suspend fun getLastExerciseNotes(exerciseId: String): String? = error("unused")

    override suspend fun getLastExerciseNotes(exerciseIds: List<String>): List<app.kinetic.workout.data.local.dao.ExerciseNotes> = error("unused")

    override suspend fun updateExerciseNotesRaw(sessionId: String, exerciseOrder: Int, notes: String?): Int = error("unused")

    override suspend fun updateExerciseNotesByIdRaw(sessionId: String, occurrenceId: Long, notes: String?): Int {
        if (exercises.none { it.sessionId == sessionId && it.id == occurrenceId }) return 0
        exercises = exercises.map { if (it.sessionId == sessionId && it.id == occurrenceId) it.copy(notes = notes) else it }
        return 1
    }
    override suspend fun updateExerciseRestRaw(sessionId: String, occurrenceId: Long, seconds: Int): Int {
        if (exercises.none { it.sessionId == sessionId && it.id == occurrenceId }) return 0
        exercises = exercises.map { if (it.sessionId == sessionId && it.id == occurrenceId) it.copy(restBetweenSetsSeconds = seconds.toLong()) else it }
        return 1
    }
    override suspend fun updateExerciseDefaultRestRaw(exerciseId: String, seconds: Int) { defaultRestWrites[exerciseId] = seconds }

    override suspend fun upsertSession(session: WorkoutSessionEntity): Long {
        this.session = session
        return 1
    }

    override suspend fun updateSessionEntity(session: WorkoutSessionEntity): Int {
        if (this.session?.rowId != session.rowId) return 0
        this.session = session
        updatedParentRowId = session.rowId
        return 1
    }

    override suspend fun insertSession(session: WorkoutSessionEntity): Long {
        this.session = session
        return 1
    }

    override suspend fun insertExercisesRaw(exercises: List<SessionExerciseEntity>) {
        exercises.forEach { insertExerciseRaw(it) }
    }

    override suspend fun insertExerciseRaw(exercise: SessionExerciseEntity): Long {
        val id = exercise.id.takeIf { it > 0 } ?: nextExerciseId++
        exercises = exercises + exercise.copy(id = id)
        return id
    }

    override suspend fun insertSetsRaw(sets: List<RecordedSetEntity>) {
        insertedSets = (insertedSets.filterNot { existing ->
            sets.any { it.sessionExerciseId == existing.sessionExerciseId && it.setOrder == existing.setOrder }
        } + sets)
    }

    override suspend fun insertPlannedSetTargetsRaw(targets: List<SessionPlannedSetTargetEntity>) {
        plannedTargets = plannedTargets + targets
    }

    private val importedExercises = mutableMapOf<String, ExerciseEntity>()
    override suspend fun getExerciseForImport(exerciseId: String): ExerciseEntity? =
        importedExercises[exerciseId] ?: exerciseLookup(exerciseId)

    override suspend fun insertExerciseForImport(exercise: ExerciseEntity) {
        importedExercises[exercise.id] = exercise
    }

    override suspend fun insertSessionForImport(session: WorkoutSessionEntity) {
        this.session = session.copy(rowId = 42)
    }

    override suspend fun insertSessionExerciseForImport(exercise: SessionExerciseEntity): Long = insertExerciseRaw(exercise)

    override suspend fun insertSetsForImport(sets: List<RecordedSetEntity>) = insertSetsRaw(sets)

    override suspend fun insertSummaryForImport(summary: SessionSummaryEntity) {
        this.summary = summary
    }

    override suspend fun getTemplateForImport(templateId: String): WorkoutTemplateEntity? =
        importedTemplate?.takeIf { it.id == templateId }

    override suspend fun insertTemplateForImport(template: WorkoutTemplateEntity) {
        importedTemplate = template
    }
    override suspend fun insertTemplateExercisesForImport(exercises: List<TemplateExerciseEntity>) {
        importedTemplateExercises = exercises
    }
    override suspend fun insertTemplateSetTargetsForImport(targets: List<TemplateSetTargetEntity>) {
        importedTemplateTargets = targets
    }
    override suspend fun deleteExercisesForSessionRaw(sessionId: String): Int {
        val removedIds = exercises.filter { it.sessionId == sessionId }.mapTo(hashSetOf()) { it.id }
        exercises = exercises.filterNot { it.sessionId == sessionId }
        insertedSets = insertedSets.filterNot { it.sessionExerciseId in removedIds }
        plannedTargets = plannedTargets.filterNot { it.sessionExerciseId in removedIds }
        return removedIds.size
    }

    override suspend fun deleteExerciseByOrderRaw(sessionId: String, exerciseOrder: Int): Int = error("unused")

    override suspend fun swapExerciseAtomically(
        sessionId: String,
        oldExerciseOrder: Int,
        replacement: SessionExerciseEntity,
    ): Boolean {
        val oldExercise = exercises.find { it.sessionId == sessionId && it.exerciseOrder == oldExerciseOrder }
            ?: return false
        atomicSwapCalls++
        insertedSets = insertedSets.filterNot { it.sessionExerciseId == oldExercise.id }
        plannedTargets = plannedTargets.filterNot { it.sessionExerciseId == oldExercise.id }
        exercises = exercises.filterNot { it.id == oldExercise.id }
        insertExercise(replacement)
        return true
    }

    override suspend fun updateExerciseOrderRaw(exerciseRowId: Long, newOrder: Int) = error("unused")

    fun setLegacySupersetGroup(group: Int) {
        exercises = exercises.map { it.copy(supersetGroup = group) }
    }

    override suspend fun moveExerciseOrdersToTemporaryValuesRaw(sessionId: String) = error("unused")

    fun setExerciseOrder(exerciseId: Long, order: Int) {
        exercises = exercises.map { if (it.id == exerciseId) it.copy(exerciseOrder = order) else it }
    }

    override suspend fun deleteSetsForExerciseRaw(exerciseId: Long): Int = error("unused")

    override suspend fun deleteSetRaw(exerciseId: Long, setOrder: Int): Int {
        val previousSize = insertedSets.size
        insertedSets = insertedSets.filterNot {
            it.sessionExerciseId == exerciseId && it.setOrder == setOrder
        }
        return previousSize - insertedSets.size
    }

    override suspend fun completeSession(
        sessionId: String,
        endedAt: Instant?,
        status: String,
        notes: String?,
        version: Long,
        currentVersion: Long,
    ): Int {
        val current = session ?: return 0
        if (current.sessionId != sessionId || current.version != currentVersion) return 0
        session = current.copy(
            endedAt = endedAt,
            status = status,
            notes = notes,
            version = version,
        )
        return 1
    }

    override suspend fun updateSessionNotes(
        sessionId: String,
        notes: String?,
        version: Long,
        currentVersion: Long,
    ): Int = error("unused")

    override suspend fun upsertSummary(summary: SessionSummaryEntity) {
        this.summary = summary
    }

    override suspend fun deleteSession(session: WorkoutSessionEntity) = error("unused")
}
