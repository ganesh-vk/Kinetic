package app.kinetic.workout.data.local.database

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/** v11 is the supported beta baseline; preserve every existing row and default to no photos. */
@Suppress("MagicNumber") // Room schema versions, not tunable application values.
val MIGRATION_11_12: Migration = object : Migration(11, 12) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE workout_sessions ADD COLUMN photo_uris TEXT NOT NULL DEFAULT ''")
    }
}

/** Keep every legacy performed load unchanged; null means its bodyweight component is unknown. */
@Suppress("MagicNumber")
val MIGRATION_12_13: Migration = object : Migration(12, 13) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE recorded_sets ADD COLUMN bodyweight_kg REAL DEFAULT NULL")
    }
}

/** Every existing exercise stays ungrouped; null means not part of a superset. */
@Suppress("MagicNumber")
val MIGRATION_13_14: Migration = object : Migration(13, 14) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE template_exercises ADD COLUMN superset_group INTEGER DEFAULT NULL")
        connection.execSQL("ALTER TABLE session_exercises ADD COLUMN superset_group INTEGER DEFAULT NULL")
    }
}

/** Add composite and filter indices for history, summary, bodyweight, plan-day, and exercise lookups. */
@Suppress("MagicNumber")
val MIGRATION_14_15: Migration = object : Migration(14, 15) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_workout_sessions_status_started_at_session_id` " +
                "ON `workout_sessions` (`status`, `started_at`, `session_id`)",
        )
        connection.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_workout_sessions_template_id` " +
                "ON `workout_sessions` (`template_id`)",
        )
        connection.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_session_summaries_completed_at` " +
                "ON `session_summaries` (`completed_at`)",
        )
        connection.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_bodyweight_entries_recorded_at` " +
                "ON `bodyweight_entries` (`recorded_at`)",
        )
        connection.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_plan_days_template_id` " +
                "ON `plan_days` (`template_id`)",
        )
        connection.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_exercises_name` " +
                "ON `exercises` (`name`)",
        )
    }
}
