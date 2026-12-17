@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
@file:Suppress("MagicNumber") // Immutable schema versions and populated fixture IDs.

package app.kinetic.workout.data.local.database

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import kotlinx.coroutines.runBlocking
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class WorkoutPhotoMigrationTest {
    @Test
    fun completeBaselineMigratesThroughProductionFactoryAndPreservesAllRowsAfterReopen() = runBlocking {
        withFixture { path ->
            val before = snapshot(path)
            assertTrue(before.all { it.isNotEmpty() }, "Every baseline entity must be populated")
            val factory = DatabaseFactory()
            val db = factory.create(path)
            try {
                // A DAO read forces lazy Room open: registered migration and full generated schema validation.
                val session = assertNotNull(db.workoutSessionDao().getSessionById("old-workout"))
                assertEquals(42L, session.rowId)
                assertEquals(1000L, session.startedAt.toEpochMilliseconds())
                assertEquals(2000L, session.endedAt?.toEpochMilliseconds())
                assertEquals("Keep title", session.name)
                assertEquals("Keep notes", session.notes)
                assertEquals(7L, session.version)
                assertEquals("plan-link", session.planId)
                assertEquals("template", session.templateId)
                assertEquals("", session.photoUris)
                assertEquals(51L, db.workoutSessionDao().getExercisesForSession("old-workout").single().id)
                assertEquals(61L, db.workoutSessionDao().getPlannedSetTargetsForExercise(51).single().id)
                assertEquals("Keep log note", db.workoutSessionDao().getSetsForExercise(51).single().notes)
                assertEquals(null, db.workoutSessionDao().getSetsForExercise(51).single().bodyweightKg)
                assertEquals(before, snapshot(path))
                assertMetadata(path, ExportedMigrationFixture.currentIdentity, 15)
                assertEquals(1, db.workoutSessionDao().updateSessionPhotos("old-workout", "check_in_photos/photo_new.jpg"))
            } finally {
                db.close()
            }
            val afterPhotoWrite = snapshot(path)
            val reopened = factory.create(path)
            try {
                assertEquals("check_in_photos/photo_new.jpg",
                    reopened.workoutSessionDao().getSessionById("old-workout")?.photoUris)
                assertEquals(8L, reopened.workoutSessionDao().getSessionById("old-workout")?.version)
                assertEquals(afterPhotoWrite, snapshot(path)) // Includes legacy photos, preferences and all graph columns.
                assertMetadata(path, ExportedMigrationFixture.currentIdentity, 15)
            } finally {
                reopened.close()
            }
        }
    }

    @Test
    fun productionFactoryRejectsIncompleteBaselineSchema() = runBlocking {
        withFixture { path ->
            BundledSQLiteDriver().open(path).use { it.execSQL("DROP TABLE analytics_cache") }
            val db = DatabaseFactory().create(path)
            try {
                assertFailsWith<IllegalStateException> { db.workoutSessionDao().getSessionById("old-workout") }
            } finally {
                db.close()
            }
            assertMetadata(path, ExportedMigrationFixture.baselineIdentity, 11)
        }
    }

    @Test
    fun productionFactoryRejectsWrongIdentityOnReopen() = runBlocking {
        withFixture { path ->
            val db = DatabaseFactory().create(path)
            try {
                assertNotNull(db.workoutSessionDao().getSessionById("old-workout"))
            } finally {
                db.close()
            }
            BundledSQLiteDriver().open(path).use {
                it.execSQL("UPDATE room_master_table SET identity_hash = 'invalid' WHERE id = 42")
            }
            val reopened = DatabaseFactory().create(path)
            try {
                assertFailsWith<IllegalStateException> { reopened.workoutSessionDao().getSessionById("old-workout") }
            } finally {
                reopened.close()
            }
        }
    }

    @Test
    fun version12PreservesLegacyLoadsAndPersistsNewBodyweightSnapshotsAfterReopen() = runBlocking {
        withFixture(version = 12) { path ->
            val before = snapshot(path)
            val db = DatabaseFactory().create(path)
            try {
                val legacy = db.workoutSessionDao().getSetsForExercise(51).single()
                assertEquals(60.0, legacy.weightKg)
                assertEquals(null, legacy.bodyweightKg)
                assertEquals(before, snapshot(path))
                assertMetadata(path, ExportedMigrationFixture.currentIdentity, 15)
                db.workoutSessionDao().insertSets(listOf(legacy.copy(id = 0, setOrder = 2, weightKg = 100.0, bodyweightKg = 80.0)))
            } finally { db.close() }
            val reopened = DatabaseFactory().create(path)
            try {
                val rows = reopened.workoutSessionDao().getSetsForExercise(51)
                assertEquals(60.0, rows.first { it.setOrder == 1 }.weightKg)
                assertEquals(null, rows.first { it.setOrder == 1 }.bodyweightKg)
                assertEquals(100.0, rows.first { it.setOrder == 2 }.weightKg)
                assertEquals(80.0, rows.first { it.setOrder == 2 }.bodyweightKg)
            } finally { reopened.close() }
        }
    }

    @Test
    fun version13KeepsExercisesUngroupedAndPersistsSupersetGroupsAfterReopen() = runBlocking {
        withFixture(version = 13) { path ->
            val before = snapshot(path)
            val db = DatabaseFactory().create(path)
            try {
                val legacy = db.workoutSessionDao().getExercisesForSession("old-workout").single()
                assertEquals(null, legacy.supersetGroup)
                assertEquals(null, db.workoutTemplateDao().getExercisesForTemplate("template").single().supersetGroup)
                assertEquals(before, snapshot(path))
                assertMetadata(path, ExportedMigrationFixture.currentIdentity, 15)
                db.workoutSessionDao().insertExercises(listOf(legacy.copy(id = 0, exerciseOrder = 1, notes = null, supersetGroup = 1)))
            } finally { db.close() }
            val reopened = DatabaseFactory().create(path)
            try {
                assertEquals(listOf(null, 1), reopened.workoutSessionDao().getExercisesForSession("old-workout").map { it.supersetGroup })
            } finally { reopened.close() }
        }
    }

    @Test
    fun version14MigratesWithCompositeAndFilterIndicesAndPreservesRowsAfterReopen() = runBlocking {
        withFixture(version = 14) { path ->
            val before = snapshot(path)
            val db = DatabaseFactory().create(path)
            try {
                val session = assertNotNull(db.workoutSessionDao().getSessionById("old-workout"))
                assertEquals("Keep title", session.name)
                assertEquals(before, snapshot(path))
                assertMetadata(path, ExportedMigrationFixture.currentIdentity, 15)
            } finally { db.close() }
            val reopened = DatabaseFactory().create(path)
            try {
                assertEquals("Keep title", reopened.workoutSessionDao().getSessionById("old-workout")?.name)
                assertEquals(before, snapshot(path))
                assertMetadata(path, ExportedMigrationFixture.currentIdentity, 15)
            } finally { reopened.close() }
        }
    }

    private suspend fun withFixture(version: Int = 11, block: suspend (String) -> Unit) {
        val directory = NSTemporaryDirectory() + "kinetic-migration-" + NSUUID().UUIDString
        val files = NSFileManager.defaultManager
        assertTrue(files.createDirectoryAtPath(directory, true, null, null))
        val path = "$directory/fixture.db"
        try {
            BundledSQLiteDriver().open(path).use { connection ->
                when (version) {
                    11 -> ExportedMigrationFixture.createBaseline
                    12 -> ExportedMigrationFixture.createVersion12
                    13 -> ExportedMigrationFixture.createVersion13
                    else -> ExportedMigrationFixture.createVersion14
                }.forEach(connection::execSQL)
                connection.execSQL("PRAGMA foreign_keys = ON")
                populatedRows.forEach(connection::execSQL)
                connection.prepare("PRAGMA foreign_key_check").use { assertFalse(it.step()) }
            }
            val identity = when (version) {
                11 -> ExportedMigrationFixture.baselineIdentity
                12 -> ExportedMigrationFixture.previousIdentity
                13 -> ExportedMigrationFixture.version13Identity
                else -> ExportedMigrationFixture.version14Identity
            }
            assertMetadata(path, identity, version.toLong())
            block(path)
        } finally {
            // Only this test's unique temporary directory, including SQLite WAL/SHM files.
            assertTrue(files.removeItemAtPath(directory, null))
        }
    }

    private fun snapshot(path: String): List<List<String>> = BundledSQLiteDriver().open(path).use { connection ->
        ExportedMigrationFixture.snapshotQueries.map { query ->
            connection.prepare(query).use { row -> buildList { while (row.step()) add(row.getText(0)) } }
        }
    }

    private fun assertMetadata(path: String, identity: String, version: Long) {
        BundledSQLiteDriver().open(path).use { connection ->
            assertEquals(identity, connection.scalar("SELECT identity_hash FROM room_master_table WHERE id = 42"))
            connection.prepare("PRAGMA user_version").use {
                assertTrue(it.step())
                assertEquals(version, it.getLong(0))
            }
            connection.prepare("PRAGMA foreign_key_check").use { assertFalse(it.step()) }
            assertEquals("ok", connection.scalar("PRAGMA integrity_check"))
        }
    }

    private fun SQLiteConnection.scalar(sql: String): String = prepare(sql).use {
        assertTrue(it.step())
        it.getText(0)
    }

    companion object {
        private val populatedRows = listOf(
            "INSERT INTO users (id,display_name,experience_level,preferences_json,created_at,updated_at,version) " +
                "VALUES ('user','Keep user','BEGINNER','{\"timer\":{\"defaultRestTimeSeconds\":180}}',1000,2000,9)",
            "INSERT INTO exercises (id,name,aliases_json,secondary_muscle_groups_json,equipment_json,category," +
                "default_rest_seconds,created_at,updated_at,tracking_type) " +
                "VALUES ('bench','Bench','[]','[]','[]','STRENGTH',90,1000,2000,'WEIGHT_REPS')",
            "INSERT INTO workout_templates VALUES ('template','Keep template','Description',600,'Template notes')",
            "INSERT INTO template_exercises (id,template_id,exercise_id,exercise_order,target_sets,target_reps," +
                "target_weight_kg,rest_between_sets_seconds,notes,progression_type) " +
                "VALUES (31,'template','bench',0,3,8,60.0,90,'Template exercise notes','NONE')",
            "INSERT INTO template_set_targets VALUES (32,'template',0,1,'NORMAL',8)",
            "INSERT INTO bodyweight_entries VALUES ('weight',1000,80.0,'Weight note',1)",
            "INSERT INTO workout_plans VALUES ('plan-link','Keep plan','Plan description',1000,2000,4,6,'2026-10-01','[4]',NULL)",
            "INSERT INTO plan_days VALUES (33,'plan-link',1,'Day one','template')",
            "INSERT INTO workout_sessions (row_id,session_id,template_id,template_name_snapshot,name,started_at,ended_at," +
                "status,notes,version,plan_id) VALUES (42,'old-workout','template','Keep template','Keep title'," +
                "1000,2000,'COMPLETED','Keep notes',7,'plan-link')",
            "INSERT INTO session_exercises (id,session_id,exercise_id,exercise_order,target_sets,target_reps," +
                "target_weight_kg,rest_between_sets_seconds,notes) " +
                "VALUES (51,'old-workout','bench',0,3,8,60.0,90,'Keep exercise note')",
            "INSERT INTO session_planned_set_targets VALUES (61,51,3,'FAILURE',6)",
            "INSERT INTO recorded_sets (id,session_exercise_id,set_order,set_type,reps,weight_kg,notes) " +
                "VALUES (71,51,1,'NORMAL',8,60.0,'Keep log note')",
            "INSERT INTO session_summaries VALUES ('old-workout',3,1,480.0,1000,0,1000,2000)",
            "INSERT INTO analytics_cache VALUES ('cache','Keep payload')",
            "INSERT INTO measurement_definitions VALUES ('waist','Waist',1,0,0)",
            "INSERT INTO measurement_check_ins VALUES ('checkin',1000,'Keep check-in',80.0,1,'/legacy/check_in_photos/photo_old.jpg')",
            "INSERT INTO measurement_values VALUES ('checkin','waist',90.0)",
        )
    }
}
