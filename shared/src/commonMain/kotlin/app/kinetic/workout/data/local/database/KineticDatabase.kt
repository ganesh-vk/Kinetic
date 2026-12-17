package app.kinetic.workout.data.local.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import app.kinetic.workout.data.local.dao.BodyweightEntryDao
import app.kinetic.workout.data.local.dao.AnalyticsCacheDao
import app.kinetic.workout.data.local.dao.AppDataDao
import app.kinetic.workout.data.local.dao.ExerciseDao
import app.kinetic.workout.data.local.dao.MeasurementDao
import app.kinetic.workout.data.local.dao.SessionSummaryDao
import app.kinetic.workout.data.local.dao.UserDao
import app.kinetic.workout.data.local.dao.WorkoutPlanDao
import app.kinetic.workout.data.local.dao.WorkoutSessionDao
import app.kinetic.workout.data.local.dao.WorkoutTemplateDao
import app.kinetic.workout.data.local.entity.BodyweightEntryEntity
import app.kinetic.workout.data.local.entity.AnalyticsCacheEntity
import app.kinetic.workout.data.local.entity.ExerciseEntity
import app.kinetic.workout.data.local.entity.MeasurementCheckInEntity
import app.kinetic.workout.data.local.entity.MeasurementDefinitionEntity
import app.kinetic.workout.data.local.entity.MeasurementValueEntity
import app.kinetic.workout.data.local.entity.PlanDayEntity
import app.kinetic.workout.data.local.entity.RecordedSetEntity
import app.kinetic.workout.data.local.entity.SessionExerciseEntity
import app.kinetic.workout.data.local.entity.SessionPlannedSetTargetEntity
import app.kinetic.workout.data.local.entity.SessionSummaryEntity
import app.kinetic.workout.data.local.entity.TemplateExerciseEntity
import app.kinetic.workout.data.local.entity.TemplateSetTargetEntity
import app.kinetic.workout.data.local.entity.UserEntity
import app.kinetic.workout.data.local.entity.WorkoutPlanEntity
import app.kinetic.workout.data.local.entity.WorkoutSessionEntity
import app.kinetic.workout.data.local.entity.WorkoutTemplateEntity

@Database(
    entities = [
        UserEntity::class,
        ExerciseEntity::class,
        WorkoutTemplateEntity::class,
        TemplateExerciseEntity::class,
        TemplateSetTargetEntity::class,
        BodyweightEntryEntity::class,
        WorkoutPlanEntity::class,
        PlanDayEntity::class,
        WorkoutSessionEntity::class,
        SessionExerciseEntity::class,
        SessionPlannedSetTargetEntity::class,
        RecordedSetEntity::class,
        SessionSummaryEntity::class,
        AnalyticsCacheEntity::class,
        MeasurementDefinitionEntity::class,
        MeasurementCheckInEntity::class,
        MeasurementValueEntity::class,
    ],
    version = 15,
    exportSchema = true,
)
@TypeConverters(DatabaseConverters::class)
abstract class KineticDatabase : RoomDatabase() {
    abstract fun appDataDao(): AppDataDao

    abstract fun userDao(): UserDao

    abstract fun exerciseDao(): ExerciseDao

    abstract fun workoutTemplateDao(): WorkoutTemplateDao

    abstract fun bodyweightEntryDao(): BodyweightEntryDao

    abstract fun measurementDao(): MeasurementDao

    abstract fun workoutPlanDao(): WorkoutPlanDao

    abstract fun workoutSessionDao(): WorkoutSessionDao

    abstract fun sessionSummaryDao(): SessionSummaryDao

    abstract fun analyticsCacheDao(): AnalyticsCacheDao
}
