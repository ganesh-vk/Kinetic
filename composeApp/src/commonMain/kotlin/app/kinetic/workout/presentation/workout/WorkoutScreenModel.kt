package app.kinetic.workout.presentation.workout

import app.kinetic.workout.domain.model.WorkoutPlan
import app.kinetic.workout.domain.model.WorkoutPlanDay
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.repository.TemplateImportPreview
import app.kinetic.workout.domain.repository.TemplateTransferRepository
import app.kinetic.workout.domain.model.CompletedPlanSession
import app.kinetic.workout.domain.model.WorkoutPlanProgress
import app.kinetic.workout.domain.model.calculateWorkoutPlanProgress
import app.kinetic.workout.domain.model.calculateWorkoutPlanTimeline
import app.kinetic.workout.domain.model.ProgressionDeloadReduction
import app.kinetic.workout.domain.model.WorkoutPlanPhase
import app.kinetic.workout.domain.model.withDeloadSetTargets
import app.kinetic.workout.domain.model.preferences.FirstDayOfWeek
import app.kinetic.workout.domain.model.preferences.PlanAdherenceEvent
import app.kinetic.workout.domain.model.preferences.WorkoutPreferences
import app.kinetic.workout.domain.model.preferences.originalOccurrenceDate
import app.kinetic.workout.domain.model.preferences.withPlanAdherenceEvent
import app.kinetic.workout.domain.model.toWorkoutTemplate
import app.kinetic.workout.domain.model.renumberContiguously
import app.kinetic.workout.application.PlannedWorkout
import app.kinetic.workout.domain.usecase.PlanUseCases
import app.kinetic.workout.domain.usecase.SessionUseCases
import app.kinetic.workout.domain.usecase.UserUseCases
import app.kinetic.workout.domain.usecase.TemplateUseCases
import app.kinetic.workout.domain.usecase.plan.PlanTransferUseCases
import app.kinetic.workout.domain.model.planshare.PlanImportPreview
import app.kinetic.workout.application.UserDataWriteCoordinator
import app.kinetic.workout.application.WorkoutProgressionCoordinator
import app.kinetic.workout.presentation.BaseScreenModel
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

data class WorkoutUiState(
    val activePlan: WorkoutPlan? = null,
    val plans: List<WorkoutPlan> = emptyList(),
    val planProgress: WorkoutPlanProgress? = null,
    val nextWorkoutDay: WorkoutPlanDay? = null,
    val isLoading: Boolean = true,
    val message: String? = null,
    val templates: List<WorkoutTemplate> = emptyList(),
    val templateImportPreview: TemplateImportPreview? = null,
    val isTemplateTransferBusy: Boolean = false,
    val planImportPreview: PlanImportPreview? = null,
    val isPlanTransferBusy: Boolean = false,
    val upNextWorkout: PlanSchedule? = null,
    val scheduledWeekdays: List<Int> = emptyList(),
    val firstDayOfWeek: FirstDayOfWeek = FirstDayOfWeek.MONDAY,
    val isScheduleBusy: Boolean = false,
    val isPlanLifecycleBusy: Boolean = false,
    val completionPromptPlanId: String? = null,
)

