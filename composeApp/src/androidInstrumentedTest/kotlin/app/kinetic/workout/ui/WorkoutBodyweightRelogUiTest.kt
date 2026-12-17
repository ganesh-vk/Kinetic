package app.kinetic.workout.ui

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import app.kinetic.workout.core.display.kgToDisplay
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.time.ClockProvider
import app.kinetic.workout.data.local.database.KineticDatabase
import app.kinetic.workout.data.local.entity.BodyweightEntryEntity
import app.kinetic.workout.data.mapper.toEntity
import app.kinetic.workout.data.repository.ExerciseRepositoryImpl
import app.kinetic.workout.data.repository.UserRepositoryImpl
import app.kinetic.workout.data.repository.WorkoutSessionRepositoryImpl
import app.kinetic.workout.domain.model.Equipment
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.usecase.UserUseCases
import app.kinetic.workout.domain.usecase.user.GetUserUseCase
import app.kinetic.workout.domain.usecase.user.ObserveUserUseCase
import app.kinetic.workout.domain.usecase.user.SaveUserUseCase
import app.kinetic.workout.domain.usecase.user.UpdatePreferencesUseCase
import app.kinetic.workout.presentation.workout.ActiveWorkoutScreenModel
import app.kinetic.workout.presentation.workout.ExerciseInSessionUi
import app.kinetic.workout.timer.TimerServiceManager
import app.kinetic.workout.ui.components.ExerciseSection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.Instant
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Production model, real Room deletion/logging and the same callbacks as ActiveWorkoutScreen. */
class WorkoutBodyweightRelogUiTest {
    @get:Rule val compose = createComposeRule()
    private var database: KineticDatabase? = null
    private var model: ActiveWorkoutScreenModel? = null
    private val visible = mutableStateOf(true)

    @After fun tearDown() {
        compose.runOnUiThread { model?.onDispose() }
        database?.close()
    }

    @Test fun weightedKilogramsRetainSnapshotAcrossUncheckReopenAndActualRemoval() = checkRelog(WeightUnit.KG, false)
    @Test fun weightedPoundsRetainSnapshotAcrossUncheckReopenAndActualRemoval() = checkRelog(WeightUnit.LBS, false)
    @Test fun ordinaryKilogramsRetainSnapshotAcrossUncheckReopenAndActualRemoval() = checkRelog(WeightUnit.KG, true)
    @Test fun ordinaryPoundsRetainSnapshotAcrossUncheckReopenAndActualRemoval() = checkRelog(WeightUnit.LBS, true)

