package app.kinetic.workout.data.local.database

expect class DatabaseFactory {
    fun create(): KineticDatabase
}
