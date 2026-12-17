package app.kinetic.workout.presentation.bodyweight

import app.kinetic.workout.core.display.cmToDisplayHeight
import app.kinetic.workout.core.display.displayHeightToCm
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.domain.model.BodyCheckIn
import app.kinetic.workout.domain.model.BodyMeasurementValue
import app.kinetic.workout.domain.model.BodyweightEntry
import app.kinetic.workout.domain.model.MeasurementCheckIn
import app.kinetic.workout.domain.model.MeasurementDefinition
import app.kinetic.workout.domain.model.preferences.BodyweightStatistic
import app.kinetic.workout.domain.model.preferences.FirstDayOfWeek
import app.kinetic.workout.domain.model.preferences.HeightUnit
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.usecase.BodyweightUseCases
import app.kinetic.workout.domain.usecase.UserUseCases
import app.kinetic.workout.domain.usecase.measurement.MeasurementUseCases
import app.kinetic.workout.presentation.BaseScreenModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.minus
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

data class BodyweightUiState(
    val checkIns: List<BodyCheckIn> = emptyList(),
    val entries: List<BodyweightEntry> = emptyList(),
    val currentWeightKg: Double? = null,
    val weightUnit: WeightUnit = WeightUnit.KG,
    val heightUnit: HeightUnit = HeightUnit.CM,
    val selectedSection: BodyTrackingSection = BodyTrackingSection.CHECK_INS,
    val bodyweightStatistic: BodyweightStatistic = BodyweightStatistic.MEAN,
    val isUpdatingStatistic: Boolean = false,
    val firstDayOfWeek: FirstDayOfWeek = FirstDayOfWeek.MONDAY,
    val weeklyWeights: List<WeeklyBodyweight> = emptyList(),
    val measurementDefinitions: List<MeasurementDefinition> = emptyList(),
    val measurementCheckIns: List<MeasurementCheckIn> = emptyList(),
    val selectedMeasurementId: String? = null,
    val isLoading: Boolean = true,
    val errorMessage: String? = null,

    // Check-in Dialog State (Unified for logging and editing)
    val showCheckInDialog: Boolean = false,
    val editingCheckInId: String? = null,
    val inputRecordedAt: Instant? = null,
    val inputWeight: String = "",
    val inputIsEmptyStomach: Boolean? = null,
    val measurementInputs: Map<String, String> = emptyMap(),
    val measurementPreviousValues: Map<String, Double> = emptyMap(),
    val inputPhotos: List<String> = emptyList(),
    val inputNotes: String = "",
    val checkInInputError: String? = null,
    val isSavingCheckIn: Boolean = false,

    // Photo preview modal
    val previewingPhotoPath: String? = null,

    // Custom measurement definition dialog
    val showCustomMeasurementDialog: Boolean = false,
    val customMeasurementName: String = "",
    val customMeasurementError: String? = null,
    val isSavingDefinition: Boolean = false,

    // Legacy compatibility fields
    val showLogDialog: Boolean = false,
    val showMeasurementDialog: Boolean = false,
    val editingEntryId: String? = null,
    val editingMeasurementCheckInId: String? = null,
    val isSaving: Boolean = false,
    val isSavingMeasurement: Boolean = false,
    val inputError: String? = null,
    val measurementInputError: String? = null,
    val measurementRecordedAt: Instant? = null,
    val measurementNotes: String = "",
)

enum class BodyTrackingSection {
    CHECK_INS,
    TRENDS,
    WEIGHT,
    MEASUREMENTS;

    val isTrends: Boolean
        get() = this == TRENDS || this == WEIGHT

    val isCheckIns: Boolean
        get() = this == CHECK_INS || this == MEASUREMENTS
}

data class WeeklyBodyweight(
    val weekStart: LocalDate,
    val weightKg: Double,
    val entryCount: Int,
)

data class MeasurementTrendPoint(
    val checkInId: String,
    val recordedAt: Instant,
    val valueCm: Double,
)