    @Suppress("LongMethod") // End-to-end snapshot lifetime, real deletion, saved-state restore and order reuse.
    private fun checkRelog(unit: WeightUnit, ordinary: Boolean) {
        val selectedUnit = mutableStateOf(unit)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder<KineticDatabase>(context).setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(Dispatchers.IO).build().also { database = it }
        val clock = object : ClockProvider { override fun now() = NOW }
        val sessions = WorkoutSessionRepositoryImpl(db.workoutSessionDao(), db.exerciseDao(), db.workoutTemplateDao(), clock,
            bodyweightDao = db.bodyweightEntryDao())
        val users = UserRepositoryImpl(db.userDao(), clock)
        val exercise = Exercise(if (ordinary) "plain" else "builtin-weighted-pull-up", "Body",
            equipment = setOf(Equipment.BODYWEIGHT), defaultRestSeconds = 0)
        val added = if (ordinary) 0.0 else 20.0
        runBlocking {
            db.exerciseDao().insertExercise(exercise.toEntity())
            val session = (sessions.startSession(name = "Body") as AppResult.Success).data
            assertTrue(sessions.addExerciseToSession(session.sessionId, exercise.id, 0) is AppResult.Success)
            assertTrue(sessions.logSet(session.sessionId, 0, RecordedSet(id = 1, reps = 8, weightKg = 80.0 + added, bodyweightKg = 80.0)) is AppResult.Success)
            db.bodyweightEntryDao().insertEntry(BodyweightEntryEntity("weight", NOW, 90.0, null))
        }
        lateinit var screenModel: ActiveWorkoutScreenModel
        compose.runOnUiThread {
            screenModel = ActiveWorkoutScreenModel(sessions, ExerciseRepositoryImpl(db.exerciseDao()), NoopBodyweightTimer(),
                UserUseCases(GetUserUseCase(users), ObserveUserUseCase(users), SaveUserUseCase(users), UpdatePreferencesUseCase(users)))
            model = screenModel
        }
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            val state = screenModel.uiState.collectAsState().value
            if (visible.value) state.session?.exercises?.singleOrNull()?.let { occurrence ->
                MaterialTheme {
                    ExerciseSection(ExerciseInSessionUi(occurrence), onLogSet = { _, _, _, _, _ -> },
                        onSwapExercise = {}, onAddExercise = {}, onUpdateNotes = {}, unitSystem = selectedUnit.value,
                        retainedInputs = screenModel.retainedSetInputs(occurrence.sessionExerciseId, occurrence.exercise.id),
                        retainedStructure = screenModel.retainedSetStructure(occurrence.sessionExerciseId),
                        onStructureChanged = { screenModel.retainSetStructure(occurrence.sessionExerciseId, it) },
                        onSetsChanged = { order, inputs -> screenModel.retainSetInputs(order, inputs) },
                        onRetainInputs = screenModel::retainSetInputs,
                        onDiscardSetDraft = screenModel::discardSetDraft,
                        onUncheckLoggedSet = screenModel::uncheckSet,
                        onRemoveLoggedSet = screenModel::deleteSet,
                        onLogSetAtOrder = { order, set, reps, load, type, effort, result -> screenModel.logSet(order, set, reps, load, type, effort, result) },
                        modifier = Modifier.width(328.dp))
                }
            }
        }
        compose.waitUntil(5000) { screenModel.uiState.value.session != null }
        compose.onNodeWithContentDescription("Mark set incomplete").performClick()
        waitForSets(screenModel, 0)
        assertTrue(runBlocking { sessions.getActiveSession()!!.exercises.single().sets.isEmpty() })
        compose.runOnIdle { visible.value = false }
        val reopenedUnit = if (unit == WeightUnit.KG) WeightUnit.LBS else WeightUnit.KG
        compose.runOnIdle { selectedUnit.value = reopenedUnit; visible.value = true }
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithContentDescription("Reps input").assertTextEquals("8")
        if (!ordinary) compose.onNodeWithContentDescription("Added weight input").assertTextEquals(20.0.kgToDisplay(reopenedUnit))
        compose.onNodeWithContentDescription("Mark set complete").performClick()
        waitForSets(screenModel, 1)
        assertSnapshot(sessions, 80.0, 80.0 + added)
        // A real checked-row removal discards the snapshot, including the final-row replacement with the same order.
        removeRow()
        waitForSets(screenModel, 0)
        fillAndLog(reopenedUnit, ordinary)
        waitForSets(screenModel, 1)
        assertSnapshot(sessions, 90.0, 90.0 + added)
        runBlocking { db.bodyweightEntryDao().insertEntry(BodyweightEntryEntity("weight", NOW, 95.0, null)) }
        compose.onNodeWithContentDescription("Mark set incomplete").performClick()
        waitForSets(screenModel, 0)
        // An actual unchecked-row removal must discard it too; this path has no persisted record to delete.
        removeRow()
        fillAndLog(reopenedUnit, ordinary)
        waitForSets(screenModel, 1)
        assertSnapshot(sessions, 95.0, 95.0 + added)
    }

    @Test fun editingCheckedRowSavesItAtSameOrderAndKeepsBodyweightSnapshot() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder<KineticDatabase>(context).setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(Dispatchers.IO).build().also { database = it }
        val clock = object : ClockProvider { override fun now() = NOW }
        val sessions = WorkoutSessionRepositoryImpl(db.workoutSessionDao(), db.exerciseDao(), db.workoutTemplateDao(), clock,
            bodyweightDao = db.bodyweightEntryDao())
        val users = UserRepositoryImpl(db.userDao(), clock)
        val exercise = Exercise("builtin-weighted-pull-up", "Body", equipment = setOf(Equipment.BODYWEIGHT), defaultRestSeconds = 0)
        runBlocking {
            db.exerciseDao().insertExercise(exercise.toEntity())
            val session = (sessions.startSession(name = "Body") as AppResult.Success).data
            assertTrue(sessions.addExerciseToSession(session.sessionId, exercise.id, 0) is AppResult.Success)
            assertTrue(sessions.logSet(session.sessionId, 0, RecordedSet(id = 1, reps = 8, weightKg = 100.0, bodyweightKg = 80.0)) is AppResult.Success)
            db.bodyweightEntryDao().insertEntry(BodyweightEntryEntity("weight", NOW, 90.0, null))
        }
        lateinit var screenModel: ActiveWorkoutScreenModel
        compose.runOnUiThread {
            screenModel = ActiveWorkoutScreenModel(sessions, ExerciseRepositoryImpl(db.exerciseDao()), NoopBodyweightTimer(),
                UserUseCases(GetUserUseCase(users), ObserveUserUseCase(users), SaveUserUseCase(users), UpdatePreferencesUseCase(users)))
            model = screenModel
        }
        compose.setContent {
            val state = screenModel.uiState.collectAsState().value
            state.session?.exercises?.singleOrNull()?.let { occurrence ->
                MaterialTheme {
                    ExerciseSection(ExerciseInSessionUi(occurrence), onLogSet = { _, _, _, _, _ -> },
                        onSwapExercise = {}, onAddExercise = {}, onUpdateNotes = {}, unitSystem = WeightUnit.KG,
                        onSetsChanged = { order, inputs -> screenModel.retainSetInputs(order, inputs) },
                        onEditLoggedSet = screenModel::editLoggedSet,
                        onLogSetAtOrder = { order, set, reps, load, type, effort, result -> screenModel.logSet(order, set, reps, load, type, effort, result) },
                        modifier = Modifier.width(328.dp))
                }
            }
        }
        compose.waitUntil(5000) { screenModel.uiState.value.session != null }
        compose.onNodeWithContentDescription("Reps input").performTextReplacement("10")
        compose.waitUntil(5000) { !screenModel.uiState.value.isBusy && screenModel.uiState.value.session?.exercises?.single()?.sets?.single()?.reps == 10 }
        assertEquals(RecordedSet(id = 1, reps = 10, weightKg = 100.0, bodyweightKg = 80.0),
            runBlocking { sessions.getActiveSession()!!.exercises.single().sets.single() })
        compose.onNodeWithContentDescription("Mark set incomplete").assertExists()
        // Invalid input keeps the stored set and shows the validation message.
        compose.onNodeWithContentDescription("Reps input").performTextReplacement("0")
        compose.waitUntil(5000) { screenModel.uiState.value.message == "Enter valid values to save this set." }
        compose.runOnIdle { assertTrue(!screenModel.uiState.value.isBusy) }
        assertEquals(10, runBlocking { sessions.getActiveSession()!!.exercises.single().sets.single().reps })
    }

    private fun removeRow() {
        compose.onNodeWithContentDescription("Set 1, type Normal").performClick()
        compose.onNodeWithText("Remove set").performClick()
    }

    private fun fillAndLog(unit: WeightUnit, ordinary: Boolean) {
        if (!ordinary) compose.onNodeWithContentDescription("Added weight input").performTextReplacement(20.0.kgToDisplay(unit))
        compose.onNodeWithContentDescription("Reps input").performTextReplacement("8")
        compose.onNodeWithContentDescription("Mark set complete").performClick()
    }

    private fun waitForSets(model: ActiveWorkoutScreenModel, count: Int) {
        compose.waitUntil(5000) { !model.uiState.value.isBusy && model.uiState.value.session?.exercises?.single()?.sets?.size == count }
    }

    private fun assertSnapshot(sessions: WorkoutSessionRepositoryImpl, bodyweight: Double, performed: Double) {
        val row = runBlocking { sessions.getActiveSession()!!.exercises.single().sets.single() }
        assertEquals(bodyweight, row.bodyweightKg!!, 0.0)
        assertEquals(performed, row.weightKg!!, 0.01) // Newly typed rounded pounds convert back to canonical KG.
    }

    companion object { private val NOW = Instant.fromEpochMilliseconds(1_000) }
}

private class NoopBodyweightTimer : TimerServiceManager {
    override fun startTimer(durationMilliseconds: Long) = Unit
    override fun stopTimer() = Unit
    override fun pauseTimer(remainingMilliseconds: Long?) = Unit
    override fun resumeTimer() = Unit
}