@Suppress("LargeClass")
class WorkoutScreenModel(
    private val planUseCases: PlanUseCases,
    private val sessionUseCases: SessionUseCases,
    private val userUseCases: UserUseCases,
    private val templateUseCases: TemplateUseCases,
    private val writeCoordinator: UserDataWriteCoordinator = UserDataWriteCoordinator(),
    private val progressionCoordinator: WorkoutProgressionCoordinator = WorkoutProgressionCoordinator(),
    private val now: () -> Instant = { Clock.System.now() },
    private val timeZone: () -> TimeZone = { TimeZone.currentSystemDefault() },
    private val templateTransferRepository: TemplateTransferRepository? = null,
    private val planTransferUseCases: PlanTransferUseCases? = null,
) : BaseScreenModel() {
    private val _uiState = MutableStateFlow(WorkoutUiState())
    val uiState: StateFlow<WorkoutUiState> = _uiState.asStateFlow()

    private var selectedPlanId: String? = null
    private var lastCompletedPlanId: String? = null
    private var lastCompletedDayIndex: Int? = null
    private var workoutPreferences: WorkoutPreferences? = null
    private var templateOrder: List<String> = emptyList()
    private var completedSessions: List<CompletedPlanSession> = emptyList()
    private var firstDayOfWeek: FirstDayOfWeek = FirstDayOfWeek.MONDAY
    private var isRemovingPlanDay = false
    private val dismissedCompletionPlanIds = mutableSetOf<String>()
    private val templates = templateUseCases.getAll()
        .distinctUntilChanged()
        .shareIn(scope, SharingStarted.Eagerly, replay = 1)

    init {
        loadPlans()
        loadTemplates()
        loadPlanProgress()
    }

    private fun loadTemplates() {
        scope.launch {
            templates.collect { list ->
                _uiState.value = _uiState.value.copy(templates = orderTemplates(list))
            }
        }
    }

    private fun loadPlans() {
        scope.launch {
            val users = userUseCases.observeUser().distinctUntilChanged()
            planUseCases.getAll()
                .distinctUntilChanged()
                .combine(templates) { plans, templates ->
                    refreshPlanTemplates(plans, templates)
                }
                .distinctUntilChanged()
                .combine(users) { plans, user ->
                plans to user?.preferences
                }
                .distinctUntilChanged()
                .collect { (plans, preferences) ->
                    workoutPreferences = preferences?.workout
                    templateOrder = workoutPreferences?.templateOrder.orEmpty()
                    _uiState.value = _uiState.value.copy(templates = orderTemplates(_uiState.value.templates))
                    firstDayOfWeek = preferences?.user?.firstDayOfWeek ?: FirstDayOfWeek.MONDAY
                    lastCompletedPlanId = workoutPreferences?.lastCompletedPlanId
                    lastCompletedDayIndex = workoutPreferences?.lastCompletedPlanDayIndex
                    selectedPlanId = workoutPreferences?.selectedPlanId
                    updatePlanState(plans)
                }
        }
    }

    private fun orderTemplates(list: List<WorkoutTemplate>): List<WorkoutTemplate> =
        list.sortedWith(compareBy<WorkoutTemplate> { templateOrder.indexOf(it.id).let { index ->
            if (index < 0) Int.MAX_VALUE else index
        } }.thenBy { it.name.lowercase() })

    fun moveTemplate(templateId: String, offset: Int) {
        val current = _uiState.value.templates
        val from = current.indexOfFirst { it.id == templateId }
        val to = from + offset
        if (_uiState.value.isTemplateTransferBusy || from !in current.indices || to !in current.indices) return
        val previous = templateOrder
        val reordered = current.toMutableList().apply { add(to, removeAt(from)) }
        templateOrder = reordered.map { it.id }
        val newOrder = templateOrder
        _uiState.value = _uiState.value.copy(templates = reordered, isTemplateTransferBusy = true)
        val generation = writeCoordinator.currentGeneration()
        scope.launch {
            val result = userUseCases.updatePreferences(
                { prefs -> prefs.copy(workout = prefs.workout.copy(templateOrder = newOrder)) }, generation,
            )
            if (result is AppResult.Error) {
                templateOrder = previous
                _uiState.value = _uiState.value.copy(
                    templates = orderTemplates(_uiState.value.templates),
                    message = "Could not reorder templates. Please try again.",
                )
            }
            _uiState.value = _uiState.value.copy(isTemplateTransferBusy = false)
        }
    }

    fun exportTemplate(template: WorkoutTemplate, onReady: (String) -> Unit) {
        when (val result = templateTransferRepository?.export(template)) {
            is AppResult.Success -> onReady(result.data)
            else -> _uiState.value = _uiState.value.copy(message = "Could not export template.")
        }
    }

    fun previewImportedTemplate(contents: String) {
        scope.launch {
            when (val result = templateTransferRepository?.preview(contents)) {
                is AppResult.Success -> _uiState.value = _uiState.value.copy(templateImportPreview = result.data, message = null)
                else -> _uiState.value = _uiState.value.copy(
                    message = "Invalid or unsupported template file.", templateImportPreview = null,
                )
            }
        }
    }

    fun cancelTemplateImport() {
        _uiState.value = _uiState.value.copy(templateImportPreview = null, message = null)
    }

    fun setTemplateTransferError(message: String) {
        _uiState.value = _uiState.value.copy(message = message)
    }

    fun importPreviewedTemplate() {
        val preview = _uiState.value.templateImportPreview ?: return
        if (_uiState.value.isTemplateTransferBusy) return
        _uiState.value = _uiState.value.copy(isTemplateTransferBusy = true)
        scope.launch {
            val result = templateTransferRepository?.import(preview)
            _uiState.value = _uiState.value.copy(
                isTemplateTransferBusy = false,
                templateImportPreview = if (result is AppResult.Success) null else preview,
                message = when (result) {
                    is AppResult.Success -> "Imported '${result.data}'"
                    is AppResult.Error -> if (result.error == DomainError.TemplateError.AlreadyExists) {
                        "Name now in use. Cancel and import again."
                    } else {
                        "Could not import template. Please try again."
                    }
                    null -> "Could not import template. Please try again."
                },
            )
        }
    }

    fun exportPlan(planId: String, onReady: (String) -> Unit) {
        val transfer = planTransferUseCases ?: return
        if (_uiState.value.isPlanTransferBusy) return
        _uiState.value = _uiState.value.copy(isPlanTransferBusy = true)
        scope.launch {
            val result = transfer.export(planId)
            _uiState.value = _uiState.value.copy(
                isPlanTransferBusy = false,
                message = if (result is AppResult.Error) "Could not export routine." else _uiState.value.message,
            )
            if (result is AppResult.Success) onReady(result.data)
        }
    }

    fun previewImportedPlan(contents: String) {
        val transfer = planTransferUseCases ?: return
        if (_uiState.value.isPlanTransferBusy) return
        _uiState.value = _uiState.value.copy(isPlanTransferBusy = true)
        scope.launch {
            val result = transfer.previewImport(contents)
            _uiState.value = _uiState.value.copy(
                isPlanTransferBusy = false,
                planImportPreview = (result as? AppResult.Success)?.data,
                message = if (result is AppResult.Error) "Invalid or unsupported routine file." else null,
            )
        }
    }

    fun cancelPlanImport() {
        _uiState.value = _uiState.value.copy(planImportPreview = null)
    }

    fun importPreviewedPlan(exerciseChoices: Map<String, String?>) {
        val transfer = planTransferUseCases ?: return
        val preview = _uiState.value.planImportPreview ?: return
        if (_uiState.value.isPlanTransferBusy) return
        _uiState.value = _uiState.value.copy(isPlanTransferBusy = true)
        scope.launch {
            val result = transfer.import(preview.withExerciseChoices(exerciseChoices))
            _uiState.value = _uiState.value.copy(
                isPlanTransferBusy = false,
                planImportPreview = null,
                message = if (result is AppResult.Success) {
                    "Imported '${preview.plannedPlanName}'"
                } else {
                    "Could not import routine. Nothing was changed."
                },
            )
        }
    }

    private fun refreshPlanTemplates(
        plans: List<WorkoutPlan>,
        templates: List<WorkoutTemplate>,
    ): List<WorkoutPlan> {
        val templatesById = templates.associateBy { it.id }
        return plans.map { plan ->
            plan.copy(
                days = plan.days.map { day ->
                    day.template?.id?.let { templateId ->
                        day.copy(template = templatesById[templateId])
                    } ?: day
                },
            )
        }
    }

    private fun updatePlanState(plans: List<WorkoutPlan>) {
        val requestedPlanId = selectedPlanId
        val active = plans.firstOrNull { it.id == requestedPlanId && !it.isArchived }
            ?: plans.firstOrNull { !it.isArchived }
        val upNextWorkout = scheduledWorkout(
            plan = active,
            preferences = workoutPreferences,
            firstDayOfWeek = firstDayOfWeek,
            today = today(),
        )
        selectedPlanId = active?.id
        if (requestedPlanId != null && requestedPlanId != active?.id) {
            persistSelectedPlan(active?.id)
        }
        val progress = active?.let { plan ->
            calculateWorkoutPlanProgress(plan, completedSessions, now(), timeZone())
        }
        val completionPromptPlanId = when {
            progress?.isComplete == true && active?.id !in dismissedCompletionPlanIds -> active?.id
            progress?.isComplete != true -> null
            else -> _uiState.value.completionPromptPlanId
        }
        _uiState.value = _uiState.value.copy(
            activePlan = active,
            plans = plans,
            planProgress = progress,
            nextWorkoutDay = upNextWorkout?.day ?: getNextWorkoutDayForPlan(active),
            upNextWorkout = upNextWorkout,
            scheduledWeekdays = active?.days?.indices?.map { dayIndex ->
                configuredWeekday(
                    plan = active,
                    dayIndex = dayIndex,
                    preferences = workoutPreferences ?: WorkoutPreferences(),
                    firstDayOfWeek = firstDayOfWeek,
                )
            }.orEmpty(),
            firstDayOfWeek = firstDayOfWeek,
            isLoading = false,
            completionPromptPlanId = completionPromptPlanId,
        )
    }

    private fun loadPlanProgress() {
        scope.launch {
            sessionUseCases.getHistory.planSessions()
                .distinctUntilChanged()
                .collect { sessions ->
                    completedSessions = sessions
                    if (_uiState.value.plans.isNotEmpty()) {
                        updatePlanState(_uiState.value.plans)
                    }
                }
        }
    }

    private fun today(): LocalDate = now().toLocalDateTime(timeZone()).date

    private fun getNextWorkoutDayForPlan(plan: WorkoutPlan?): WorkoutPlanDay? {
        val lastIndex = if (plan?.id == lastCompletedPlanId) {
            lastCompletedDayIndex
        } else {
            null
        }
        return getNextWorkoutDay(plan, lastIndex)
    }

    fun selectPlan(planId: String) {
        if (_uiState.value.plans.none { it.id == planId && !it.isArchived }) return
        selectedPlanId = planId
        updatePlanState(_uiState.value.plans)
        persistSelectedPlan(planId)
    }

    private fun persistSelectedPlan(planId: String?) {
        val generation = writeCoordinator.currentGeneration()
        scope.launch {
            userUseCases.updatePreferences(
                { preferences ->
                    preferences.copy(workout = preferences.workout.copy(selectedPlanId = planId))
                },
                generation,
            )
        }
    }

    fun setPlanDayWeekday(planId: String, dayIndex: Int, isoWeekday: Int) {
        val plan = _uiState.value.activePlan
        if (_uiState.value.isScheduleBusy || plan?.id != planId || dayIndex !in plan.days.indices || isoWeekday !in 1..7) {
            return
        }
        updateSchedulePreferences("Could not update the workout day. Please try again.") { preferences ->
            val existing = plan.days.indices.map { index ->
                configuredWeekday(plan, index, preferences, firstDayOfWeek)
            }.toMutableList()
            existing[dayIndex] = isoWeekday
            preferences.copy(planDayWeekdays = preferences.planDayWeekdays + (planId to existing))
        }
    }

    fun skipUpNext() {
        val plan = _uiState.value.activePlan ?: return
        val current = _uiState.value.upNextWorkout ?: return
        if (_uiState.value.isScheduleBusy) return
        updateSchedulePreferences("Could not skip this workout. Please try again.") { preferences ->
            val routineIndices = plan.days.indices.filter { plan.days[it].template != null }
            val nextIndex = nextRoutineIndex(routineIndices, current.dayIndex)
            val nextWeekday = configuredWeekday(plan, nextIndex, preferences, firstDayOfWeek)
            val baseDate = maxOf(current.date, today())
            preferences
                .copy(
                    upNextPlanDayIndices = preferences.upNextPlanDayIndices + (plan.id to nextIndex),
                    upNextDates = preferences.upNextDates + (plan.id to dateAfter(baseDate, nextWeekday).toString()),
                )
                .withPlanAdherenceEvent(
                    PlanAdherenceEvent.skippedOccurrence(
                        planId = current.planId,
                        planDayIndex = current.dayIndex,
                        occurrenceDate = preferences.originalOccurrenceDate(
                            planId = current.planId,
                            planDayIndex = current.dayIndex,
                            scheduledDate = current.date,
                        ),
                        recordedAtEpochMillis = now().toEpochMilliseconds(),
                    ),
                )
        }
    }

    fun rescheduleUpNext(expected: PlanSchedule, date: LocalDate) {
        val occurrence = _uiState.value.upNextWorkout
        if (_uiState.value.isScheduleBusy) return
        if (occurrence == null || !occurrence.isSameOccurrence(expected)) {
            _uiState.value = _uiState.value.copy(message = "This workout is no longer up next.")
            return
        }
        if (date < today()) {
            _uiState.value = _uiState.value.copy(message = "Choose today or a future date.")
            return
        }
        updateSchedulePreferences("Could not reschedule this workout. Please try again.") { preferences ->
            preferences
                .copy(
                    upNextPlanDayIndices = preferences.upNextPlanDayIndices +
                        (occurrence.planId to occurrence.dayIndex),
                    upNextDates = preferences.upNextDates + (occurrence.planId to date.toString()),
                )
                .withPlanAdherenceEvent(
                    PlanAdherenceEvent.rescheduledOccurrence(
                        planId = occurrence.planId,
                        planDayIndex = occurrence.dayIndex,
                        occurrenceDate = preferences.originalOccurrenceDate(
                            planId = occurrence.planId,
                            planDayIndex = occurrence.dayIndex,
                            scheduledDate = occurrence.date,
                        ),
                        targetDate = date,
                        recordedAtEpochMillis = now().toEpochMilliseconds(),
                    ),
                )
        }
    }

    private fun updateSchedulePreferences(
        failureMessage: String,
        update: (WorkoutPreferences) -> WorkoutPreferences,
    ) {
        val generation = writeCoordinator.currentGeneration()
        _uiState.value = _uiState.value.copy(isScheduleBusy = true, message = null)
        scope.launch {
            val result = userUseCases.updatePreferences(
                { preferences -> preferences.copy(workout = update(preferences.workout)) },
                generation,
            )
            _uiState.value = _uiState.value.copy(
                isScheduleBusy = false,
                message = if (result is AppResult.Error) failureMessage else _uiState.value.message,
            )
        }
    }

    fun startWorkout(templateId: String?, name: String, planDayIndex: Int? = null, onStarted: () -> Unit) {
        val generation = writeCoordinator.currentGeneration()
        val planId = _uiState.value.activePlan?.id
        scope.launch {
            if (!writeCoordinator.isCurrent(generation)) return@launch
            _uiState.value = _uiState.value.copy(isLoading = true, message = null)
            when (
                val result = sessionUseCases.start(
                    templateId = templateId,
                    name = name,
                    planId = planId.takeIf { planDayIndex != null },
                )
            ) {
                is app.kinetic.workout.core.result.AppResult.Success -> {
                    if (!writeCoordinator.isCurrent(generation)) {
                        _uiState.value = _uiState.value.copy(isLoading = false)
                        return@launch
                    }
                    if (planDayIndex != null && planId != null) {
                        val scheduledDate = _uiState.value.upNextWorkout
                            ?.takeIf { it.planId == planId && it.dayIndex == planDayIndex }
                            ?.date
                        val plannedWorkout = PlannedWorkout(
                            planId = planId,
                            dayIndex = planDayIndex,
                            scheduledDate = scheduledDate,
                        )
                        val pendingResult = userUseCases.updatePreferences(
                            { preferences ->
                                preferences.copy(
                                    workout = preferences.workout.copy(
                                        pendingSessionId = result.data.sessionId,
                                        pendingPlanDayIndex = plannedWorkout.dayIndex,
                                        pendingPlanId = plannedWorkout.planId,
                                    ),
                                )
                            },
                            generation,
                        )
                        if (pendingResult is AppResult.Error) {
                            sessionUseCases.delete(result.data.sessionId)
                            _uiState.value = _uiState.value.copy(
                                isLoading = false,
                                message = "Could not start planned workout. Please try again.",
                            )
                            return@launch
                        }
                        preparePlannedSession(planId, result.data)
                        progressionCoordinator.register(result.data.sessionId, plannedWorkout)
                    }
                    onStarted()
                }
                is app.kinetic.workout.core.result.AppResult.Error -> {
                    _uiState.value = _uiState.value.copy(message = startFailureMessage(result.error))
                }
            }
            _uiState.value = _uiState.value.copy(isLoading = false)
        }
    }

    /** Dismisses the one-shot completion action prompt without changing the plan. */
    fun dismissPlanCompletion() {
        val planId = _uiState.value.completionPromptPlanId ?: return
        dismissedCompletionPlanIds += planId
        _uiState.value = _uiState.value.copy(completionPromptPlanId = null)
    }

    fun repeatCompletedPlan(planId: String? = _uiState.value.completionPromptPlanId) {
        updatePlanLifecycle(planId, "Could not repeat this plan.") { plan ->
            plan.copy(
                blockStartedOn = today(),
                archivedAt = null,
                updatedAt = now(),
                version = plan.version + 1,
            )
        }
    }

    fun extendCompletedPlan(
        additionalWeeks: Int,
        planId: String? = _uiState.value.completionPromptPlanId,
    ) {
        if (additionalWeeks <= 0) {
            _uiState.value = _uiState.value.copy(message = "Enter a positive number of weeks.")
            return
        }
        val currentDuration = _uiState.value.plans.firstOrNull { it.id == planId }?.durationWeeks
        if (currentDuration != null && currentDuration.toLong() + additionalWeeks > Int.MAX_VALUE) {
            _uiState.value = _uiState.value.copy(message = "The extended plan duration is too large.")
            return
        }
        updatePlanLifecycle(planId, "Could not extend this plan.") { plan ->
            val savedDuration = plan.durationWeeks
            if (savedDuration == null) return@updatePlanLifecycle plan
            plan.copy(
                durationWeeks = savedDuration + additionalWeeks,
                archivedAt = null,
                updatedAt = now(),
                version = plan.version + 1,
            )
        }
    }

    fun archiveCompletedPlan(planId: String? = _uiState.value.completionPromptPlanId) {
        updatePlanLifecycle(planId, "Could not archive this plan.") { plan ->
            plan.copy(
                archivedAt = now(),
                updatedAt = now(),
                version = plan.version + 1,
            )
        }
    }

    private fun updatePlanLifecycle(
        planId: String?,
        failureMessage: String,
        transform: (WorkoutPlan) -> WorkoutPlan,
    ) {
        if (planId == null || _uiState.value.isPlanLifecycleBusy) return
        val generation = writeCoordinator.currentGeneration()
        dismissedCompletionPlanIds += planId
        _uiState.value = _uiState.value.copy(isPlanLifecycleBusy = true, message = null)
        scope.launch {
            val result = when (val loaded = planUseCases.getById(planId)) {
                is AppResult.Success -> planUseCases.update(transform(loaded.data))
                is AppResult.Error -> loaded
            }
            if (!writeCoordinator.isCurrent(generation)) return@launch
            if (result is AppResult.Error) dismissedCompletionPlanIds -= planId
            _uiState.value = _uiState.value.copy(
                isPlanLifecycleBusy = false,
                completionPromptPlanId = planId.takeIf { result is AppResult.Error },
                message = if (result is AppResult.Error) failureMessage else null,
            )
        }
    }

    private suspend fun preparePlannedSession(planId: String, session: WorkoutSession) {
        beginPlanBlock(planId, session.startedAt)
        applyDeloadTargets(planId, session)
    }

    /** A workout started in a deload week begins with the reduced set count; best effort. */
    private suspend fun applyDeloadTargets(planId: String, session: WorkoutSession) {
        val plan = _uiState.value.plans.firstOrNull { it.id == planId }
            // beginPlanBlock may have just set the start; the cached plan can still lack it.
            ?.let { it.copy(blockStartedOn = it.blockStartedOn ?: session.startedAt.toLocalDateTime(timeZone()).date) }
            ?: return
        val phase = calculateWorkoutPlanTimeline(plan, completedSessions, today(), timeZone()).phase
        if (phase == WorkoutPlanPhase.DELOAD) {
            sessionUseCases.update(session.withDeloadSetTargets(ProgressionDeloadReduction()))
        }
    }

    private suspend fun beginPlanBlock(planId: String, startedAt: Instant) {
        val plan = when (val result = planUseCases.getById(planId)) {
            is AppResult.Success -> result.data
            is AppResult.Error -> return
        }
        if (plan.isArchived || plan.blockStartedOn != null) return
        val startDate = startedAt.toLocalDateTime(timeZone()).date
        planUseCases.update(
            plan.copy(
                blockStartedOn = startDate,
                updatedAt = now(),
                version = plan.version + 1,
            ),
        )
    }

    fun removeDayFromPlan(planId: String, day: WorkoutPlanDay) {
        if (isRemovingPlanDay) return
        val plan = _uiState.value.activePlan ?: return
        if (plan.id != planId || plan.days.getOrNull(day.dayNumber - 1) != day) {
            _uiState.value = _uiState.value.copy(message = "This plan changed. Please try again.")
            return
        }
        isRemovingPlanDay = true
        val generation = writeCoordinator.currentGeneration()
        scope.launch {
            try {
                val updatedPlan = plan.copy(
                    days = plan.days
                        .filter { it.dayNumber != day.dayNumber }
                        .renumberContiguously(),
                    updatedAt = Clock.System.now(),
                    version = plan.version + 1,
                )
                when (planUseCases.update(updatedPlan)) {
                    is AppResult.Success -> updateProgressAfterDayRemoval(
                        planId = planId,
                        removedDayIndex = day.dayNumber - 1,
                        generation = generation,
                    )
                    is AppResult.Error -> {
                        _uiState.value = _uiState.value.copy(message = "Could not remove workout. Please try again.")
                    }
                }
            } finally {
                isRemovingPlanDay = false
            }
        }
    }

    private suspend fun updateProgressAfterDayRemoval(
        planId: String,
        removedDayIndex: Int,
        generation: Long,
    ) {
        var pendingSessionId: String? = null
        var pendingDayIndex: Int? = null
        val result = userUseCases.updatePreferences(
            { preferences ->
                val workout = preferences.workout
                val removesPendingDay = workout.pendingPlanId == planId &&
                    workout.pendingPlanDayIndex == removedDayIndex
                val updatedPendingIndex = if (workout.pendingPlanId == planId) {
                    workout.pendingPlanDayIndex.shiftAfterRemoval(removedDayIndex)
                } else {
                    workout.pendingPlanDayIndex
                }
                if (workout.pendingPlanId == planId) {
                    pendingSessionId = workout.pendingSessionId
                    pendingDayIndex = if (removesPendingDay) null else updatedPendingIndex
                }
                preferences.copy(
                    workout = workout.afterPlanDayRemoval(planId, removedDayIndex),
                )
            },
            generation,
        )
        if (result is AppResult.Error) {
            _uiState.value = _uiState.value.copy(
                message = "Workout removed, but plan progress could not be updated.",
            )
            return
        }
        pendingSessionId?.let { sessionId ->
            val adjustedDayIndex = pendingDayIndex
            if (adjustedDayIndex == null) {
                progressionCoordinator.clear(sessionId)
            } else {
                progressionCoordinator.register(sessionId, PlannedWorkout(planId, adjustedDayIndex))
            }
        }
    }

    fun getNextWorkoutDay(plan: WorkoutPlan?, lastCompletedIndex: Int?): WorkoutPlanDay? {
        if (plan == null || plan.days.isEmpty()) return null
        val startIndex = lastCompletedIndex?.takeIf { it in plan.days.indices } ?: -1
        for (i in 1..plan.days.size) {
            val idx = (startIndex + i) % plan.days.size
            val day = plan.days[idx]
            if (day.template != null) {
                return day
            }
        }
        return null
    }

    fun getDayIndex(plan: WorkoutPlan?, day: WorkoutPlanDay?): Int? {
        if (plan == null || day == null) return null
        return plan.days.indexOf(day).takeIf { it >= 0 }
    }

    @OptIn(ExperimentalUuidApi::class)
    fun duplicateTemplate(template: WorkoutTemplate) {
        scope.launch {
            val existingNames = _uiState.value.templates.map { it.name.trim().lowercase() }.toSet()
            var copyIndex = 1
            var candidateName = "${template.name} (Copy)"
            while (candidateName.trim().lowercase() in existingNames) {
                copyIndex++
                candidateName = "${template.name} (Copy $copyIndex)"
            }
            val newTemplateId = Uuid.random().toString()
            val duplicated = template.copy(
                id = newTemplateId,
                name = candidateName,
            )
            when (templateUseCases.create(duplicated)) {
                is AppResult.Success -> {
                    _uiState.value = _uiState.value.copy(message = "Duplicated as '$candidateName'")
                }
                is AppResult.Error -> {
                    _uiState.value = _uiState.value.copy(message = "Could not duplicate template")
                }
            }
        }
    }

    fun deleteTemplate(templateId: String) {
        scope.launch {
            when (templateUseCases.delete(templateId)) {
                is AppResult.Success -> {
                    _uiState.value = _uiState.value.copy(message = "Template deleted")
                }
                is AppResult.Error -> {
                    _uiState.value = _uiState.value.copy(message = "Could not delete template")
                }
            }
        }
    }

    fun clearMessage() {
        _uiState.value = _uiState.value.copy(message = null)
    }
}