class BodyweightScreenModel(
    private val bodyweightUseCases: BodyweightUseCases,
    private val userUseCases: UserUseCases,
    private val measurementUseCases: MeasurementUseCases,
) : BaseScreenModel() {
    private val _state = MutableStateFlow(BodyweightUiState())
    val state: StateFlow<BodyweightUiState> = _state.asStateFlow()
    private var persistedBodyweightEntryIds: Set<String> = emptySet()
    // Rounded prefill text mapped to its canonical value; unchanged inputs keep stored precision.
    private var prefilledWeight: Pair<String, Double>? = null
    private var prefilledMeasurements: Map<String, Pair<String, Double>> = emptyMap()

    init {
        scope.launch {
            combine(
                bodyweightUseCases.getHistory(),
                measurementUseCases.observe(),
            ) { weightEntries, tracking ->
                val checkInMap = tracking.checkIns.associateBy { it.id }.toMutableMap()
                weightEntries.forEach { weightEntry ->
                    val existing = checkInMap[weightEntry.id]
                    if (existing != null) {
                        if (existing.weightKg == null) {
                            checkInMap[weightEntry.id] = existing.copy(
                                weightKg = weightEntry.weightKg,
                                isEmptyStomach = existing.isEmptyStomach ?: weightEntry.isEmptyStomach,
                                notes = existing.notes ?: weightEntry.notes,
                            )
                        }
                    } else {
                        checkInMap[weightEntry.id] = MeasurementCheckIn(
                            id = weightEntry.id,
                            recordedAt = weightEntry.recordedAt,
                            weightKg = weightEntry.weightKg,
                            isEmptyStomach = weightEntry.isEmptyStomach,
                            notes = weightEntry.notes,
                        )
                    }
                }

                val allCheckIns = checkInMap.values.sortedByDescending { it.recordedAt }
                Triple(tracking, weightEntries, allCheckIns)
            }.collect { (tracking, persistedWeightEntries, allCheckIns) ->
                val allWeightEntries = allCheckIns.mapNotNull { checkIn ->
                    checkIn.weightKg?.let { weight ->
                        BodyweightEntry(
                            id = checkIn.id,
                            recordedAt = checkIn.recordedAt,
                            weightKg = weight,
                            notes = checkIn.notes,
                            isEmptyStomach = checkIn.isEmptyStomach,
                        )
                    }
                }
                persistedBodyweightEntryIds = persistedWeightEntries.mapTo(mutableSetOf()) { it.id }
                val previousSelection = _state.value.selectedMeasurementId
                val selected = tracking.definitions.firstOrNull { it.id == previousSelection && !it.isArchived }?.id
                    ?: tracking.definitions.firstOrNull { !it.isArchived }?.id
                    ?: tracking.definitions.firstOrNull()?.id

                _state.value = _state.value.copy(
                    measurementDefinitions = tracking.definitions,
                    measurementCheckIns = tracking.checkIns,
                    checkIns = allCheckIns,
                    entries = allWeightEntries,
                    currentWeightKg = allWeightEntries.firstOrNull()?.weightKg,
                    selectedMeasurementId = selected,
                    isLoading = false,
                ).withWeeklyWeights()
            }
        }

        scope.launch {
            userUseCases.observeUser().collect { user ->
                if (user != null) {
                    _state.value = _state.value.copy(
                        weightUnit = user.preferences.user.weightUnit,
                        bodyweightStatistic = user.preferences.user.bodyweightStatistic,
                        firstDayOfWeek = user.preferences.user.firstDayOfWeek,
                        heightUnit = user.preferences.user.heightUnit,
                    ).withWeeklyWeights()
                }
            }
        }
    }

    fun selectSection(section: BodyTrackingSection) {
        _state.value = _state.value.copy(selectedSection = section)
    }

    fun selectMeasurement(id: String) {
        if (_state.value.measurementDefinitions.any { it.id == id }) {
            _state.value = _state.value.copy(selectedMeasurementId = id)
        }
    }

    fun showCheckInDialog(checkIn: BodyCheckIn? = null) {
        val definitions = if (checkIn == null) {
            _state.value.measurementDefinitions.filterNot { it.isArchived }
        } else {
            val valueIds = checkIn.values.mapTo(mutableSetOf()) { it.definitionId }
            _state.value.measurementDefinitions.filter { !it.isArchived || it.id in valueIds }
        }
        val existingValues = checkIn?.values?.associate { it.definitionId to it.valueCm }.orEmpty()
        val recordedAt = checkIn?.recordedAt ?: Clock.System.now()
        val prefillWeightKg = if (checkIn == null) _state.value.currentWeightKg else checkIn.weightKg
        val weightDisplay = prefillWeightKg?.let {
            formatWeightInput(kgToDisplayWeight(it, _state.value.weightUnit))
        }.orEmpty()
        prefilledWeight = prefillWeightKg?.let { weightDisplay to it }
        prefilledMeasurements = existingValues.mapValues { (_, valueCm) ->
            formatMeasurementInput(valueCm.cmToDisplayHeight(_state.value.heightUnit)) to valueCm
        }

        _state.value = _state.value.copy(
            showCheckInDialog = true,
            showLogDialog = true,
            showMeasurementDialog = true,
            editingCheckInId = checkIn?.id,
            editingEntryId = checkIn?.id,
            editingMeasurementCheckInId = checkIn?.id,
            inputWeight = weightDisplay,
            inputIsEmptyStomach = checkIn?.isEmptyStomach,
            measurementInputs = definitions.associate { definition ->
                definition.id to existingValues[definition.id]
                    ?.cmToDisplayHeight(_state.value.heightUnit)
                    ?.let(::formatMeasurementInput)
                    .orEmpty()
            },
            measurementPreviousValues = previousMeasurementValues(before = checkIn?.recordedAt),
            inputPhotos = checkIn?.photoUris.orEmpty(),
            inputNotes = checkIn?.notes.orEmpty(),
            measurementNotes = checkIn?.notes.orEmpty(),
            inputRecordedAt = recordedAt,
            measurementRecordedAt = recordedAt,
            checkInInputError = null,
            inputError = null,
            measurementInputError = null,
            errorMessage = null,
        )
    }

    fun hideCheckInDialog() {
        _state.value = _state.value.copy(
            showCheckInDialog = false,
            showLogDialog = false,
            showMeasurementDialog = false,
            editingCheckInId = null,
            editingEntryId = null,
            editingMeasurementCheckInId = null,
            inputWeight = "",
            inputIsEmptyStomach = null,
            measurementInputs = emptyMap(),
            measurementPreviousValues = emptyMap(),
            inputPhotos = emptyList(),
            inputNotes = "",
            measurementNotes = "",
            inputRecordedAt = null,
            measurementRecordedAt = null,
            checkInInputError = null,
            inputError = null,
            measurementInputError = null,
        )
    }

    fun addCheckInPhotos(paths: List<String>) {
        val filtered = paths.filter { it.isNotBlank() && it !in _state.value.inputPhotos }
        if (filtered.isNotEmpty()) {
            _state.value = _state.value.copy(
                inputPhotos = _state.value.inputPhotos + filtered,
                checkInInputError = null,
            )
        }
    }

    fun reportPhotoPickerError() {
        _state.value = _state.value.copy(errorMessage = "Could not add all photos. Try smaller images or select them again (25 MiB max).")
    }

    fun removeCheckInPhoto(path: String) {
        _state.value = _state.value.copy(
            inputPhotos = _state.value.inputPhotos.filterNot { it == path },
        )
    }

    fun previewPhoto(path: String?) {
        _state.value = _state.value.copy(previewingPhotoPath = path)
    }

    fun updateInputWeight(value: String) {
        _state.value = _state.value.copy(
            inputWeight = value,
            inputError = null,
            checkInInputError = null,
        )
    }

    fun updateInputNotes(value: String) {
        _state.value = _state.value.copy(
            inputNotes = value,
            measurementNotes = value,
            checkInInputError = null,
        )
    }

    fun updateMeasurementNotes(value: String) = updateInputNotes(value)

    fun updateInputEmptyStomach(value: Boolean?) {
        _state.value = _state.value.copy(inputIsEmptyStomach = value)
    }

    fun updateMeasurementInput(definitionId: String, value: String) {
        if (definitionId !in _state.value.measurementInputs) return
        _state.value = _state.value.copy(
            measurementInputs = _state.value.measurementInputs + (definitionId to value),
            measurementInputError = null,
            checkInInputError = null,
        )
    }

    fun updateInputDate(date: LocalDate) {
        val recordedAt = _state.value.inputRecordedAt ?: Clock.System.now()
        val zone = TimeZone.currentSystemDefault()
        val local = recordedAt.toLocalDateTime(zone)
        val updated = LocalDateTime(
            date.year,
            date.monthNumber,
            date.dayOfMonth,
            local.hour,
            local.minute,
            local.second,
            local.nanosecond,
        ).toInstant(zone)
        _state.value = _state.value.copy(
            inputRecordedAt = updated,
            measurementRecordedAt = updated,
        )
    }

    fun updateMeasurementDate(date: LocalDate) = updateInputDate(date)

    fun updateInputTime(hour: Int, minute: Int) {
        if (hour !in 0..MAX_HOUR || minute !in 0..MAX_MINUTE) return
        val recordedAt = _state.value.inputRecordedAt ?: Clock.System.now()
        val zone = TimeZone.currentSystemDefault()
        val local = recordedAt.toLocalDateTime(zone)
        val updated = LocalDateTime(
            local.year,
            local.monthNumber,
            local.dayOfMonth,
            hour,
            minute,
        ).toInstant(zone)
        _state.value = _state.value.copy(
            inputRecordedAt = updated,
            measurementRecordedAt = updated,
        )
    }

    fun updateMeasurementTime(hour: Int, minute: Int) = updateInputTime(hour, minute)

    @OptIn(ExperimentalUuidApi::class)
    fun saveCheckIn() {
        if (_state.value.isSavingCheckIn || _state.value.isSaving || _state.value.isSavingMeasurement) return

        val (weightKg, weightError) = parseInputWeight()
        if (weightError != null) {
            _state.value = _state.value.copy(
                checkInInputError = weightError,
                inputError = "Enter a valid positive number",
            )
            return
        }

        val (values, measurementError) = parseInputMeasurements()
        if (measurementError != null) {
            _state.value = _state.value.copy(
                checkInInputError = measurementError,
                measurementInputError = measurementError,
            )
            return
        }

        val notes = _state.value.inputNotes.trim().takeIf(String::isNotBlank)
        val photos = _state.value.inputPhotos.filter(String::isNotBlank)
        val measurementValues = values.orEmpty()

        val hasAny = weightKg != null || measurementValues.isNotEmpty() || photos.isNotEmpty() || notes != null
        if (!hasAny) {
            _state.value = _state.value.copy(
                checkInInputError = "Enter weight, measurements, photos, or notes to save check-in",
                inputError = "Enter a weight",
                measurementInputError = "Enter at least one measurement",
            )
            return
        }

        val editingId = _state.value.editingCheckInId ?: _state.value.editingEntryId ?: _state.value.editingMeasurementCheckInId
        val checkInId = editingId ?: Uuid.random().toString()
        val recordedAt = _state.value.inputRecordedAt ?: Clock.System.now()

        val checkIn = MeasurementCheckIn(
            id = checkInId,
            recordedAt = recordedAt,
            notes = notes,
            values = measurementValues,
            weightKg = weightKg,
            isEmptyStomach = _state.value.inputIsEmptyStomach,
            photoUris = photos,
        )

        persistCheckIn(
            checkIn = checkIn,
            isMeasurementUpdate = _state.value.measurementCheckIns.any { it.id == checkInId },
            hasBodyweightEntry = checkInId in persistedBodyweightEntryIds,
            weightKg = weightKg,
            notes = notes,
        )
    }

    private fun parseInputWeight(): Pair<Double?, String?> {
        val weightStr = _state.value.inputWeight.trim()
        if (weightStr.isEmpty()) return null to null
        prefilledWeight?.takeIf { it.first == weightStr }?.let { return it.second to null }
        val parsed = weightStr.toDoubleOrNull()
        if (parsed == null || !parsed.isFinite() || parsed <= 0.0) {
            return null to "Enter a valid positive number for weight"
        }
        return displayWeightToKg(parsed, _state.value.weightUnit) to null
    }

    private fun parseInputMeasurements(): Pair<List<BodyMeasurementValue>?, String?> {
        val values = mutableListOf<BodyMeasurementValue>()
        for ((definitionId, input) in _state.value.measurementInputs) {
            if (input.isBlank()) continue
            val valueCm = prefilledMeasurements[definitionId]?.takeIf { it.first == input.trim() }?.second
                ?: input.trim().toDoubleOrNull()
                    ?.takeIf { it.isFinite() && it > 0.0 }
                    ?.displayHeightToCm(_state.value.heightUnit)
                    ?.takeIf { it.isFinite() && it > 0.0 }
                ?: return null to "Measurements must be positive numbers"
            values += BodyMeasurementValue(definitionId, valueCm)
        }
        return values to null
    }

    private fun persistCheckIn(
        checkIn: MeasurementCheckIn,
        isMeasurementUpdate: Boolean,
        hasBodyweightEntry: Boolean,
        weightKg: Double?,
        notes: String?,
    ) {
        _state.value = _state.value.copy(
            isSavingCheckIn = true,
            isSaving = true,
            isSavingMeasurement = true,
        )
        scope.launch {
            when (measurementUseCases.saveCheckIn(checkIn, isMeasurementUpdate)) {
                is AppResult.Success -> {
                    val weightResult = if (weightKg != null) {
                        val entry = BodyweightEntry(
                            id = checkIn.id,
                            recordedAt = checkIn.recordedAt,
                            weightKg = weightKg,
                            notes = notes,
                            isEmptyStomach = checkIn.isEmptyStomach,
                        )
                        if (hasBodyweightEntry) {
                            bodyweightUseCases.logEntry.update(entry)
                        } else {
                            bodyweightUseCases.logEntry(entry)
                        }
                    } else if (hasBodyweightEntry) {
                        bodyweightUseCases.deleteEntry(checkIn.id)
                    } else {
                        AppResult.Success(Unit)
                    }

                    if (weightResult is AppResult.Success) {
                        hideCheckInDialog()
                        _state.value = _state.value.copy(
                            isSavingCheckIn = false,
                            isSaving = false,
                            isSavingMeasurement = false,
                        )
                    } else {
                        // The check-in row is already saved; a retry must update it, not insert a duplicate.
                        _state.value = _state.value.copy(
                            editingCheckInId = checkIn.id,
                            editingEntryId = checkIn.id,
                            editingMeasurementCheckInId = checkIn.id,
                        )
                        showSaveError()
                    }
                }
                is AppResult.Error -> showSaveError()
            }
        }
    }

    private fun showSaveError() {
        _state.value = _state.value.copy(
            isSavingCheckIn = false,
            isSaving = false,
            isSavingMeasurement = false,
            checkInInputError = "Failed to save check-in",
            inputError = "Failed to save entry",
            measurementInputError = "Failed to save check-in",
        )
    }

    fun deleteCheckIn(id: String) {
        scope.launch {
            val measurementResult = measurementUseCases.deleteCheckIn(id)
            val weightResult = bodyweightUseCases.deleteEntry(id)
            if (measurementResult is AppResult.Error && weightResult is AppResult.Error) {
                _state.value = _state.value.copy(errorMessage = "Failed to delete check-in")
            }
        }
    }

    // Legacy method delegates
    fun showLogDialog() = showCheckInDialog(null)
    fun hideLogDialog() = hideCheckInDialog()
    fun showMeasurementDialog(checkIn: MeasurementCheckIn? = null) = showCheckInDialog(checkIn)
    fun hideMeasurementDialog() = hideCheckInDialog()

    fun showEditDialog(entry: BodyweightEntry) {
        val existingCheckIn = _state.value.checkIns.firstOrNull { it.id == entry.id }
            ?: MeasurementCheckIn(
                id = entry.id,
                recordedAt = entry.recordedAt,
                weightKg = entry.weightKg,
                notes = entry.notes,
                isEmptyStomach = entry.isEmptyStomach,
            )
        showCheckInDialog(existingCheckIn)
    }

    fun saveEntry() = saveCheckIn()
    fun saveMeasurementCheckIn() = saveCheckIn()
    fun deleteEntry(id: String) = deleteCheckIn(id)
    fun deleteMeasurementCheckIn(id: String) = deleteCheckIn(id)

    fun showCustomMeasurementDialog() {
        if (_state.value.isSavingDefinition) return
        _state.value = _state.value.copy(
            showCustomMeasurementDialog = true,
            customMeasurementName = "",
            customMeasurementError = null,
        )
    }

    fun hideCustomMeasurementDialog() {
        if (_state.value.isSavingDefinition) return
        _state.value = _state.value.copy(showCustomMeasurementDialog = false, customMeasurementError = null)
    }

    fun updateCustomMeasurementName(value: String) {
        if (_state.value.isSavingDefinition) return
        _state.value = _state.value.copy(customMeasurementName = value, customMeasurementError = null)
    }

    @OptIn(ExperimentalUuidApi::class)
    fun createCustomMeasurement() {
        if (_state.value.isSavingDefinition) return
        val name = _state.value.customMeasurementName.trim()
        if (name.isBlank()) {
            _state.value = _state.value.copy(customMeasurementError = "Enter a name")
            return
        }
        val definition = MeasurementDefinition(
            id = Uuid.random().toString(),
            name = name,
            isBuiltIn = false,
            isArchived = false,
            displayOrder = (_state.value.measurementDefinitions.maxOfOrNull { it.displayOrder } ?: -1) + 1,
        )
        _state.value = _state.value.copy(isSavingDefinition = true)
        scope.launch {
            when (val result = measurementUseCases.createDefinition(definition)) {
                is AppResult.Success -> _state.value = _state.value.copy(
                    isSavingDefinition = false,
                    showCustomMeasurementDialog = false,
                    customMeasurementName = "",
                    customMeasurementError = null,
                )
                is AppResult.Error -> _state.value = _state.value.copy(
                    isSavingDefinition = false,
                    customMeasurementError = when (result.error) {
                        DomainError.MeasurementError.DuplicateDefinition -> "Use a unique measurement name"
                        DomainError.MeasurementError.InvalidDefinition -> "Enter a name"
                        else -> "Could not save measurement. Try again."
                    },
                )
            }
        }
    }

    fun archiveMeasurementDefinition(id: String) {
        scope.launch {
            if (measurementUseCases.archiveDefinition(id) is AppResult.Error) {
                _state.value = _state.value.copy(errorMessage = "Failed to archive measurement")
            }
        }
    }

    fun selectedMeasurementTrend(): List<MeasurementTrendPoint> {
        val selectedId = _state.value.selectedMeasurementId ?: return emptyList()
        return _state.value.checkIns.mapNotNull { checkIn ->
            checkIn.values.firstOrNull { it.definitionId == selectedId }?.let {
                MeasurementTrendPoint(checkIn.id, checkIn.recordedAt, it.valueCm)
            }
        }.sortedBy(MeasurementTrendPoint::recordedAt)
    }

    private fun previousMeasurementValues(before: Instant?): Map<String, Double> {
        val cutoff = before ?: Instant.DISTANT_FUTURE
        val values = mutableMapOf<String, Double>()
        _state.value.checkIns
            .filter { it.recordedAt < cutoff }
            .sortedByDescending(MeasurementCheckIn::recordedAt)
            .forEach { checkIn ->
                checkIn.values.forEach { value -> values.getOrPut(value.definitionId) { value.valueCm } }
            }
        return values
    }

    fun updateBodyweightStatistic(statistic: BodyweightStatistic) {
        if (_state.value.isUpdatingStatistic) return
        val previous = _state.value.bodyweightStatistic
        if (statistic == previous) return
        _state.value = _state.value.copy(
            bodyweightStatistic = statistic,
            isUpdatingStatistic = true,
        ).withWeeklyWeights()
        scope.launch {
            when (userUseCases.updatePreferences { preferences ->
                preferences.copy(user = preferences.user.copy(bodyweightStatistic = statistic))
            }) {
                is AppResult.Success -> {
                    _state.value = _state.value.copy(isUpdatingStatistic = false)
                }
                is AppResult.Error -> {
                    _state.value = _state.value.copy(
                        bodyweightStatistic = previous,
                        isUpdatingStatistic = false,
                        errorMessage = "Failed to save weekly statistic",
                    ).withWeeklyWeights()
                }
            }
        }
    }

    fun clearError() {
        _state.value = _state.value.copy(errorMessage = null)
    }

    private fun displayWeightToKg(value: Double, unit: WeightUnit): Double =
        if (unit == WeightUnit.LBS) value / LBS_PER_KG else value

    private fun kgToDisplayWeight(valueKg: Double, unit: WeightUnit): Double =
        if (unit == WeightUnit.LBS) valueKg * LBS_PER_KG else valueKg

    private fun formatWeightInput(value: Double): String {
        val rounded = kotlin.math.round(value * 10.0) / 10.0
        val whole = rounded.toLong()
        return if (rounded == whole.toDouble()) {
            whole.toString()
        } else {
            rounded.toString()
        }
    }
}

