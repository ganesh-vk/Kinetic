package app.kinetic.workout.data.repository

import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import app.kinetic.workout.core.logging.Logger
import app.kinetic.workout.core.logging.repositoryFailure
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.core.time.ClockProvider
import app.kinetic.workout.data.backup.KineticBackup
import app.kinetic.workout.data.backup.KineticBackupCodec
import app.kinetic.workout.data.backup.KineticBackupDecodeResult
import app.kinetic.workout.data.backup.withoutDeletedPlanDayTemplates
import app.kinetic.workout.application.UserDataWriteCoordinator
import app.kinetic.workout.data.exercise.BuiltInExerciseDatabase
import app.kinetic.workout.data.local.dao.AppDataDao
import app.kinetic.workout.data.local.dao.ExerciseDao
import app.kinetic.workout.data.local.dao.UserDao
import app.kinetic.workout.data.local.dao.WorkoutPlanDao
import app.kinetic.workout.data.local.dao.WorkoutTemplateDao
import app.kinetic.workout.data.local.database.KineticDatabase
import app.kinetic.workout.data.measurement.BuiltInMeasurements
import app.kinetic.workout.data.mapper.toEntity
import app.kinetic.workout.data.seed.DefaultPlansSeeder
import app.kinetic.workout.domain.repository.AppDataRepository
import kotlinx.coroutines.CancellationException

private const val APP_DATA_TAG = "AppDataRepository"

