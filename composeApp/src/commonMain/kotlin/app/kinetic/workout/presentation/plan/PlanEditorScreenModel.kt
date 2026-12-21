package app.kinetic.workout.presentation.plan

import app.kinetic.workout.application.UserDataWriteCoordinator
import app.kinetic.workout.application.WorkoutProgressionCoordinator
import app.kinetic.workout.application.movePlanProgress
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.core.result.fold
import app.kinetic.workout.domain.model.DEFAULT_PLAN_DURATION_WEEKS
import app.kinetic.workout.domain.model.WorkoutPlan
import app.kinetic.workout.domain.model.WorkoutPlanDay
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.model.renumberContiguously
import app.kinetic.workout.domain.usecase.PlanUseCases
import app.kinetic.workout.domain.usecase.TemplateUseCases
import app.kinetic.workout.domain.usecase.UserUseCases
import app.kinetic.workout.domain.usecase.plan.PlanTransferUseCases
import app.kinetic.workout.domain.model.planshare.PlanImportPreview
import app.kinetic.workout.presentation.BaseScreenModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

data class PlanEditorUiState(
    val plan: WorkoutPlan? = null,
    val planName: String = "",
    val planDescription: String = "",
    val durationWeeksInput: String = DEFAULT_PLAN_DURATION_WEEKS.toString(),
    val isIndefiniteDuration: Boolean = false,
    val deloadWeeks: Set<Int> = emptySet(),
    val isPeriodicDeload: Boolean = false,
    val periodicDeloadWeeksInput: String = "4",
    val days: List<WorkoutPlanDay> = emptyList(),
    /** Stable list keys parallel to [days]; day numbers are renumbered on every move. */
    val dayKeys: List<Long> = emptyList(),
    val templates: List<WorkoutTemplate> = emptyList(),
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    val isLoading: Boolean = true,
    val isPlanTransferBusy: Boolean = false,
    val planImportPreview: PlanImportPreview? = null,
    val error: String? = null,
) {
    internal val invalidDuration: Boolean
        get() = !isIndefiniteDuration && (durationWeeksInput.toIntOrNull() ?: 0) <= 0
    internal val invalidInterval: Boolean
        get() = isPeriodicDeload && (periodicDeloadWeeksInput.toIntOrNull() ?: 0) <= 0

    /** Fixed deload weeks inside the current duration input; later weeks stay staged until save. */
    val visibleDeloadWeeks: Set<Int>
        get() = durationWeeksInput.toIntOrNull()?.takeIf { it > 0 && !isIndefiniteDuration }
            ?.let { weeks -> deloadWeeks.filterTo(linkedSetOf()) { it <= weeks } }
            ?: deloadWeeks
}