private fun BodyweightUiState.withWeeklyWeights(): BodyweightUiState = copy(
    weeklyWeights = calculateWeeklyBodyweights(
        entries = entries,
        statistic = bodyweightStatistic,
        firstDayOfWeek = firstDayOfWeek,
        timeZone = TimeZone.currentSystemDefault(),
    ),
)

private fun formatMeasurementInput(value: Double): String {
    val rounded = kotlin.math.round(value * MEASUREMENT_DISPLAY_SCALE) / MEASUREMENT_DISPLAY_SCALE
    return if (rounded == rounded.toLong().toDouble()) rounded.toLong().toString() else rounded.toString()
}

internal fun calculateWeeklyBodyweights(
    entries: List<BodyweightEntry>,
    statistic: BodyweightStatistic,
    firstDayOfWeek: FirstDayOfWeek,
    timeZone: TimeZone,
): List<WeeklyBodyweight> = entries
    .groupBy { entry ->
        val date = entry.recordedAt.toLocalDateTime(timeZone).date
        val daysSinceWeekStart = (date.dayOfWeek.ordinal - firstDayOfWeek.ordinal + DAYS_PER_WEEK) % DAYS_PER_WEEK
        date.minus(daysSinceWeekStart, DateTimeUnit.DAY)
    }
    .map { (weekStart, weekEntries) ->
        val values = weekEntries.map(BodyweightEntry::weightKg).sorted()
        val weight = when (statistic) {
            BodyweightStatistic.MEAN -> values.foldIndexed(0.0) { index, mean, value ->
                mean + (value - mean) / (index + 1)
            }
            BodyweightStatistic.MEDIAN -> {
                val middle = values.size / 2
                if (values.size % 2 == 1) values[middle] else values[middle - 1] / 2.0 + values[middle] / 2.0
            }
        }
        WeeklyBodyweight(weekStart, weight, values.size)
    }
    .sortedBy(WeeklyBodyweight::weekStart)

private const val DAYS_PER_WEEK = 7
private const val MAX_HOUR = 23
private const val MAX_MINUTE = 59
private const val MEASUREMENT_DISPLAY_SCALE = 100.0
private const val LBS_PER_KG = 2.20462
