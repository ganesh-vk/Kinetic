package app.kinetic.workout.data.repository

import app.kinetic.workout.core.logging.Logger
import app.kinetic.workout.core.logging.repositoryFailure
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.core.result.runCatchingCancellable
import app.kinetic.workout.core.time.ClockProvider
import app.kinetic.workout.application.UserDataWriteCoordinator
import app.kinetic.workout.data.local.dao.toDomain
import app.kinetic.workout.data.local.dao.toDomainList
import app.kinetic.workout.data.local.dao.ExerciseDao
import app.kinetic.workout.data.local.dao.ExerciseImportGraph
import app.kinetic.workout.data.local.dao.ExerciseCreationGraph
import app.kinetic.workout.data.local.dao.SessionImportGraph
import app.kinetic.workout.data.local.dao.TemplateImportGraph
import app.kinetic.workout.data.local.dao.SessionReplacementGraph
import app.kinetic.workout.data.local.dao.ExerciseReplacementGraph
import app.kinetic.workout.data.local.dao.WorkoutSessionDao
import app.kinetic.workout.data.local.dao.WorkoutTemplateDao
import app.kinetic.workout.data.local.entity.SessionExerciseEntity
import app.kinetic.workout.data.local.entity.SessionSummaryEntity
import app.kinetic.workout.data.local.entity.WorkoutSessionEntity
import app.kinetic.workout.data.mapper.atStoredPrecision
import app.kinetic.workout.data.mapper.toDomain
import app.kinetic.workout.data.mapper.toEntity
import app.kinetic.workout.data.mapper.toSessionEntity
import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.HistoryFilter
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.model.defaultSetTargets
import app.kinetic.workout.domain.model.validationError
import app.kinetic.workout.domain.model.validWorkoutPhotos
import app.kinetic.workout.domain.model.normalizeSupersetGroups
import app.kinetic.workout.domain.model.withNormalizedSupersets
import app.kinetic.workout.domain.repository.ActiveSessionHeader
import app.kinetic.workout.domain.repository.WorkoutSessionRepository
import app.kinetic.workout.domain.repository.AnalyticsCacheRepository
import app.kinetic.workout.domain.repository.SessionImportResult
import kotlin.time.Duration.Companion.milliseconds
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.datetime.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

private const val NOTES_QUERY_BATCH_SIZE = 900
private const val SESSION_TAG = "WorkoutSessionRepository"

// Personal records are now derived from completed history and user formula settings. Keep the
// legacy Room column populated with its neutral value rather than treating imported PR tags as
// authoritative or persisting a formula-dependent count that becomes stale after edits.
private const val LEGACY_PERSONAL_RECORDS_HIT = 0