class PlanEditorScreenModel(
    private val planUseCases: PlanUseCases,
    private val templateUseCases: TemplateUseCases,
    private val planTransferUseCases: PlanTransferUseCases? = null,
    private val userUseCases: UserUseCases? = null,
    private val progressionCoordinator: WorkoutProgressionCoordinator = WorkoutProgressionCoordinator(),
    private val writeCoordinator: UserDataWriteCoordinator = UserDataWriteCoordinator(),
) : BaseScreenModel() {
    private val _state = MutableStateFlow(PlanEditorUiState())
    val state: StateFlow<PlanEditorUiState> = _state.asStateFlow()

    fun exportPlan(onReady: (String) -> Unit) {
        val planId = _state.value.plan?.id ?: return
        val transfer = planTransferUseCases ?: run {
            _state.value = _state.value.copy(error = "Plan sharing is unavailable")
            return
        }
        if (_state.value.isPlanTransferBusy) return
        _state.value = _state.value.copy(isPlanTransferBusy = true, error = null)
        scope.launch {
            when (val result = transfer.export(planId)) {
                is app.kinetic.workout.core.result.AppResult.Success -> {
                    _state.value = _state.value.copy(isPlanTransferBusy = false)
                    onReady(result.data)
                }
                is app.kinetic.workout.core.result.AppResult.Error -> {
                    _state.value = _state.value.copy(
                        isPlanTransferBusy = false,
                        error = "Could not export this plan",
                    )
                }
            }
        }
    }

    fun previewImportedPlan(contents: String) {
        val transfer = planTransferUseCases ?: run {
            _state.value = _state.value.copy(error = "Plan sharing is unavailable")
            return
        }
        if (_state.value.isPlanTransferBusy) return
        _state.value = _state.value.copy(isPlanTransferBusy = true, error = null)
        scope.launch {
            when (val result = transfer.previewImport(contents)) {
                is app.kinetic.workout.core.result.AppResult.Success -> {
                    _state.value = _state.value.copy(
                        isPlanTransferBusy = false,
                        planImportPreview = result.data,
                    )
                }
                is app.kinetic.workout.core.result.AppResult.Error -> {
                    _state.value = _state.value.copy(
                        isPlanTransferBusy = false,
                        error = "The selected plan file is invalid or unsupported",
                    )
                }
            }
        }
    }

    fun cancelPlanImport() {
        _state.value = _state.value.copy(planImportPreview = null)
    }

    fun setTransferError(message: String) {
        _state.value = _state.value.copy(error = message, isPlanTransferBusy = false)
    }

    fun importPreviewedPlan(exerciseChoices: Map<String, String?> = emptyMap()) {
        val transfer = planTransferUseCases ?: return
        val preview = _state.value.planImportPreview ?: return
        if (_state.value.isPlanTransferBusy) return
        _state.value = _state.value.copy(isPlanTransferBusy = true, error = null)
        scope.launch {
            when (val result = transfer.import(preview.withExerciseChoices(exerciseChoices))) {
                is app.kinetic.workout.core.result.AppResult.Success -> {
                    _state.value = _state.value.copy(
                        isPlanTransferBusy = false,
                        planImportPreview = null,
                        error = "Imported ${result.data.templateCount} workouts and ${result.data.exerciseCount} new exercises",
                    )
                    loadPlan(result.data.planId)
                }
                is app.kinetic.workout.core.result.AppResult.Error -> {
                    _state.value = _state.value.copy(
                        isPlanTransferBusy = false,
                        error = "Could not import this plan; nothing was changed",
                    )
                }
            }
        }
    }

    private var initializedPlanId: String? = null
    private var isInitialized = false
    private var savedEdits: PlanEdits? = null
    private var savedDayKeys: List<Long> = emptyList()
    private var nextDayKey = 0L

    private fun newDayKeys(count: Int): List<Long> = List(count) { nextDayKey++ }

    fun loadPlan(planId: String?) {
        scope.launch {
            val templates = templateUseCases.getAll().first()
            val templatesById = templates.associateBy { it.id }
            val currentPlanId = _state.value.plan?.id
            val isCurrentEditSession = isInitialized && (
                initializedPlanId == planId ||
                (planId == null && currentPlanId != null && currentPlanId == initializedPlanId) ||
                (planId == null && initializedPlanId == null && (_state.value.planName.isNotBlank() || _state.value.days.isNotEmpty()))
            )
            if (isCurrentEditSession) {
                _state.value = _state.value.copy(
                    templates = templates,
                    days = _state.value.days.map { day ->
                        day.template?.id?.let { templateId ->
                            day.copy(template = templatesById[templateId] ?: day.template)
                        } ?: day
                    }
                )
                return@launch
            }
            initializedPlanId = planId
            isInitialized = true
            if (planId == null) {
                setLoaded(PlanEditorUiState(templates = templates, isLoading = false))
                return@launch
            }
            planUseCases.getById(planId).fold(
                onSuccess = { plan ->
                    setLoaded(PlanEditorUiState(
                        plan = plan,
                        planName = plan.name,
                        planDescription = plan.description ?: "",
                        durationWeeksInput = plan.durationWeeks?.toString().orEmpty(),
                        isIndefiniteDuration = plan.durationWeeks == null,
                        deloadWeeks = plan.deloadWeeks,
                        isPeriodicDeload = plan.periodicDeloadEveryWeeks != null,
                        periodicDeloadWeeksInput = plan.periodicDeloadEveryWeeks?.toString() ?: "4",
                        days = plan.days.map { day ->
                            day.template?.id?.let { templateId ->
                                day.copy(template = templatesById[templateId])
                            } ?: day
                        },
                        dayKeys = newDayKeys(plan.days.size),
                        templates = templates,
                        isLoading = false,
                    ))
                },
                onError = {
                    setLoaded(PlanEditorUiState(
                        templates = templates,
                        isLoading = false,
                        error = "Failed to load plan",
                    ))
                },
            )
        }
    }

    private fun setLoaded(state: PlanEditorUiState) {
        _state.value = state
        savedEdits = state.edits()
        savedDayKeys = state.dayKeys
    }

    /** True when the editable plan fields differ from the last loaded or saved plan. */
    fun hasUnsavedChanges(): Boolean = savedEdits?.let { it != _state.value.edits() } == true

    fun updatePlanName(name: String) {
        _state.value = _state.value.copy(planName = name, isSaved = false)
    }

    fun updatePlanDescription(description: String) {
        _state.value = _state.value.copy(planDescription = description, isSaved = false)
    }

    fun updateDurationWeeks(value: String) {
        // Keep weeks beyond an intermediate value (typing "16" passes through "1"); save clips them.
        _state.value = _state.value.copy(
            durationWeeksInput = value.filter(Char::isDigit),
            isSaved = false,
        )
    }

    fun setIndefiniteDuration(indefinite: Boolean) {
        _state.value = _state.value.copy(
            isIndefiniteDuration = indefinite,
            isSaved = false,
        )
    }

    fun setPeriodicDeload(periodic: Boolean) {
        val state = _state.value
        _state.value = state.copy(
            isPeriodicDeload = periodic,
            deloadWeeks = if (!periodic && state.isIndefiniteDuration) emptySet() else state.deloadWeeks,
            isSaved = false,
        )
    }

    fun updatePeriodicDeloadWeeks(value: String) {
        _state.value = _state.value.copy(periodicDeloadWeeksInput = value.filter(Char::isDigit), isSaved = false)
    }

    fun toggleDeloadWeek(week: Int) {
        val state = _state.value
        if (state.isIndefiniteDuration || state.isPeriodicDeload || week <= 0) return
        val duration = state.durationWeeksInput.toIntOrNull()?.takeIf { it > 0 } ?: return
        if (week > duration) return
        val updated = if (week in state.deloadWeeks) {
            state.deloadWeeks - week
        } else {
            state.deloadWeeks + week
        }
        _state.value = state.copy(deloadWeeks = updated, isSaved = false)
    }

    fun setDeloadWeeks(weeks: Set<Int>) {
        val state = _state.value
        if (state.isIndefiniteDuration || state.isPeriodicDeload) return
        val duration = state.durationWeeksInput.toIntOrNull()?.takeIf { it > 0 } ?: return
        val valid = weeks.filterTo(linkedSetOf()) { it in 1..duration }
        _state.value = state.copy(deloadWeeks = valid, isSaved = false)
    }

    fun addDay() {
        val currentDays = _state.value.days.renumberContiguously()
        if (currentDays.size >= 7) return
        val nextDayNumber = currentDays.size + 1
        _state.value = _state.value.copy(
            days = currentDays + WorkoutPlanDay(dayNumber = nextDayNumber),
            dayKeys = _state.value.dayKeys + newDayKeys(1),
            isSaved = false,
        )
    }

    fun removeDay(dayNumber: Int) {
        val state = _state.value
        val kept = state.days.indices.filter { state.days[it].dayNumber != dayNumber }
        _state.value = state.copy(
            days = kept.map { state.days[it] }.renumberContiguously(),
            dayKeys = kept.mapNotNull { state.dayKeys.getOrNull(it) },
            isSaved = false,
        )
    }

    fun reorderDays(fromIndex: Int, toIndex: Int) {
        if (_state.value.isSaving) return
        val current = _state.value.days.toMutableList()
        if (fromIndex in current.indices && toIndex in current.indices && fromIndex != toIndex) {
            val item = current.removeAt(fromIndex)
            current.add(toIndex, item)
            val keys = _state.value.dayKeys.toMutableList()
            if (fromIndex in keys.indices && toIndex in keys.indices) keys.add(toIndex, keys.removeAt(fromIndex))
            _state.value = _state.value.copy(
                days = current.renumberContiguously(),
                dayKeys = keys,
                isSaved = false,
            )
        }
    }

    fun moveDayUp(index: Int) {
        if (index > 0) reorderDays(index, index - 1)
    }

    fun moveDayDown(index: Int) {
        if (index < _state.value.days.lastIndex) reorderDays(index, index + 1)
    }

    fun updateDayLabel(dayNumber: Int, label: String) {
        _state.value = _state.value.copy(
            days = _state.value.days.map {
                if (it.dayNumber == dayNumber) it.copy(label = label.ifBlank { null }) else it
            },
            isSaved = false,
        )
    }

    fun attachTemplate(dayNumber: Int, templateId: String) {
        scope.launch {
            attachTemplateInternal(dayNumber, templateId, persist = false)
        }
    }

    suspend fun attachTemplateAndSave(dayNumber: Int, templateId: String): Boolean =
        attachTemplateInternal(dayNumber, templateId, persist = true)

    fun prepareForTemplateCreation(dayNumber: Int, onReady: () -> Unit) {
        val state = _state.value
        if (state.isSaving) return
        if (state.days.none { it.dayNumber == dayNumber }) {
            _state.value = state.copy(error = "Workout no longer exists")
            return
        }
        if (state.planName.isBlank()) {
            _state.value = state.copy(error = "Plan name is required")
            return
        }
        _state.value = state.copy(isSaving = true, error = null)
        scope.launch {
            if (savePlanInternal()) onReady()
        }
    }

    private suspend fun attachTemplateInternal(
        dayNumber: Int,
        templateId: String,
        persist: Boolean,
    ): Boolean {
        return try {
            _state.value = _state.value.copy(error = null)
            val template = _state.value.templates.firstOrNull { it.id == templateId }
                ?: when (val result = templateUseCases.getById(templateId)) {
                    is app.kinetic.workout.core.result.AppResult.Success -> result.data
                    is app.kinetic.workout.core.result.AppResult.Error -> null
                }

            if (template == null) {
                _state.value = _state.value.copy(error = "Failed to attach workout")
                return false
            }
            if (_state.value.days.none { it.dayNumber == dayNumber }) {
                _state.value = _state.value.copy(error = "Workout no longer exists")
                return false
            }

            _state.value = _state.value.copy(
                days = _state.value.days.map { day ->
                    if (day.dayNumber == dayNumber) day.copy(template = template) else day
                },
                isSaved = false,
            )
            if (persist) {
                if (_state.value.isSaving) return false
                _state.value = _state.value.copy(isSaving = true)
                savePlanInternal()
            } else {
                true
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            _state.value = _state.value.copy(error = "Failed to attach workout")
            false
        }
    }

    fun savePlan(onSaved: () -> Unit = {}) {
        val state = _state.value
        if (state.isSaving) return
        if (state.planName.isBlank()) {
            _state.value = state.copy(error = "Plan name is required")
            return
        }
        _state.value = state.copy(isSaving = true, error = null)
        scope.launch {
            if (savePlanInternal()) onSaved()
        }
    }

    @Suppress("LongMethod")
    private suspend fun savePlanInternal(): Boolean {
        val state = _state.value
        if (state.planName.isBlank()) {
            _state.value = state.copy(error = "Plan name is required")
            return false
        }
        val durationWeeks = durationWeeksForSave(state)
        val inputError = when {
            state.invalidDuration -> "Enter a positive number of weeks or choose indefinite"
            state.invalidInterval ->
                "Enter a positive deload interval"
            else -> null
        }
        if (inputError != null) {
            _state.value = state.copy(isSaving = false, error = inputError)
            return false
        }
        return try {
            val plan = state.toPlan(durationWeeks)
            val generation = writeCoordinator.currentGeneration()
            val result = if (state.plan == null) {
                planUseCases.create(plan)
            } else {
                planUseCases.update(plan)
            }
            result.fold(
                onSuccess = {
                    initializedPlanId = plan.id
                    isInitialized = true
                    savedEdits = state.edits()
                    moveProgress(plan.id, state.dayKeys, generation)
                    _state.value = _state.value.copy(
                        plan = plan,
                        isSaving = false,
                        isSaved = true,
                    )
                    true
                },
                onError = { domainError ->
                    if (domainError == DomainError.PlanError.VersionConflict) isInitialized = false
                    _state.value = _state.value.copy(
                        isSaving = false,
                        isSaved = false,
                        error = mapPlanSaveError(domainError, plan.name),
                    )
                    false
                },
            )
        } catch (error: CancellationException) {
            throw error
        } catch (error: IllegalArgumentException) {
            _state.value = _state.value.copy(
                isSaving = false,
                error = "Invalid routine: ${error.message}",
            )
            false
        } catch (_: Exception) {
            _state.value = _state.value.copy(
                isSaving = false,
                error = "Failed to save plan",
            )
            false
        }
    }

    /** Up next and the last completed workout follow workouts that were removed or reordered. */
    private suspend fun moveProgress(planId: String, dayKeys: List<Long>, generation: Long) {
        val previousKeys = savedDayKeys
        savedDayKeys = dayKeys
        if (dayKeys.take(previousKeys.size) == previousKeys) return
        val origins = dayKeys.map { key -> previousKeys.indexOf(key).takeIf { it >= 0 } }
        userUseCases?.movePlanProgress(planId, origins, progressionCoordinator, generation)
    }

    private fun mapPlanSaveError(domainError: DomainError, planName: String): String = when (domainError) {
        DomainError.PlanError.AlreadyExists -> "A workout plan named '$planName' already exists"
        DomainError.PlanError.InvalidName -> "Plan name is invalid"
        DomainError.PlanError.VersionConflict -> "This plan changed. Reopen it to review the latest version before saving."
        else -> "Failed to save plan"
    }

    private fun durationWeeksForSave(state: PlanEditorUiState): Int? =
        if (state.isIndefiniteDuration) null else state.durationWeeksInput.toIntOrNull()?.takeIf { it > 0 }

    private fun PlanEditorUiState.edits() = PlanEdits(planName, planDescription, durationWeeksInput, isIndefiniteDuration,
        deloadWeeks, isPeriodicDeload, periodicDeloadWeeksInput, days.map { Triple(it.dayNumber, it.label, it.template?.id) })

    @OptIn(ExperimentalUuidApi::class)
    private fun PlanEditorUiState.toPlan(durationWeeks: Int?): WorkoutPlan {
        val now = Clock.System.now()
        return WorkoutPlan(
            id = plan?.id ?: Uuid.random().toString(),
            name = planName,
            description = planDescription.ifBlank { null },
            days = days,
            createdAt = plan?.createdAt ?: now,
            updatedAt = now,
            version = plan?.version?.plus(1) ?: 0,
            durationWeeks = durationWeeks,
            blockStartedOn = plan?.blockStartedOn,
            // Preserve existing indefinite plans with legacy fixed weeks until explicitly cleared.
            deloadWeeks = if (isPeriodicDeload || (durationWeeks == null && (plan == null || plan.durationWeeks != null)))
                emptySet() else
                deloadWeeks.filter { week -> durationWeeks == null || week <= durationWeeks }.toSet(),
            periodicDeloadEveryWeeks = if (isPeriodicDeload) periodicDeloadWeeksInput.toIntOrNull() else null,
            archivedAt = plan?.archivedAt,
        )
    }
}

private data class PlanEdits(
    val name: String,
    val description: String,
    val durationWeeks: String,
    val indefinite: Boolean,
    val deloadWeeks: Set<Int>,
    val periodicDeload: Boolean,
    val periodicDeloadWeeks: String,
    val days: List<Triple<Int, String?, String?>>,
)
