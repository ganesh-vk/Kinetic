package app.kinetic.workout.data.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.kinetic.workout.application.UserDataWriteCoordinator
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.data.local.database.DatabaseFactory
import app.kinetic.workout.data.local.database.KineticDatabase
import app.kinetic.workout.data.mapper.toEntity
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInTemplate
import app.kinetic.workout.domain.model.WorkoutTemplate
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import kotlinx.datetime.Instant
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TemplateTransferPersistenceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private var database: KineticDatabase? = null

    @Before fun setUp() { context.deleteDatabase(DATABASE_NAME) }

    @After fun tearDown() {
        database?.close()
        context.deleteDatabase(DATABASE_NAME)
    }

    @Test
    fun standaloneImportKeepsExistingTemplateAndTargets() = runBlocking {
        val db = DatabaseFactory(context).create().also { database = it }
        // Millisecond timestamps match the stored row that the final equality check reads back.
        val exercise = Exercise("custom-exercise", "Custom lift", createdAt = NOW, updatedAt = NOW)
        db.exerciseDao().insertExercise(exercise.toEntity())
        val original = WorkoutTemplate(
            "existing-template", "Workout", exercises = listOf(
                ExerciseInTemplate(exercise, order = 0, targetSets = 1, targetReps = 6, targetWeightKg = 42.5),
            ),
        )
        val templates = WorkoutTemplateRepositoryImpl(db.workoutTemplateDao(), db.exerciseDao())
        assertTrue(templates.createTemplate(original) is AppResult.Success)
        val transfer = TemplateTransferRepositoryImpl(
            db, db.workoutTemplateDao(), db.exerciseDao(), UserDataWriteCoordinator(),
        )
        val file = (transfer.export(original) as AppResult.Success).data
        val preview = (transfer.preview(file) as AppResult.Success).data
        assertEquals("Workout (Imported)", preview.importedName)
        assertEquals(listOf("Custom lift"), preview.exerciseNames)
        val name = (transfer.import(preview) as AppResult.Success).data
        assertEquals(preview.importedName, name)
        val imported = templates.getAllTemplates().first().single { it.name == name }
        assertNotEquals(original.id, imported.id)
        assertEquals(6, imported.exercises.single().setTargets.single().targetReps)
        assertEquals(42.5, imported.exercises.single().targetWeightKg)
        assertEquals(original, (templates.getTemplateById(original.id) as AppResult.Success).data)
        assertTrue(transfer.preview("{}").let { it is AppResult.Error })
    }

    @Test
    fun importsMissingCustomDefinitionWithFreshId() = runBlocking {
        val db = DatabaseFactory(context).create().also { database = it }
        val original = WorkoutTemplate(
            "external-template", "Outside workout", exercises = listOf(
                ExerciseInTemplate(
                    Exercise("external-exercise", "External lift", description = "Custom movement"),
                    order = 0, targetSets = 1, targetReps = 12,
                ),
            ),
        )
        val transfer = TemplateTransferRepositoryImpl(
            db, db.workoutTemplateDao(), db.exerciseDao(), UserDataWriteCoordinator(),
        )
        val file = (transfer.export(original) as AppResult.Success).data
        val preview = (transfer.preview(file) as AppResult.Success).data
        assertEquals("Outside workout", preview.importedName)
        assertTrue(transfer.import(preview) is AppResult.Success)

        val imported = WorkoutTemplateRepositoryImpl(db.workoutTemplateDao(), db.exerciseDao())
            .getAllTemplates().first().single()
        assertNotEquals(original.id, imported.id)
        assertNotEquals("external-exercise", imported.exercises.single().exercise.id)
        assertEquals("Custom movement", imported.exercises.single().exercise.description)
        assertEquals(12, imported.exercises.single().setTargets.single().targetReps)
    }

    @Test
    fun previewedNameTakenBeforeConfirmationDoesNotImport() = runBlocking {
        val db = DatabaseFactory(context).create().also { database = it }
        val exercise = Exercise("source-exercise", "Lift")
        val original = WorkoutTemplate(
            "source-template", "Routine", exercises = listOf(ExerciseInTemplate(exercise, order = 0)),
        )
        val transfer = TemplateTransferRepositoryImpl(
            db, db.workoutTemplateDao(), db.exerciseDao(), UserDataWriteCoordinator(),
        )
        val preview = (transfer.preview((transfer.export(original) as AppResult.Success).data) as AppResult.Success).data
        val templates = WorkoutTemplateRepositoryImpl(db.workoutTemplateDao(), db.exerciseDao())
        assertTrue(templates.createTemplate(WorkoutTemplate("new-template", preview.importedName)) is AppResult.Success)
        val exercisesBefore = db.exerciseDao().getExercisesSnapshot()

        assertEquals(AppResult.Error(DomainError.TemplateError.AlreadyExists), transfer.import(preview))
        assertEquals(1, templates.getAllTemplates().first().size)
        assertEquals(exercisesBefore, db.exerciseDao().getExercisesSnapshot())
    }

    companion object {
        private const val DATABASE_NAME = "kinetic_v1.db"
        private val NOW = Instant.parse("2026-10-03T08:00:00Z")
    }
}