@Suppress("LargeClass") // Session graph writes share the same coordinator and persistence boundary.
class WorkoutSessionRepositoryImpl(
    private val sessionDao: WorkoutSessionDao,
    private val exerciseDao: ExerciseDao,
    private val templateDao: WorkoutTemplateDao,
    private val clockProvider: ClockProvider,
    private val logger: Logger? = null,
    private val analyticsCacheRepository: AnalyticsCacheRepository? = null,
    private val writeCoordinator: UserDataWriteCoordinator = UserDataWriteCoordinator(),
    private val bodyweightDao: app.kinetic.workout.data.local.dao.BodyweightEntryDao? = null,
    private val mappingDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : WorkoutSessionRepository {
    private val completedHistoryBump = MutableStateFlow(0L)

    private fun bumpCompletedHistory() {
        completedHistoryBump.update { it + 1L }
    }
    override suspend fun getLatestBodyweightKg(): AppResult<Double> = runCatchingCancellable {
        val weight = bodyweightDao?.getLatestRecordedWeightKg() ?: 0.0
        if (!weight.isFinite() || weight < 0.0) AppResult.Error(DomainError.SessionError.InvalidWeight)
        else AppResult.Success(weight)
    }.getOrElse {
        logger?.repositoryFailure(SESSION_TAG, "Failed to load bodyweight", it)
        AppResult.Error(DomainError.StorageError)
    }

    override suspend fun getActiveSession(): WorkoutSession? =
        sessionDao.getActiveSessionGraph()?.toDomain()

    override suspend fun updateSessionPhotos(sessionId: String, photos: List<String>): AppResult<WorkoutSession> =
        runCatchingCancellable {
            if (!validWorkoutPhotos(photos)) return@runCatchingCancellable AppResult.Error(DomainError.StorageError)
            val result = writeCoordinator.withWrite {
                if (sessionDao.updateSessionPhotos(sessionId, photos.joinToString("\n")) == 0) {
                    AppResult.Error(DomainError.SessionError.NotFound)
                } else {
                    getSessionById(sessionId)
                }
            }
            if (result is AppResult.Success && result.data.status == SessionStatus.COMPLETED) {
                bumpCompletedHistory()
            }
            result
        }.getOrElse { AppResult.Error(DomainError.StorageError) }

    override suspend fun getSessionById(sessionId: String): AppResult<WorkoutSession> =
        runCatchingCancellable {
            val entity = sessionDao.getSessionById(sessionId)
                ?: return AppResult.Error(DomainError.SessionError.NotFound)
            AppResult.Success(buildSessionFromEntity(entity))
        }.getOrElse {
            logger?.repositoryFailure(SESSION_TAG, "Failed to get session", it)
            AppResult.Error(DomainError.StorageError)
        }

    override fun observeActiveSession(): Flow<WorkoutSession?> =
        sessionDao.getActiveSessionFlow()
            .map { graph -> graph?.toDomain() }
            .flowOn(mappingDispatcher)

    override fun observeActiveSessionHeader(): Flow<ActiveSessionHeader?> =
        sessionDao.observeActiveSessionHeader()
            .map { row -> row?.let { ActiveSessionHeader(it.sessionId, it.name, it.startedAt) } }
            .distinctUntilChanged()
            .flowOn(mappingDispatcher)

    override fun observePlanSessions() = completedProjection(sessionDao::completedPlanSessions)

    override fun observeActivity() = completedProjection(sessionDao::completedActivity)

    // Keep live set edits out of the completed-history invalidation path.
    private fun <T> completedProjection(read: suspend () -> List<T>): Flow<List<T>> =
        combine(sessionDao.observeCompletedHistoryTrigger(), completedHistoryBump) { _, _ -> read() }
            .distinctUntilChanged()
            .flowOn(mappingDispatcher)

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeHistory(filter: HistoryFilter): Flow<List<WorkoutSession>> {
        if (filter.status != null && filter.status != SessionStatus.COMPLETED) {
            return sessionDao.observeHistoryGraphs(
                start = filter.dateRange?.start,
                end = filter.dateRange?.endInclusive,
                templateId = filter.templateId,
                status = filter.status.name,
                search = filter.searchQuery,
                limit = filter.limit ?: -1,
                offset = filter.offset,
            ).map { graphs -> graphs.toDomainList() }
                .flowOn(mappingDispatcher)
        }
        return combine(
            sessionDao.observeCompletedHistoryTrigger(),
            completedHistoryBump,
        ) { _, _ -> Unit }
            .flatMapLatest {
                flow {
                    emit(
                        sessionDao.getHistoryGraphs(
                            start = filter.dateRange?.start,
                            end = filter.dateRange?.endInclusive,
                            templateId = filter.templateId,
                            status = filter.status?.name,
                            search = filter.searchQuery,
                            limit = filter.limit ?: -1,
                            offset = filter.offset,
                        ).toDomainList(),
                    )
                }
            }
            .flowOn(mappingDispatcher)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeCompletedSessionsForExercise(exerciseId: String): Flow<List<WorkoutSession>> =
        combine(
            sessionDao.observeCompletedHistoryTrigger(),
            completedHistoryBump,
        ) { _, _ -> Unit }
            .flatMapLatest {
                flow {
                    emit(sessionDao.getCompletedSessionGraphsForExercise(exerciseId).toDomainList())
                }
            }
            .flowOn(mappingDispatcher)

    @OptIn(ExperimentalUuidApi::class)
    @Suppress("LongMethod") // Template graph copy stays in one write.
    override suspend fun startSession(
        templateId: String?,
        name: String,
        description: String?,
        startedAt: Instant?,
        planId: String?,
    ): AppResult<WorkoutSession> =
        runCatchingCancellable {
            writeCoordinator.withWrite {
                if (sessionDao.getActiveSession() != null) {
                    return@withWrite AppResult.Error(DomainError.SessionError.AlreadyActive)
                }

                val now = clockProvider.now()
                val sessionStartTime = startedAt ?: now
                val template = templateId?.let { id -> templateDao.getTemplateById(id) }
                if (templateId != null && template == null) {
                    return@withWrite AppResult.Error(DomainError.TemplateError.NotFound)
                }
                val templateExercises = templateId?.let { templateDao.getExercisesForTemplate(it) }.orEmpty()
                val templateTargetsByExerciseOrder = templateId
                    ?.let { templateDao.getSetTargetsForTemplate(it) }
                    .orEmpty()
                    .groupBy { it.exerciseOrder }
                val session =
                    WorkoutSession(
                        sessionId = Uuid.random().toString(),
                        templateId = templateId,
                        planId = planId,
                        templateNameSnapshot = template?.name,
                        name = name,
                        description = description,
                        startedAt = sessionStartTime,
                    )
                val supersetGroups = normalizeSupersetGroups(templateExercises.map { it.supersetGroup })
                val sessionExercises = templateExercises.mapIndexed { index, templateExercise ->
                    val plannedTargets = templateTargetsByExerciseOrder[templateExercise.exerciseOrder]
                        .orEmpty()
                        .map { it.toDomain() }
                        .ifEmpty { defaultSetTargets(templateExercise.targetSets, templateExercise.targetReps) }
                    ExerciseCreationGraph(
                        sessionExercise = SessionExerciseEntity(
                            sessionId = session.sessionId,
                            exerciseId = templateExercise.exerciseId,
                            exerciseOrder = index,
                            targetSets = plannedTargets.size,
                            targetReps = templateExercise.targetReps,
                            targetWeightKg = templateExercise.targetWeightKg,
                            restBetweenSetsSeconds = templateExercise.restBetweenSetsSeconds,
                            // Template instructions/history are guidance, never a new workout's recorded notes.
                            notes = null,
                            supersetGroup = supersetGroups[index],
                        ),
                        plannedSetTargets = plannedTargets.map { it.toSessionEntity(0) },
                    )
                }
                sessionDao.insertSessionWithExercises(session.toEntity(), sessionExercises)
                AppResult.Success(buildSessionFromEntity(session.toEntity()))
            }
        }.getOrElse {
            logger?.repositoryFailure(SESSION_TAG, "Failed to start session", it)
            AppResult.Error(DomainError.StorageError)
        }

    override suspend fun logSet(sessionId: String, exerciseOrder: Int, set: RecordedSet): AppResult<WorkoutSession> =
        runCatchingCancellable {
            writeCoordinator.withWrite {
                val session = sessionDao.getSessionById(sessionId)
                    ?: return@withWrite AppResult.Error(
                        set.validationError(ExerciseTrackingType.WEIGHT_REPS) ?: DomainError.SessionError.NotFound,
                    )
                if (session.status != SessionStatus.IN_PROGRESS.name) {
                    return@withWrite AppResult.Error(DomainError.SessionError.AlreadyCompleted)
                }

                val exerciseEntity = sessionDao.getSessionExerciseByOrder(sessionId, exerciseOrder)
                    ?: return@withWrite AppResult.Error(DomainError.SessionError.NotFound)
                val exercise = exerciseDao.getExerciseById(exerciseEntity.exerciseId)?.toDomain()
                    ?: return@withWrite AppResult.Error(DomainError.ExerciseError.NotFound)
                set.validationError(exercise.trackingType)?.let { error ->
                    return@withWrite AppResult.Error(error)
                }
                val setOrder = set.id.takeIf { it > 0 }
                    ?: ((sessionDao.getSetsForExercise(exerciseEntity.id).maxOfOrNull { it.setOrder } ?: 0) + 1)
                val otherVolume = sessionDao.getOtherSetsVolumeSum(sessionId, exerciseEntity.id, setOrder)
                if (!(otherVolume + (set.weightKg ?: 0.0) * set.reps).isFinite()) {
                    return@withWrite AppResult.Error(DomainError.SessionError.InvalidWeight)
                }
                sessionDao.insertSets(listOf(set.toEntity(exerciseEntity.id, setOrder)))

                AppResult.Success(buildSessionFromEntity(session))
            }
        }.getOrElse {
            logger?.repositoryFailure(SESSION_TAG, "Failed to log set", it)
            AppResult.Error(DomainError.StorageError)
        }

    override suspend fun deleteSet(sessionId: String, exerciseOrder: Int, setOrder: Int): AppResult<WorkoutSession> =
        runCatchingCancellable {
            writeCoordinator.withWrite {
                val session = sessionDao.getSessionById(sessionId)
                    ?: return@withWrite AppResult.Error(DomainError.SessionError.NotFound)
                if (session.status != SessionStatus.IN_PROGRESS.name) {
                    return@withWrite AppResult.Error(DomainError.SessionError.AlreadyCompleted)
                }

                val exerciseEntity = sessionDao.getSessionExerciseByOrder(sessionId, exerciseOrder)
                    ?: return@withWrite AppResult.Error(DomainError.SessionError.NotFound)
                if (sessionDao.deleteSet(exerciseEntity.id, setOrder) != 1) {
                    return@withWrite AppResult.Error(DomainError.SessionError.NotFound)
                }

                AppResult.Success(buildSessionFromEntity(session))
            }
        }.getOrElse {
            logger?.repositoryFailure(SESSION_TAG, "Failed to delete set", it)
            AppResult.Error(DomainError.StorageError)
        }

    override suspend fun completeSession(sessionId: String, endedAt: Instant?): AppResult<WorkoutSession> =
        completeSessionInternal(sessionId, endedAt)

    override suspend fun completeReviewedSession(
        sessionId: String,
        endedAt: Instant,
        name: String,
        notes: String?,
        template: WorkoutTemplate?,
        expectedTemplate: WorkoutTemplate?,
    ): AppResult<WorkoutSession> = completeSessionInternal(sessionId, endedAt, name, notes, template, expectedTemplate)

    @Suppress("LongMethod", "CyclomaticComplexMethod") // Keep validation, review and optional template writes atomic.
    private suspend fun completeSessionInternal(
        sessionId: String,
        endedAt: Instant?,
        reviewedName: String? = null,
        reviewedNotes: String? = null,
        template: WorkoutTemplate? = null,
        expectedTemplate: WorkoutTemplate? = null,
    ): AppResult<WorkoutSession> =
        runCatchingCancellable {
            val result = writeCoordinator.withWrite {
                val session = sessionDao.getSessionById(sessionId)
                    ?: return@withWrite AppResult.Error(DomainError.SessionError.NotFound)
                if (session.status != SessionStatus.IN_PROGRESS.name) {
                    return@withWrite AppResult.Error(DomainError.SessionError.AlreadyCompleted)
                }

                val allSets = sessionDao.getSetsForSession(sessionId)
                if (allSets.isEmpty()) {
                    return@withWrite AppResult.Error(DomainError.SessionError.NoSetsLogged)
                }
                if (!allSets.sumOf { (it.weightKg ?: 0.0) * it.reps }.isFinite()) {
                    return@withWrite AppResult.Error(DomainError.SessionError.InvalidWeight)
                }

                val now = clockProvider.now()
                val sessionEndTime = endedAt ?: now
                if (sessionEndTime < session.startedAt || reviewedName?.isBlank() == true) {
                    return@withWrite AppResult.Error(DomainError.SessionError.InvalidTime)
                }
                if (template != null && template.id != session.templateId) {
                    return@withWrite AppResult.Error(DomainError.StorageError)
                }
                if (expectedTemplate != null && !storedTemplateMatches(expectedTemplate)) {
                    return@withWrite AppResult.Error(DomainError.SessionError.VersionConflict)
                }
                val notes = if (reviewedName != null) reviewedNotes else session.notes
                val duration = (sessionEndTime.toEpochMilliseconds() - session.startedAt.toEpochMilliseconds()).milliseconds
                val summary =
                    SessionSummaryEntity(
                        sessionId = sessionId,
                        totalSets = allSets.size,
                        completedSets = allSets.count { it.setType != "WARMUP" },
                        totalVolumeKg = allSets.filter { it.setType != "WARMUP" }.sumOf { (it.weightKg ?: 0.0) * it.reps },
                        durationSeconds = duration.inWholeSeconds.takeIf { it > 0 },
                        personalRecordsHit = LEGACY_PERSONAL_RECORDS_HIT,
                        startedAt = session.startedAt,
                        completedAt = sessionEndTime,
                    )
                val updatedRows =
                    sessionDao.completeSessionWithSummary(
                        sessionId = sessionId,
                        endedAt = sessionEndTime,
                        status = SessionStatus.COMPLETED.name,
                        notes = notes,
                        version = session.version + 1,
                        currentVersion = session.version,
                        summary = summary,
                        reviewedName = reviewedName,
                        template = template?.let { updated -> TemplateImportGraph(
                            template = updated.toEntity(),
                            exercises = updated.exercises.withNormalizedSupersets().map { it.toEntity(updated.id) },
                            setTargets = updated.exercises.flatMap { exercise ->
                                exercise.setTargets.map { it.toEntity(updated.id, exercise.order) }
                            },
                        ) },
                    )
                if (updatedRows == 0) {
                    return@withWrite AppResult.Error(DomainError.SessionError.VersionConflict)
                }
                AppResult.Success(
                    buildSessionFromEntity(
                        session.copy(
                            endedAt = sessionEndTime,
                            name = reviewedName ?: session.name,
                            notes = notes,
                            status = SessionStatus.COMPLETED.name,
                            version = session.version + 1,
                        ),
                    ),
                )
            }
            if (result is AppResult.Success) invalidateAnalyticsCache()
            result
        }.getOrElse {
            logger?.repositoryFailure(SESSION_TAG, "Failed to complete session", it)
            AppResult.Error(DomainError.StorageError)
        }

    override suspend fun updateSession(session: WorkoutSession): AppResult<WorkoutSession> =
        runCatchingCancellable {
            if (!validWorkoutPhotos(session.photoUris)) return@runCatchingCancellable AppResult.Error(DomainError.StorageError)
            if (!session.hasValidTimeRange()) {
                return@runCatchingCancellable AppResult.Error(DomainError.SessionError.InvalidTime)
            }
            session.firstInvalidSetError()?.let { error ->
                return@runCatchingCancellable AppResult.Error(error)
            }
            var shouldInvalidateCache = false
            val result = writeCoordinator.withWrite {
                val existing = sessionDao.getSessionById(session.sessionId)
                    ?: return@withWrite AppResult.Error(DomainError.SessionError.NotFound)
                if (session.version != existing.version || session.status.name != existing.status) {
                    return@withWrite AppResult.Error(DomainError.SessionError.VersionConflict)
                }
                val updated = session.copy(version = existing.version + 1)
                val existingSession = buildSessionFromEntity(existing)
                if (session == existingSession) return@withWrite AppResult.Success(existingSession)
                if (session.copy(notes = existingSession.notes, version = existingSession.version) == existingSession) {
                    val updatedRows = sessionDao.updateSessionNotes(
                        sessionId = session.sessionId,
                        notes = session.notes,
                        version = updated.version,
                        currentVersion = existing.version,
                    )
                    if (updatedRows == 0) {
                        return@withWrite AppResult.Error(DomainError.SessionError.VersionConflict)
                    }
                    if (existing.status == SessionStatus.COMPLETED.name) {
                        bumpCompletedHistory()
                    }
                    return@withWrite AppResult.Success(updated)
                }
                val graph = replacementGraph(updated, existing)
                if (graph.hasDuplicateOrders()) {
                    return@withWrite AppResult.Error(DomainError.SessionError.InvalidExerciseOrder)
                }
                if (!sessionDao.replaceSession(graph)) {
                    return@withWrite AppResult.Error(DomainError.SessionError.VersionConflict)
                }
                shouldInvalidateCache = existing.status == SessionStatus.COMPLETED.name
                AppResult.Success(buildSessionFromEntity(updated.toEntity()))
            }
            if (shouldInvalidateCache) {
                bumpCompletedHistory()
                invalidateAnalyticsCache()
            }
            result
        }.getOrElse {
            logger?.repositoryFailure(SESSION_TAG, "Failed to update session", it)
            AppResult.Error(DomainError.StorageError)
        }

    override suspend fun saveHistoricDraft(
        session: WorkoutSession,
        originalExercises: Map<String, Exercise?>,
        editedExercises: Map<String, Exercise>,
        isNew: Boolean,
    ): AppResult<WorkoutSession> = runCatchingCancellable {
        if (session.status != SessionStatus.COMPLETED || !session.hasValidTimeRange() || !validWorkoutPhotos(session.photoUris)) {
            return@runCatchingCancellable AppResult.Error(DomainError.SessionError.InvalidTime)
        }
        session.firstInvalidSetError()?.let { return@runCatchingCancellable AppResult.Error(it) }
        if (!originalExercises.keys.containsAll(editedExercises.keys)) {
            return@runCatchingCancellable AppResult.Error(DomainError.SessionError.VersionConflict)
        }
        if (isNew && session.exercises.none { it.sets.isNotEmpty() }) {
            return@runCatchingCancellable AppResult.Error(DomainError.SessionError.NoSetsLogged)
        }
        val result = writeCoordinator.withWrite {
            // Other workouts' sets must stay valid for the stored tracking type.
            if (editedExercises.any { (id, edited) ->
                    originalExercises[id]?.let { it.trackingType != edited.trackingType } == true &&
                        exerciseDao.countRecordedSetsOutsideSession(id, session.sessionId) > 0
                }
            ) {
                return@withWrite AppResult.Error(DomainError.ExerciseError.IncompatibleTrackingType)
            }
            val originals = originalExercises.mapValues { it.value?.toEntity()?.atStoredPrecision() }
            val edits = editedExercises.values.map { it.toEntity() }
            // Negative occurrence IDs belong only to the editor draft; Room allocates new rows.
            val persistedSession = session.copy(exercises = session.exercises.map {
                it.copy(sessionExerciseId = it.sessionExerciseId.coerceAtLeast(0))
            })
            if (isNew) {
                if (!sessionDao.insertHistoricDraft(importGraph(persistedSession), originals, edits)) {
                    return@withWrite AppResult.Error(DomainError.SessionError.VersionConflict)
                }
            } else {
                val existing = sessionDao.getSessionById(session.sessionId)
                    ?: return@withWrite AppResult.Error(DomainError.SessionError.NotFound)
                if (existing.version != session.version || existing.status != session.status.name) {
                    return@withWrite AppResult.Error(DomainError.SessionError.VersionConflict)
                }
                val updated = persistedSession.copy(version = session.version + 1)
                val graph = replacementGraph(updated, existing)
                if (graph.hasDuplicateOrders()) {
                    return@withWrite AppResult.Error(DomainError.SessionError.InvalidExerciseOrder)
                }
                if (!sessionDao.saveHistoricDraft(graph, originals, edits)) {
                    return@withWrite AppResult.Error(DomainError.SessionError.VersionConflict)
                }
            }
            AppResult.Success(buildSessionFromEntity(checkNotNull(sessionDao.getSessionById(session.sessionId))))
        }
        if (result is AppResult.Success) invalidateAnalyticsCache()
        result
    }.getOrElse {
        logger?.repositoryFailure(SESSION_TAG, "Failed to save historic draft", it)
        AppResult.Error(DomainError.StorageError)
    }

    override suspend fun createHistoricSession(session: WorkoutSession): AppResult<WorkoutSession> {
        if (session.status != SessionStatus.COMPLETED || !session.hasValidTimeRange()) {
            return AppResult.Error(DomainError.SessionError.InvalidTime)
        }
        session.firstInvalidSetError()?.let { error ->
            return AppResult.Error(error)
        }
        if (session.exercises.none { it.sets.isNotEmpty() }) {
            return AppResult.Error(DomainError.SessionError.NoSetsLogged)
        }
        return when (val result = importCompletedSessions(listOf(session))) {
            is AppResult.Success -> if (result.data.importedWorkouts == 1) {
                getSessionById(session.sessionId)
            } else {
                AppResult.Error(DomainError.SessionError.AlreadyExists)
            }
            is AppResult.Error -> result
        }
    }

    override suspend fun importCompletedSessions(sessions: List<WorkoutSession>): AppResult<SessionImportResult> =
        importCompletedSessionsAndTemplates(sessions, emptyList())

    override suspend fun importCompletedSessionsAndTemplates(
        sessions: List<WorkoutSession>,
        templates: List<WorkoutTemplate>,
    ): AppResult<SessionImportResult> =
        runCatchingCancellable {
            if (sessions.any { it.status != SessionStatus.COMPLETED || it.endedAt == null }) {
                return@runCatchingCancellable AppResult.Error(DomainError.SessionError.ImportFailed)
            }
            if (sessions.any { !validWorkoutPhotos(it.photoUris) }) return@runCatchingCancellable AppResult.Error(DomainError.StorageError)
            sessions.firstImportSetError()?.let { error ->
                return@runCatchingCancellable AppResult.Error(error)
            }
            val graphs = sessions.map { session ->
                val endedAt = requireNotNull(session.endedAt)
                val allSets = session.exercises.flatMap { it.sets }
                SessionImportGraph(
                    session = session.toEntity(),
                    exercises = session.exercises.withNormalizedSupersets().map { exercise ->
                        ExerciseImportGraph(
                            exercise = exercise.exercise.toEntity(),
                            sessionExercise = exercise.toEntity(session.sessionId),
                            sets = exercise.sets.mapIndexed { index, set -> set.toEntity(0, index + 1) },
                            plannedSetTargets = exercise.plannedSetTargets.mapIndexed { index, target ->
                                target.copy(order = index + 1).toSessionEntity(0)
                            },
                        )
                    },
                    summary = SessionSummaryEntity(
                        sessionId = session.sessionId,
                        totalSets = allSets.size,
                        completedSets = allSets.count { it.setType != app.kinetic.workout.domain.model.SetType.Warmup },
                        totalVolumeKg = allSets.filter { it.setType != app.kinetic.workout.domain.model.SetType.Warmup }
                            .sumOf { (it.weightKg ?: 0.0) * it.reps },
                        durationSeconds = session.actualDuration?.inWholeSeconds?.takeIf { it > 0 },
                        personalRecordsHit = LEGACY_PERSONAL_RECORDS_HIT,
                        startedAt = session.startedAt,
                        completedAt = endedAt,
                    ),
                )
            }
            val templateGraphs = templates.map { template ->
                TemplateImportGraph(
                    template = template.toEntity(),
                    exercises = template.exercises.withNormalizedSupersets().map { it.toEntity(template.id) },
                    setTargets = template.exercises.flatMap { exercise ->
                        exercise.setTargets.map { it.toEntity(template.id, exercise.order) }
                    },
                )
            }
            val importResult = writeCoordinator.withWrite {
                val imported = sessionDao.importCompletedSessionsAndTemplates(graphs, templateGraphs.withoutTakenNames())
                SessionImportResult(
                    importedWorkouts = imported.importedWorkouts,
                    skippedWorkouts = sessions.size - imported.importedWorkouts,
                    importedTemplates = imported.importedTemplates,
                )
            }
            if (importResult.importedWorkouts > 0) invalidateAnalyticsCache()
            AppResult.Success(importResult)
        }.getOrElse {
            logger?.repositoryFailure(SESSION_TAG, "Failed to import completed sessions", it)
            AppResult.Error(DomainError.SessionError.ImportFailed)
        }

    /** Template names are unique ignoring case; an existing name keeps the user's template. */
    private suspend fun List<TemplateImportGraph>.withoutTakenNames(): List<TemplateImportGraph> {
        val takenNames = templateDao.getTemplateNames()
        return filter { graph -> takenNames.none { it.trim().equals(graph.template.name.trim(), ignoreCase = true) } }
    }

    private fun importGraph(session: WorkoutSession): SessionImportGraph {
        val endedAt = requireNotNull(session.endedAt)
        val allSets = session.exercises.flatMap { it.sets }
        return SessionImportGraph(
            session = session.toEntity(),
            exercises = session.exercises.withNormalizedSupersets().map { exercise ->
                ExerciseImportGraph(
                    exercise = exercise.exercise.toEntity(),
                    sessionExercise = exercise.toEntity(session.sessionId),
                    sets = exercise.sets.mapIndexed { index, set -> set.toEntity(0, index + 1) },
                    plannedSetTargets = exercise.plannedSetTargets.mapIndexed { index, target ->
                        target.copy(order = index + 1).toSessionEntity(0)
                    },
                )
            },
            summary = SessionSummaryEntity(
                sessionId = session.sessionId,
                totalSets = allSets.size,
                completedSets = allSets.count { it.setType != app.kinetic.workout.domain.model.SetType.Warmup },
                totalVolumeKg = allSets.filter { it.setType != app.kinetic.workout.domain.model.SetType.Warmup }
                    .sumOf { (it.weightKg ?: 0.0) * it.reps },
                durationSeconds = session.actualDuration?.inWholeSeconds?.takeIf { it > 0 },
                personalRecordsHit = LEGACY_PERSONAL_RECORDS_HIT,
                startedAt = session.startedAt,
                completedAt = endedAt,
            ),
        )
    }

    override suspend fun deleteSession(sessionId: String): AppResult<Unit> =
        runCatchingCancellable {
            var shouldInvalidateCache = false
            val result = writeCoordinator.withWrite {
                val entity = sessionDao.getSessionById(sessionId)
                if (entity != null) {
                    sessionDao.deleteSession(entity)
                    shouldInvalidateCache = entity.status == SessionStatus.COMPLETED.name
                    AppResult.Success(Unit)
                } else {
                    AppResult.Error(DomainError.SessionError.NotFound)
                }
            }
            if (shouldInvalidateCache) {
                bumpCompletedHistory()
                invalidateAnalyticsCache()
            }
            result
        }.getOrElse {
            logger?.repositoryFailure(SESSION_TAG, "Failed to delete session", it)
            AppResult.Error(DomainError.StorageError)
        }

    override suspend fun getLastSetsForExercise(exerciseId: String): List<RecordedSet> =
        sessionDao.getLastSetsForExercise(exerciseId).map { it.toDomain() }

    override suspend fun addExerciseToSession(
        sessionId: String,
        exerciseId: String,
        order: Int,
    ): AppResult<WorkoutSession> =
        runCatchingCancellable {
            writeCoordinator.withWrite {
                val session = sessionDao.getSessionById(sessionId)
                    ?: return@withWrite AppResult.Error(DomainError.SessionError.NotFound)
                if (session.status != SessionStatus.IN_PROGRESS.name) {
                    return@withWrite AppResult.Error(DomainError.SessionError.AlreadyCompleted)
                }
                exerciseDao.getExerciseById(exerciseId)
                    ?: return@withWrite AppResult.Error(DomainError.ExerciseError.NotFound)

                val nextOrder = (sessionDao.getExercisesForSession(sessionId).maxOfOrNull { it.exerciseOrder } ?: -1) + 1
                sessionDao.insertExercises(
                    listOf(
                        SessionExerciseEntity(
                            sessionId = sessionId,
                            exerciseId = exerciseId,
                            exerciseOrder = nextOrder,
                            targetSets = 3,
                            targetReps = null,
                            targetWeightKg = null,
                            restBetweenSetsSeconds = 0,
                            notes = null,
                        ),
                    ),
                )
                AppResult.Success(buildSessionFromEntity(session))
            }
        }.getOrElse {
            logger?.repositoryFailure(SESSION_TAG, "Failed to add exercise to session", it)
            AppResult.Error(DomainError.StorageError)
        }

    override suspend fun swapExerciseInSession(
        sessionId: String,
        oldExerciseOrder: Int,
        newExerciseId: String,
    ): AppResult<WorkoutSession> =
        runCatchingCancellable {
            writeCoordinator.withWrite {
                val session = sessionDao.getSessionById(sessionId)
                    ?: return@withWrite AppResult.Error(DomainError.SessionError.NotFound)
                if (session.status != SessionStatus.IN_PROGRESS.name) {
                    return@withWrite AppResult.Error(DomainError.SessionError.AlreadyCompleted)
                }
                exerciseDao.getExerciseById(newExerciseId)
                    ?: return@withWrite AppResult.Error(DomainError.ExerciseError.NotFound)

                val swapped = sessionDao.swapExerciseAtomically(
                    sessionId = sessionId,
                    oldExerciseOrder = oldExerciseOrder,
                    replacement = SessionExerciseEntity(
                        sessionId = sessionId,
                        exerciseId = newExerciseId,
                        exerciseOrder = oldExerciseOrder,
                        targetSets = 3,
                        targetReps = null,
                        targetWeightKg = null,
                        restBetweenSetsSeconds = 0,
                        notes = null,
                    ),
                )
                if (!swapped) return@withWrite AppResult.Error(DomainError.SessionError.NotFound)
                AppResult.Success(buildSessionFromEntity(session))
            }
        }.getOrElse {
            logger?.repositoryFailure(SESSION_TAG, "Failed to swap exercise in session", it)
            AppResult.Error(DomainError.StorageError)
        }

    override suspend fun reorderExercises(sessionId: String, sessionExerciseIds: List<Long>): AppResult<Unit> =
        runCatchingCancellable {
            writeCoordinator.withWrite {
                val session = sessionDao.getSessionById(sessionId)
                    ?: return@withWrite AppResult.Error(DomainError.SessionError.NotFound)
                if (session.status != SessionStatus.IN_PROGRESS.name) {
                    return@withWrite AppResult.Error(DomainError.SessionError.AlreadyCompleted)
                }
                if (!sessionDao.reorderExercisesAtomically(sessionId, sessionExerciseIds)) {
                    return@withWrite AppResult.Error(DomainError.SessionError.InvalidExerciseOrder)
                }
                AppResult.Success(Unit)
            }
        }.getOrElse {
            logger?.repositoryFailure(SESSION_TAG, "Failed to reorder exercises", it)
            AppResult.Error(DomainError.StorageError)
        }

    override suspend fun updateExerciseNotes(
        sessionId: String,
        exerciseOrder: Int,
        notes: String?,
    ): AppResult<WorkoutSession> =
        runCatchingCancellable {
            writeCoordinator.withWrite {
                val session = sessionDao.getSessionById(sessionId)
                    ?: return@withWrite AppResult.Error(DomainError.SessionError.NotFound)
                if (session.status != SessionStatus.IN_PROGRESS.name) {
                    return@withWrite AppResult.Error(DomainError.SessionError.AlreadyCompleted)
                }
                sessionDao.updateExerciseNotes(sessionId, exerciseOrder, notes)
                AppResult.Success(buildSessionFromEntity(session))
            }
        }.getOrElse {
            logger?.repositoryFailure(SESSION_TAG, "Failed to update exercise notes", it)
            AppResult.Error(DomainError.StorageError)
        }

    override suspend fun getLastExerciseNotes(exerciseId: String): String? =
        sessionDao.getLastExerciseNotes(exerciseId)

    override suspend fun updateExerciseNotesById(
        sessionId: String,
        occurrenceId: Long,
        notes: String?,
    ): AppResult<WorkoutSession> = runCatchingCancellable {
        writeCoordinator.withWrite {
            val session = sessionDao.getSessionById(sessionId)
                ?: return@withWrite AppResult.Error(DomainError.SessionError.NotFound)
            if (session.status != SessionStatus.IN_PROGRESS.name) {
                return@withWrite AppResult.Error(DomainError.SessionError.AlreadyCompleted)
            }
            if (sessionDao.updateExerciseNotesById(sessionId, occurrenceId, notes) != 1) {
                return@withWrite AppResult.Error(DomainError.SessionError.NotFound)
            }
            AppResult.Success(buildSessionFromEntity(session))
        }
    }.getOrElse { AppResult.Error(DomainError.StorageError) }

    override suspend fun updateExerciseRest(
        sessionId: String,
        occurrenceId: Long,
        seconds: Int,
    ): AppResult<WorkoutSession> = runCatchingCancellable {
        writeCoordinator.withWrite {
            val session = sessionDao.getSessionById(sessionId)
                ?: return@withWrite AppResult.Error(DomainError.SessionError.NotFound)
            if (session.status != SessionStatus.IN_PROGRESS.name || seconds < 0) {
                return@withWrite AppResult.Error(DomainError.SessionError.AlreadyCompleted)
            }
            if (!sessionDao.updateExerciseRestAndDefault(sessionId, occurrenceId, seconds)) {
                return@withWrite AppResult.Error(DomainError.SessionError.NotFound)
            }
            AppResult.Success(buildSessionFromEntity(session))
        }
    }.getOrElse { AppResult.Error(DomainError.StorageError) }

    override suspend fun updateSupersetGroups(
        sessionId: String,
        groupsByOccurrenceId: Map<Long, Int?>,
    ): AppResult<WorkoutSession> = runCatchingCancellable {
        writeCoordinator.withWrite {
            val session = sessionDao.getSessionById(sessionId)
                ?: return@withWrite AppResult.Error(DomainError.SessionError.NotFound)
            if (session.status != SessionStatus.IN_PROGRESS.name) {
                return@withWrite AppResult.Error(DomainError.SessionError.AlreadyCompleted)
            }
            if (!sessionDao.updateSupersetGroupsAtomically(sessionId, groupsByOccurrenceId)) {
                return@withWrite AppResult.Error(DomainError.SessionError.NotFound)
            }
            AppResult.Success(buildSessionFromEntity(session))
        }
    }.getOrElse {
        logger?.repositoryFailure(SESSION_TAG, "Failed to update supersets", it)
        AppResult.Error(DomainError.StorageError)
    }

    override suspend fun getLastExerciseNotes(exerciseIds: List<String>): Map<String, String?> {
        val notes = mutableMapOf<String, String?>()
        exerciseIds.forEach { notes[it] = null }
        // Stay below the SQLite bind limit on supported Android versions.
        notes.keys.toList().chunked(NOTES_QUERY_BATCH_SIZE).forEach { batch ->
            sessionDao.getLastExerciseNotes(batch).forEach { notes[it.exerciseId] = it.notes }
        }
        return notes
    }

    /**
     * Compares the stored template graph with [expected] as the read model loads it: target set
     * counts come from the target rows, so a stale stored `target_sets` value is not a change.
     */
    private suspend fun storedTemplateMatches(expected: WorkoutTemplate): Boolean {
        val storedTargets = templateDao.getSetTargetsForTemplate(expected.id)
        val stored = templateDao.getExercisesForTemplate(expected.id)
        val storedGroups = normalizeSupersetGroups(stored.map { it.supersetGroup })
        val storedExercises = stored.mapIndexed { index, exercise ->
            exercise.copy(
                id = 0,
                targetSets = storedTargets.count { it.exerciseOrder == exercise.exerciseOrder },
                supersetGroup = storedGroups[index],
            )
        }
        val expectedExercises = expected.exercises.sortedBy { it.order }.withNormalizedSupersets()
        return templateDao.getTemplateById(expected.id) == expected.toEntity() &&
            storedExercises == expectedExercises.map { it.toEntity(expected.id).copy(targetSets = it.setTargets.size) } &&
            storedTargets.map { it.copy(id = 0) } == expectedExercises.flatMap { exercise ->
                exercise.setTargets.map { it.toEntity(expected.id, exercise.order) }
            }
    }

    private suspend fun buildSessionFromEntity(entity: WorkoutSessionEntity): WorkoutSession {
        return checkNotNull(sessionDao.getSessionGraph(entity.sessionId)).toDomain()
    }

    /** Replacement inserts children with REPLACE, so a repeated order would silently delete rows. */
    private fun SessionReplacementGraph.hasDuplicateOrders(): Boolean {
        fun List<Int>.hasDuplicates() = size != toSet().size
        return exercises.map { it.sessionExercise.exerciseOrder }.hasDuplicates() ||
            exercises.any { exercise ->
                exercise.sets.map { it.setOrder }.hasDuplicates() ||
                    exercise.plannedSetTargets.map { it.setOrder }.hasDuplicates()
            }
    }

    private fun replacementGraph(session: WorkoutSession, existing: WorkoutSessionEntity): SessionReplacementGraph {
        val allSets = session.exercises.flatMap { it.sets }
        val summary = if (session.status == SessionStatus.COMPLETED) {
            val completedAt = requireNotNull(session.endedAt)
            SessionSummaryEntity(
                sessionId = session.sessionId,
                totalSets = allSets.size,
                completedSets = allSets.count { it.setType != app.kinetic.workout.domain.model.SetType.Warmup },
                totalVolumeKg = allSets.filter { it.setType != app.kinetic.workout.domain.model.SetType.Warmup }
                    .sumOf { (it.weightKg ?: 0.0) * it.reps },
                durationSeconds = session.actualDuration?.inWholeSeconds?.takeIf { it > 0 },
                personalRecordsHit = LEGACY_PERSONAL_RECORDS_HIT,
                startedAt = session.startedAt,
                completedAt = completedAt,
            )
        } else {
            null
        }
        return SessionReplacementGraph(
            session = session.toEntity().copy(rowId = existing.rowId),
            exercises = session.exercises.withNormalizedSupersets().map { exercise ->
                ExerciseReplacementGraph(
                    sessionExercise = exercise.toEntity(session.sessionId),
                    sets = exercise.sets.mapIndexed { index, set ->
                        set.toEntity(0, set.id.takeIf { it > 0 } ?: index + 1)
                    },
                    plannedSetTargets = exercise.plannedSetTargets.mapIndexed { index, target ->
                        target.copy(order = target.order.takeIf { it > 0 } ?: index + 1).toSessionEntity(0)
                    },
                )
            },
            summary = summary,
        )
    }

    private suspend fun invalidateAnalyticsCache() {
        runCatchingCancellable { analyticsCacheRepository?.invalidate() }
    }

    private fun WorkoutSession.hasValidTimeRange(): Boolean = when (status) {
        SessionStatus.IN_PROGRESS -> endedAt == null
        SessionStatus.COMPLETED, SessionStatus.DISCARDED -> endedAt != null && endedAt >= startedAt
    }

    private fun WorkoutSession.firstInvalidSetError(): DomainError.SessionError? {
        if (!exercises.flatMap { it.sets }.sumOf { (it.weightKg ?: 0.0) * it.reps }.isFinite()) {
            return DomainError.SessionError.InvalidWeight
        }
        return exercises.asSequence()
            .flatMap { exercise ->
                exercise.sets.asSequence().map { set ->
                    val error = set.validationError(
                        trackingType = exercise.exercise.trackingType,
                        requireCompleteValues = false,
                    )
                    if (error == null) {
                        null
                    } else if (exercise.exercise.trackingType == ExerciseTrackingType.DURATION) {
                        DomainError.SessionError.InvalidDuration
                    } else {
                        DomainError.SessionError.InvalidWeight
                    }
                }
            }
            .filterNotNull()
            .firstOrNull()
    }

    private fun List<WorkoutSession>.firstImportSetError(): DomainError.SessionError? =
        asSequence().mapNotNull { it.firstInvalidSetError() }.firstOrNull()
}
