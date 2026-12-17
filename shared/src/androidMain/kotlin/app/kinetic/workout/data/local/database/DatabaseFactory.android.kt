package app.kinetic.workout.data.local.database

import android.content.Context
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.Dispatchers

actual class DatabaseFactory(
    private val context: Context,
) {
    actual fun create(): KineticDatabase =
        Room.databaseBuilder<KineticDatabase>(
            context = context.applicationContext,
            name = "kinetic_v1.db",
        )
            .setDriver(BundledSQLiteDriver())
            .addMigrations(MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15)
            .setQueryCoroutineContext(Dispatchers.IO)
            .build()
}
