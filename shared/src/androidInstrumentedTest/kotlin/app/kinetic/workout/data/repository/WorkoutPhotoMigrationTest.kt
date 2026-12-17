package app.kinetic.workout.data.repository

import android.content.Context
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.core.app.ApplicationProvider
import app.kinetic.workout.data.local.database.KineticDatabase
import app.kinetic.workout.data.local.database.MIGRATION_11_12
import app.kinetic.workout.data.local.database.MIGRATION_12_13
import app.kinetic.workout.data.local.database.MIGRATION_13_14
import app.kinetic.workout.data.local.database.MIGRATION_14_15
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.json.JSONArray
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

class WorkoutPhotoMigrationTest {
    @Test fun supportedBaseline11MigratesWithUserRowsAndLegacyCheckInPhotosIntact() = checkMigration(11)
    @Test fun supportedVersion12MigratesWithoutReinterpretingRecordedLoads() = checkMigration(12)
    @Test fun supportedVersion13MigratesWithExercisesUngrouped() = checkMigration(13)
    @Test fun supportedVersion14MigratesWithCompositeAndFilterIndices() = checkMigration(14)

    @Suppress("LongMethod") // Build each immutable supported schema and verify its graph after Room validation.
    private fun checkMigration(version: Int) = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "kinetic_load_migration_${version}_test.db"
        context.deleteDatabase(name)
        val schema = JSONObject(context.assets.open("app.kinetic.workout.data.local.database.KineticDatabase/$version.json")
            .bufferedReader().use { it.readText() }).getJSONObject("database")
        val path = context.getDatabasePath(name).apply { parentFile!!.mkdirs() }.absolutePath
        BundledSQLiteDriver().open(path).use { connection ->
            val entities = schema.getJSONArray("entities")
            for (index in 0 until entities.length()) {
                val entity = entities.getJSONObject(index)
                val table = entity.getString("tableName")
                connection.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
                val indices = entity.optJSONArray("indices") ?: JSONArray()
                for (entry in 0 until indices.length()) connection.execSQL(indices.getJSONObject(entry)
                    .getString("createSql").replace("\${TABLE_NAME}", table))
            }
            val queries = schema.getJSONArray("setupQueries")
            for (index in 0 until queries.length()) connection.execSQL(queries.getString(index))
            connection.execSQL("PRAGMA user_version = $version")
            connection.execSQL("INSERT INTO workout_sessions (row_id,session_id,name,started_at,ended_at,status,notes,version,plan_id) " +
                "VALUES (42,'old-workout','Keep title',1000,2000,'COMPLETED','Keep notes',7,'plan-link')")
            connection.execSQL("INSERT INTO measurement_check_ins VALUES ('checkin',1000,'Keep check-in',80.0,1,'/legacy/check_in_photos/photo_old.jpg')")
            connection.execSQL("INSERT INTO users (id,display_name,experience_level,preferences_json,created_at,updated_at,version) " +
                "VALUES ('user','Keep user','BEGINNER','{\"timer\":{\"defaultRestTimeSeconds\":180}}',1000,2000,9)")
            connection.execSQL("INSERT INTO exercises (id,name,aliases_json,secondary_muscle_groups_json,equipment_json,category," +
                "default_rest_seconds,created_at,updated_at,tracking_type) VALUES ('bench','Bench','[]','[]','[]','STRENGTH',90,1000,2000,'WEIGHT_REPS')")
            connection.execSQL("INSERT INTO session_exercises (id,session_id,exercise_id,exercise_order,target_sets,target_reps," +
                "target_weight_kg,rest_between_sets_seconds,notes) VALUES (51,'old-workout','bench',0,3,8,60.0,90,'Keep exercise note')")
            connection.execSQL("INSERT INTO session_planned_set_targets (id,session_exercise_id,set_order,set_type,target_reps) VALUES (61,51,3,'FAILURE',6)")
            connection.execSQL("INSERT INTO recorded_sets (id,session_exercise_id,set_order,set_type,reps,weight_kg,notes) VALUES (71,51,1,'NORMAL',8,60.0,'Keep log note')")
            connection.execSQL("INSERT INTO workout_templates VALUES ('template','Keep template','Description',600,'Template notes')")
            connection.execSQL("INSERT INTO template_exercises (id,template_id,exercise_id,exercise_order,target_sets,target_reps," +
                "target_weight_kg,rest_between_sets_seconds,notes,progression_type) VALUES (31,'template','bench',0,3,8,60.0,90,'Template note','NONE')")
        }
        val db = Room.databaseBuilder<KineticDatabase>(context, name).setDriver(BundledSQLiteDriver())
            .addMigrations(MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15).setQueryCoroutineContext(Dispatchers.IO).build()
        try {
            val session = db.workoutSessionDao().getSessionById("old-workout")!!
            assertEquals(42L, session.rowId)
            assertEquals("Keep notes", session.notes)
            assertEquals("Keep title", session.name)
            assertEquals(7L, session.version)
            assertEquals("plan-link", session.planId)
            assertEquals("", session.photoUris)
            assertEquals("{\"timer\":{\"defaultRestTimeSeconds\":180}}", db.appDataDao().getAllUsers().single().preferencesJson)
            assertEquals(51L, db.workoutSessionDao().getExercisesForSession("old-workout").single().id)
            assertEquals("Keep exercise note", db.workoutSessionDao().getExercisesForSession("old-workout").single().notes)
            assertEquals(61L, db.workoutSessionDao().getPlannedSetTargetsForExercise(51).single().id)
            assertEquals("FAILURE", db.workoutSessionDao().getPlannedSetTargetsForExercise(51).single().setType)
            assertEquals("Keep log note", db.workoutSessionDao().getSetsForExercise(51).single().notes)
            assertEquals(60.0, db.workoutSessionDao().getSetsForExercise(51).single().weightKg)
            assertEquals(null, db.workoutSessionDao().getSetsForExercise(51).single().bodyweightKg)
            assertEquals("/legacy/check_in_photos/photo_old.jpg", db.appDataDao().getAllMeasurementCheckIns().single().photoUris)
            assertEquals(null, db.workoutSessionDao().getExercisesForSession("old-workout").single().supersetGroup)
            val templateExercise = db.workoutTemplateDao().getExercisesForTemplate("template").single()
            assertEquals("Template note", templateExercise.notes)
            assertEquals(null, templateExercise.supersetGroup)
            db.workoutSessionDao().insertExercises(listOf(db.workoutSessionDao().getExercisesForSession("old-workout").single()
                .copy(id = 0, exerciseOrder = 1, notes = null, supersetGroup = 1)))
            assertTrue(db.workoutSessionDao().updateSessionPhotos("old-workout", "check_in_photos/photo_new.jpg") == 1)
            assertEquals("check_in_photos/photo_new.jpg", db.workoutSessionDao().getSessionById("old-workout")!!.photoUris)
            db.close()
            val reopened = Room.databaseBuilder<KineticDatabase>(context, name).setDriver(BundledSQLiteDriver())
                .addMigrations(MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15).setQueryCoroutineContext(Dispatchers.IO).build()
            try {
                assertEquals(60.0, reopened.workoutSessionDao().getSetsForExercise(51).single().weightKg)
                assertEquals(null, reopened.workoutSessionDao().getSetsForExercise(51).single().bodyweightKg)
                assertEquals("check_in_photos/photo_new.jpg", reopened.workoutSessionDao().getSessionById("old-workout")!!.photoUris)
                assertEquals(listOf(null, 1), reopened.workoutSessionDao().getExercisesForSession("old-workout").map { it.supersetGroup })
            } finally { reopened.close() }
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }
}