class AppDataRepositoryImpl(
    private val database: KineticDatabase,
    private val appDataDao: AppDataDao,
    private val exerciseDao: ExerciseDao,
    private val templateDao: WorkoutTemplateDao,
    private val planDao: WorkoutPlanDao,
    private val userDao: UserDao,
    private val clockProvider: ClockProvider,
    private val logger: Logger? = null,
    private val writeCoordinator: UserDataWriteCoordinator = UserDataWriteCoordinator(),
) : AppDataRepository {
    override suspend fun exportBackup(): AppResult<String> = try {
        val backup = database.useWriterConnection { connection ->
            connection.immediateTransaction { readBackup().withoutDeletedPlanDayTemplates() }
        }
        AppResult.Success(KineticBackupCodec.encode(backup))
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        logger?.repositoryFailure(APP_DATA_TAG, "Failed to export backup", error)
        AppResult.Error(DomainError.DataError.BackupFailed)
    }

    override suspend fun restoreBackup(contents: String): AppResult<Unit> {
        val backup = when (val decoded = KineticBackupCodec.decode(contents)) {
            is KineticBackupDecodeResult.Success -> decoded.backup
            KineticBackupDecodeResult.UnsupportedVersion ->
                return AppResult.Error(DomainError.DataError.UnsupportedBackup)
            KineticBackupDecodeResult.Invalid -> return AppResult.Error(DomainError.DataError.InvalidBackup)
        }

        return try {
            writeCoordinator.withClear {
                database.useWriterConnection { connection ->
                    connection.immediateTransaction {
                        deleteAll()
                        insertBackup(backup)
                        restoreBuiltInMeasurements()
                    }
                }
            }
            AppResult.Success(Unit)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            logger?.repositoryFailure(APP_DATA_TAG, "Failed to restore backup", error)
            AppResult.Error(DomainError.DataError.RestoreFailed)
        }
    }

    override suspend fun clearAllAppData(): AppResult<Unit> {
        try {
            writeCoordinator.withClear {
                database.useWriterConnection { connection ->
                    connection.immediateTransaction {
                        deleteAll()

                        restoreCanonicalDefaults()
                        restoreDefaultUser(userDao, clockProvider)
                    }
                }
            }
            return AppResult.Success(Unit)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            logger?.repositoryFailure(APP_DATA_TAG, "Failed to clear app data", error)
            return AppResult.Error(DomainError.DataError.ClearFailed)
        }
    }

    private suspend fun restoreCanonicalDefaults() {
        restoreBuiltInMeasurements()
        exerciseDao.insertExercises(BuiltInExerciseDatabase.exercises.map { it.toEntity() })
        DefaultPlansSeeder.getAllDefaultTemplates().forEach { template ->
            templateDao.insertTemplateWithExercises(
                template = template.toEntity(),
                exercises = template.exercises.map { it.toEntity(template.id) },
                setTargets = template.exercises.flatMap { exercise ->
                    exercise.setTargets.map { it.toEntity(template.id, exercise.order) }
                },
            )
        }
        DefaultPlansSeeder.getAllDefaultPlans().forEach { plan ->
            planDao.insertPlanWithDays(
                plan = plan.toEntity(),
                days = plan.days.map { it.toEntity(plan.id) },
            )
        }
    }

    private suspend fun restoreBuiltInMeasurements() {
        val existingIds = appDataDao.getAllMeasurementDefinitions().mapTo(mutableSetOf()) { it.id }
        appDataDao.insertMeasurementDefinitions(BuiltInMeasurements.definitions.filter { it.id !in existingIds })
    }

    private suspend fun readBackup(): KineticBackup = KineticBackup(
        users = appDataDao.getAllUsers(),
        exercises = appDataDao.getAllExercises(),
        workoutTemplates = appDataDao.getAllTemplates(),
        templateExercises = appDataDao.getAllTemplateExercises(),
        templateSetTargets = appDataDao.getAllTemplateSetTargets(),
        bodyweightEntries = appDataDao.getAllBodyweightEntries(),
        measurementDefinitions = appDataDao.getAllMeasurementDefinitions(),
        measurementCheckIns = appDataDao.getAllMeasurementCheckIns(),
        measurementValues = appDataDao.getAllMeasurementValues(),
        workoutPlans = appDataDao.getAllPlans(),
        planDays = appDataDao.getAllPlanDays(),
        workoutSessions = appDataDao.getAllWorkoutSessions(),
        sessionExercises = appDataDao.getAllSessionExercises(),
        sessionPlannedSetTargets = appDataDao.getAllSessionPlannedSetTargets(),
        recordedSets = appDataDao.getAllRecordedSets(),
        sessionSummaries = appDataDao.getAllSessionSummaries(),
        analyticsCache = appDataDao.getAllAnalyticsCache(),
    )

    private suspend fun deleteAll() {
        appDataDao.deleteAllRecordedSets()
        appDataDao.deleteAllSessionPlannedSetTargets()
        appDataDao.deleteAllSessionExercises()
        appDataDao.deleteAllSessionSummaries()
        appDataDao.deleteAllWorkoutSessions()
        appDataDao.deleteAllTemplateSetTargets()
        appDataDao.deleteAllTemplateExercises()
        appDataDao.deleteAllPlanDays()
        appDataDao.deleteAllPlans()
        appDataDao.deleteAllTemplates()
        appDataDao.deleteAllBodyweightEntries()
        appDataDao.deleteAllMeasurementValues()
        appDataDao.deleteAllMeasurementCheckIns()
        appDataDao.deleteAllMeasurementDefinitions()
        appDataDao.deleteAnalyticsCache()
        appDataDao.deleteAllExercises()
        appDataDao.deleteAllUsers()
    }

    private suspend fun insertBackup(backup: KineticBackup) {
        appDataDao.insertUsers(backup.users)
        appDataDao.insertExercises(backup.exercises)
        appDataDao.insertTemplates(backup.workoutTemplates)
        appDataDao.insertTemplateExercises(backup.templateExercises)
        appDataDao.insertTemplateSetTargets(backup.templateSetTargets)
        appDataDao.insertBodyweightEntries(backup.bodyweightEntries)
        appDataDao.insertMeasurementDefinitions(backup.measurementDefinitions)
        appDataDao.insertMeasurementCheckIns(backup.measurementCheckIns)
        appDataDao.insertMeasurementValues(backup.measurementValues)
        appDataDao.insertPlans(backup.workoutPlans)
        appDataDao.insertPlanDays(backup.planDays)
        appDataDao.insertWorkoutSessions(backup.workoutSessions)
        appDataDao.insertSessionExercises(backup.sessionExercises)
        appDataDao.insertSessionPlannedSetTargets(backup.sessionPlannedSetTargets)
        appDataDao.insertRecordedSets(backup.recordedSets)
        appDataDao.insertSessionSummaries(backup.sessionSummaries)
        appDataDao.insertAnalyticsCache(backup.analyticsCache)
    }
}

internal suspend fun restoreDefaultUser(userDao: UserDao, clockProvider: ClockProvider) {
    userDao.upsertUser(createDefaultUser(clockProvider).toEntity())
}
