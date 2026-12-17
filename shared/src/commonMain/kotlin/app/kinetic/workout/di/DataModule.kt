package app.kinetic.workout.di

import app.kinetic.workout.core.time.ClockProvider
import app.kinetic.workout.core.time.SystemClockProvider
import app.kinetic.workout.application.UserDataWriteCoordinator
import app.kinetic.workout.application.WorkoutProgressionCoordinator
import app.kinetic.workout.data.local.database.DatabaseFactory
import app.kinetic.workout.data.local.database.KineticDatabase
import app.kinetic.workout.data.importer.HevyCsvParser
import app.kinetic.workout.application.WorkoutImportService
import app.kinetic.workout.data.importer.HevyImporter
import app.kinetic.workout.data.repository.AppDataRepositoryImpl
import app.kinetic.workout.data.repository.BodyweightEntryRepositoryImpl
import app.kinetic.workout.data.repository.AnalyticsCacheRepositoryImpl
import app.kinetic.workout.data.repository.ExerciseRepositoryImpl
import app.kinetic.workout.data.repository.MeasurementRepositoryImpl
import app.kinetic.workout.data.repository.UserRepositoryImpl
import app.kinetic.workout.data.repository.WorkoutPlanRepositoryImpl
import app.kinetic.workout.data.repository.WorkoutSessionRepositoryImpl
import app.kinetic.workout.data.repository.WorkoutTemplateRepositoryImpl
import app.kinetic.workout.data.repository.PlanTransferRepositoryImpl
import app.kinetic.workout.data.repository.TemplateTransferRepositoryImpl
import app.kinetic.workout.domain.repository.TemplateTransferRepository
import app.kinetic.workout.domain.repository.BodyweightEntryRepository
import app.kinetic.workout.domain.repository.AnalyticsCacheRepository
import app.kinetic.workout.domain.repository.AppDataRepository
import app.kinetic.workout.domain.repository.ExerciseRepository
import app.kinetic.workout.domain.repository.MeasurementRepository
import app.kinetic.workout.domain.repository.UserRepository
import app.kinetic.workout.domain.repository.WorkoutPlanRepository
import app.kinetic.workout.domain.repository.WorkoutSessionRepository
import app.kinetic.workout.domain.repository.WorkoutTemplateRepository
import app.kinetic.workout.domain.repository.PlanTransferRepository
import org.koin.dsl.module

val dataModule = module {
    single<ClockProvider> { SystemClockProvider }
    single { UserDataWriteCoordinator() }
    single { WorkoutProgressionCoordinator() }
    single { get<DatabaseFactory>().create() }
    single { get<KineticDatabase>().appDataDao() }
    single { get<KineticDatabase>().userDao() }
    single { get<KineticDatabase>().exerciseDao() }
    single { get<KineticDatabase>().workoutTemplateDao() }
    single { get<KineticDatabase>().bodyweightEntryDao() }
    single { get<KineticDatabase>().measurementDao() }
    single { get<KineticDatabase>().workoutPlanDao() }
    single { get<KineticDatabase>().workoutSessionDao() }
    single { get<KineticDatabase>().sessionSummaryDao() }
    single { get<KineticDatabase>().analyticsCacheDao() }
    single<AppDataRepository> {
        AppDataRepositoryImpl(get(), get(), get(), get(), get(), get(), get(), logger = get(), writeCoordinator = get())
    }
    single<AnalyticsCacheRepository> { AnalyticsCacheRepositoryImpl(get(), get()) }
    single<UserRepository> { UserRepositoryImpl(get(), get(), logger = get(), writeCoordinator = get()) }
    single<ExerciseRepository> {
        ExerciseRepositoryImpl(get(), logger = get(), analyticsCacheRepository = get(), writeCoordinator = get())
    }
    single<WorkoutTemplateRepository> { WorkoutTemplateRepositoryImpl(get(), get(), logger = get(), writeCoordinator = get()) }
    single<BodyweightEntryRepository> { BodyweightEntryRepositoryImpl(get(), logger = get(), writeCoordinator = get()) }
    single<MeasurementRepository> { MeasurementRepositoryImpl(get(), logger = get(), writeCoordinator = get()) }
    single<WorkoutPlanRepository> { WorkoutPlanRepositoryImpl(get(), get(), get(), logger = get(), writeCoordinator = get()) }
    single<PlanTransferRepository> {
        PlanTransferRepositoryImpl(
            database = get(),
            planDao = get(),
            templateDao = get(),
            exerciseDao = get(),
            planRepository = get(),
            templateRepository = get(),
            exerciseRepository = get(),
            writeCoordinator = get(),
            logger = get(),
        )
    }
    single<TemplateTransferRepository> { TemplateTransferRepositoryImpl(get(), get(), get(), get()) }
    single<WorkoutSessionRepository> {
        WorkoutSessionRepositoryImpl(
            get(),
            get(),
            get(),
            get(),
            analyticsCacheRepository = get(),
            logger = get(),
            writeCoordinator = get(),
            bodyweightDao = get(),
        )
    }
    single { HevyCsvParser() }
    single<WorkoutImportService> { HevyImporter(get(), get(), get()) }
}
