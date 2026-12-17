package app.kinetic.workout.data.repository

import android.content.Context
import androidx.room.Room
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.time.ClockProvider
import app.kinetic.workout.data.local.database.KineticDatabase
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.HistoryFilter
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.WorkoutSession
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HistoryQueryPersistenceTest {
    @Test
    @Suppress("LongMethod")
    fun priorNotesComeOnlyFromLatestSessionAndBatchMatchesSingleReads() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val driver = CountingDriver()
        val database = Room.inMemoryDatabaseBuilder<KineticDatabase>(context)
            .setDriver(driver)
            .setQueryCoroutineContext(Dispatchers.IO)
            .build()
        try {
            val now = Instant.fromEpochMilliseconds(10_000)
            val repository = WorkoutSessionRepositoryImpl(
                database.workoutSessionDao(), database.exerciseDao(), database.workoutTemplateDao(),
                object : ClockProvider { override fun now(): Instant = now },
            )
            val exercises = List(4) { Exercise(id = "exercise-$it", name = "Exercise $it", createdAt = now, updatedAt = now) }
            val sessions = List(3) { index ->
                WorkoutSession(
                    sessionId = "notes-$index", name = "Workout",
                    startedAt = Instant.fromEpochMilliseconds(index.toLong()),
                    endedAt = Instant.fromEpochMilliseconds(index.toLong() + 1),
                    status = SessionStatus.COMPLETED,
                    exercises = exercises.mapIndexed { order, exercise ->
                        ExerciseInSession(
                            exercise = exercise, order = order,
                            sets = listOf(RecordedSet(id = 1, reps = 8, weightKg = 60.0)),
                            notes = when {
                                order == 3 -> null
                                index < 2 -> "Note $index-$order"
                                order == 0 -> ""
                                order == 1 -> null
                                else -> "Note 2-2"
                            },
                        )
                    },
                )
            }
            assertTrue(repository.importCompletedSessions(sessions) is AppResult.Success)
            val active = (repository.startSession(name = "Active") as AppResult.Success).data
            assertTrue(repository.addExerciseToSession(active.sessionId, exercises.first().id, 0) is AppResult.Success)
            assertTrue(repository.updateExerciseNotes(active.sessionId, 0, "Ignore active note") is AppResult.Success)
            val header = checkNotNull(repository.observeActiveSessionHeader().first())
            assertEquals(active.sessionId, header.sessionId)
            assertEquals(active.name, header.name)
            assertEquals(active.startedAt, header.startedAt)
            assertEquals(3, repository.observeActivity().first().size)
            val ids = exercises.map { it.id } + "missing"
            val expected = ids.associateWith { repository.getLastExerciseNotes(it) }
            driver.selects.set(0)

            val notes = repository.getLastExerciseNotes(ids + ids.first())

            assertEquals(expected, notes)
            // Older notes are not carried past a later session without notes.
            assertEquals(null, notes[ids[0]])
            assertEquals(null, notes[ids[1]])
            assertEquals("Note 2-2", notes[ids[2]])
            assertEquals(null, notes[ids[3]])
            assertEquals(1, driver.selects.get())
        } finally {
            database.close()
        }
    }


    @Test
    @Suppress("LongMethod", "MagicNumber")
    fun thousandsOfSessionsUseBatchedQueriesAndFilterBeforePaging() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val driver = CountingDriver()
        val database = Room.inMemoryDatabaseBuilder<KineticDatabase>(context)
            .setDriver(driver)
            .setQueryCoroutineContext(Dispatchers.IO)
            .build()
        try {
            val now = Instant.fromEpochMilliseconds(0)
            val repository = WorkoutSessionRepositoryImpl(
                database.workoutSessionDao(), database.exerciseDao(), database.workoutTemplateDao(),
                object : ClockProvider { override fun now(): Instant = now },
            )
            val exercise = Exercise(id = "bench", name = "Bench", createdAt = now, updatedAt = now)
            val sessions = List(3_000) { index ->
                WorkoutSession(
                    sessionId = "session-$index",
                    planId = if (index % 2 == 0) "plan" else null,
                    name = if (index % 2 == 0) "Push 100%" else "Pull",
                    startedAt = Instant.fromEpochMilliseconds(index.toLong()),
                    endedAt = Instant.fromEpochMilliseconds(index.toLong() + 1),
                    status = SessionStatus.COMPLETED,
                    exercises = listOf(
                        ExerciseInSession(
                            exercise = exercise, order = 0,
                            sets = listOf(
                                RecordedSet(id = 1, reps = 8, weightKg = 60.0),
                                RecordedSet(id = 2, reps = 4, weightKg = 30.0, setType = SetType.Warmup),
                            ),
                        ),
                    ),
                )
            }
            assertTrue(repository.importCompletedSessions(sessions) is AppResult.Success)
            driver.selects.set(0)
            val start = System.nanoTime()
            val history = repository.observeHistory().first()
            val graphTime = System.nanoTime() - start
            val graphReads = driver.selects.get()
            assertEquals(3_000, history.size)
            assertEquals(8, history.last().exercises.single().sets.first().reps)
            assertTrue("History used $graphReads SELECTs", graphReads < 40)

            driver.selects.set(0)
            val projectionStart = System.nanoTime()
            val activity = repository.observeActivity().first()
            val planned = repository.observePlanSessions().first()
            val projectionTime = System.nanoTime() - projectionStart
            val projectionReads = driver.selects.get()
            android.util.Log.i("KineticPerf", "3000 sessions: graph=$graphTime ns ($graphReads SELECTs), " +
                "activity + plan=$projectionTime ns ($projectionReads SELECTs)")
            assertTrue("Projections used $projectionReads SELECTs", projectionReads < graphReads)
            assertEquals(history.map { it.startedAt }, activity.map { it.startedAt })
            assertTrue(activity.all { it.volumeKg == 480.0 })
            assertEquals(history.filter { it.planId != null }.map { it.sessionId }, planned.map { it.sessionId })
            assertEquals(1_500, planned.size)
            assertTrue(planned.all { it.planId == "plan" && it.status == SessionStatus.COMPLETED })

            driver.selects.set(0)
            val page = repository.observeHistory(
                HistoryFilter(
                    dateRange = Instant.fromEpochMilliseconds(100)..Instant.fromEpochMilliseconds(200),
                    searchQuery = "PUSH 100%", limit = 10, offset = 10,
                ),
            ).first()
            assertEquals((180 downTo 162 step 2).map { "session-$it" }, page.map { it.sessionId })
            assertTrue("Page used ${driver.selects.get()} SELECTs", driver.selects.get() < 10)
        } finally {
            database.close()
        }
    }
}

private class CountingDriver : SQLiteDriver {
    private val delegate = BundledSQLiteDriver()
    val selects = AtomicInteger()

    override fun open(fileName: String): SQLiteConnection {
        val connection = delegate.open(fileName)
        return object : SQLiteConnection by connection {
            override fun prepare(sql: String): SQLiteStatement {
                if (sql.trimStart().startsWith("SELECT", ignoreCase = true)) selects.incrementAndGet()
                return connection.prepare(sql)
            }
        }
    }
}