private fun startFailureMessage(error: DomainError): String =
    if (error == DomainError.SessionError.AlreadyActive) "Finish or discard the current workout first."
    else "Could not start workout. Please try again."

private fun WorkoutPreferences.afterPlanDayRemoval(
    planId: String,
    removedDayIndex: Int,
): WorkoutPreferences {
    val removesPendingDay = pendingPlanId == planId && pendingPlanDayIndex == removedDayIndex
    val updatedLastCompletedIndex = if (lastCompletedPlanId == planId) {
        lastCompletedPlanDayIndex.shiftAfterRemoval(removedDayIndex)
    } else {
        lastCompletedPlanDayIndex
    }
    val updatedPendingIndex = if (pendingPlanId == planId) {
        pendingPlanDayIndex.shiftAfterRemoval(removedDayIndex)
    } else {
        pendingPlanDayIndex
    }
    val updatedSchedule = planDayWeekdays[planId]
        ?.filterIndexed { index, _ -> index != removedDayIndex }
    val updatedUpNextIndex = upNextPlanDayIndices[planId].shiftAfterRemoval(removedDayIndex)
    return copy(
        lastCompletedPlanDayIndex = updatedLastCompletedIndex,
        pendingSessionId = if (removesPendingDay) null else pendingSessionId,
        pendingPlanDayIndex = if (removesPendingDay) null else updatedPendingIndex,
        pendingPlanId = if (removesPendingDay) null else pendingPlanId,
        planDayWeekdays = updatedSchedule?.let { planDayWeekdays + (planId to it) } ?: planDayWeekdays,
        upNextPlanDayIndices = updatedUpNextIndex?.let {
            upNextPlanDayIndices + (planId to it)
        } ?: (upNextPlanDayIndices - planId),
        upNextDates = if (upNextPlanDayIndices[planId] == removedDayIndex) upNextDates - planId else upNextDates,
    )
}

private fun Int?.shiftAfterRemoval(removedIndex: Int): Int? = when {
    this == null || this < removedIndex -> this
    this > removedIndex -> this - 1
    removedIndex > 0 -> removedIndex - 1
    else -> null
}
