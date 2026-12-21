package app.kinetic.workout.data.repository

import android.content.Context
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.data.local.database.KineticDatabase
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInTemplate
import app.kinetic.workout.domain.model.WorkoutPlan
import app.kinetic.workout.domain.model.WorkoutPlanDay
import app.kinetic.workout.domain.model.WorkoutTemplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.Instant
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlanStaleWritePersistenceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var database: KineticDatabase
    private val first get() = WorkoutPlanRepositoryImpl(database.workoutPlanDao(), database.workoutTemplateDao(), database.exerciseDao())
    private val second get() = WorkoutPlanRepositoryImpl(database.workoutPlanDao(), database.workoutTemplateDao(), database.exerciseDao())

    @Before
    fun setUp() {
        context.deleteDatabase(DATABASE_NAME)
        database = openDatabase()
    }

    @After
    fun tearDown() {
        database.close()
        context.deleteDatabase(DATABASE_NAME)
    }

    @Test
    fun competingEditsRejectStaleSaveWithoutReplacingDays() = runBlocking {
        val original = WorkoutPlan(id = "plan", name = "Original", days = listOf(WorkoutPlanDay(1, "Day")))
        assertTrue(first.createPlan(original) is AppResult.Success)
        val snapshotA = (first.getPlanById(original.id) as AppResult.Success).data
        val snapshotB = (second.getPlanById(original.id) as AppResult.Success).data

        assertTrue(first.updatePlan(snapshotA.copy(name = "First", days = listOf(WorkoutPlanDay(1, "First day")), version = 1)) is AppResult.Success)
        assertEquals(
            AppResult.Error(DomainError.PlanError.VersionConflict),
            second.updatePlan(snapshotB.copy(name = "Second", days = emptyList(), version = 1)),
        )
        assertEquals("First", (second.getPlanById(original.id) as AppResult.Success).data.name)
        assertEquals(listOf("First day"), database.workoutPlanDao().getDaysForPlan(original.id).map { it.label })
        assertEquals(1L, database.workoutPlanDao().getPlanById(original.id)?.version)
        val accepted = (first.getPlanById(original.id) as AppResult.Success).data
        reopenDatabase()
        assertEquals(accepted, (second.getPlanById(original.id) as AppResult.Success).data)

        val fresh = (second.getPlanById(original.id) as AppResult.Success).data
        assertTrue(second.updatePlan(fresh.copy(name = "Retried", version = 2)) is AppResult.Success)
        assertEquals(2L, database.workoutPlanDao().getPlanById(original.id)?.version)
        val retried = (second.getPlanById(original.id) as AppResult.Success).data
        reopenDatabase()
        assertEquals(retried, (first.getPlanById(original.id) as AppResult.Success).data)
    }

    @Test
    fun archiveThenStaleEditorSavePreservesArchiveAndVersion() = runBlocking {
        val original = WorkoutPlan(id = "plan", name = "Original", days = listOf(WorkoutPlanDay(1, "Day")))
        assertTrue(first.createPlan(original) is AppResult.Success)
        val editorSnapshot = (first.getPlanById(original.id) as AppResult.Success).data
        val archiveSnapshot = (second.getPlanById(original.id) as AppResult.Success).data
        val archivedAt = Instant.parse("2026-10-03T12:00:00Z")

        assertTrue(second.updatePlan(archiveSnapshot.copy(archivedAt = archivedAt, version = 1)) is AppResult.Success)
        assertEquals(
            AppResult.Error(DomainError.PlanError.VersionConflict),
            first.updatePlan(editorSnapshot.copy(name = "Stale edit", days = emptyList(), version = 1)),
        )
        val stored = (first.getPlanById(original.id) as AppResult.Success).data
        assertEquals("Original", stored.name)
        assertEquals(archivedAt, stored.archivedAt)
        assertEquals(1L, stored.version)
        assertEquals(listOf("Day"), stored.days.map { it.label })
        reopenDatabase()
        assertEquals(stored, (second.getPlanById(original.id) as AppResult.Success).data)
    }

    @Test
    fun deletingTemplateClearsPlanDayReferenceAndRejectsStaleEditorSave() = runBlocking {
        val templates = WorkoutTemplateRepositoryImpl(database.workoutTemplateDao(), database.exerciseDao())
        val template = WorkoutTemplate(id = "template", name = "Routine")
        assertTrue(templates.createTemplate(template) is AppResult.Success)
        val original = WorkoutPlan(id = "plan", name = "Original", days = listOf(WorkoutPlanDay(1, "Day", template)))
        assertTrue(first.createPlan(original) is AppResult.Success)
        assertTrue(first.createPlan(WorkoutPlan(id = "other", name = "Other", days = listOf(WorkoutPlanDay(1, "Rest")))) is AppResult.Success)
        val editorSnapshot = (first.getPlanById(original.id) as AppResult.Success).data

        assertTrue(templates.deleteTemplate(template.id) is AppResult.Success)

        assertEquals(listOf<String?>(null), database.workoutPlanDao().getDaysForPlan(original.id).map { it.templateId })
        assertEquals(1L, database.workoutPlanDao().getPlanById(original.id)?.version)
        assertEquals(0L, database.workoutPlanDao().getPlanById("other")?.version)
        assertEquals(
            AppResult.Error(DomainError.PlanError.VersionConflict),
            first.updatePlan(editorSnapshot.copy(name = "Stale edit", version = 1)),
        )
        val fresh = (second.getPlanById(original.id) as AppResult.Success).data
        assertEquals(null, fresh.days.single().template)
        assertTrue(second.updatePlan(fresh.copy(name = "Retried", version = 2)) is AppResult.Success)
        assertEquals(listOf<String?>(null), database.workoutPlanDao().getDaysForPlan(original.id).map { it.templateId })
    }

    @Test
    fun routineAndItsNewTemplatesAreSavedTogetherOrNotAtAll() = runBlocking {
        val exercise = Exercise(id = "bench", name = "Bench Press")
        assertTrue(ExerciseRepositoryImpl(database.exerciseDao()).createExercise(exercise) is AppResult.Success)
        val template = WorkoutTemplate(id = "new", name = "New", exercises = listOf(ExerciseInTemplate(exercise, order = 1)))
        val plan = WorkoutPlan(id = "plan", name = "Routine", days = listOf(WorkoutPlanDay(1, template = template)))

        assertTrue(first.createPlanWithNewTemplates(plan, listOf(template)) is AppResult.Success)
        val stored = (first.getPlanById(plan.id) as AppResult.Success).data.days.single().template
        assertEquals(template.exercises.single().setTargets, stored?.exercises?.single()?.setTargets)

        // The plan id is taken, so the last insert of the transaction fails after its template was written.
        val orphan = template.copy(id = "orphan", name = "Orphan")
        val clash = plan.copy(name = "Clash", days = listOf(WorkoutPlanDay(1, template = orphan)))
        assertTrue(first.createPlanWithNewTemplates(clash, listOf(orphan)) is AppResult.Error)
        assertEquals(null, database.workoutTemplateDao().getTemplateById("orphan"))

        val missing = plan.copy(id = "missing", name = "Missing", days = listOf(WorkoutPlanDay(1, template = orphan), WorkoutPlanDay(2, template = template.copy(id = "gone"))))
        assertEquals(AppResult.Error(DomainError.TemplateError.NotFound), first.createPlanWithNewTemplates(missing, listOf(orphan)))
        assertEquals(null, database.workoutTemplateDao().getTemplateById("orphan"))
        assertEquals(null, database.workoutPlanDao().getPlanById("missing"))
    }

    private fun openDatabase() = Room.databaseBuilder<KineticDatabase>(context, DATABASE_NAME)
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .build()

    private fun reopenDatabase() {
        database.close()
        database = openDatabase()
    }

    private companion object { const val DATABASE_NAME = "kinetic_plan_stale_write.db" }
}
