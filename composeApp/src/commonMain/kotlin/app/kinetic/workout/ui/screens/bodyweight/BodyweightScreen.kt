package app.kinetic.workout.ui.screens.bodyweight

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import app.kinetic.workout.core.display.cmToDisplayHeight
import app.kinetic.workout.core.display.heightUnitLabel
import app.kinetic.workout.core.display.kgToDisplay
import app.kinetic.workout.core.display.weightUnitLabel
import app.kinetic.workout.domain.model.BodyCheckIn
import app.kinetic.workout.domain.model.BodyweightEntry
import app.kinetic.workout.domain.model.MeasurementDefinition
import app.kinetic.workout.domain.model.preferences.BodyweightStatistic
import app.kinetic.workout.domain.model.preferences.HeightUnit
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.presentation.bodyweight.BodyTrackingSection
import app.kinetic.workout.presentation.bodyweight.BodyweightScreenModel
import app.kinetic.workout.presentation.bodyweight.BodyweightUiState
import app.kinetic.workout.presentation.bodyweight.MeasurementTrendPoint
import app.kinetic.workout.presentation.bodyweight.WeeklyBodyweight
import app.kinetic.workout.ui.components.KineticCard
import app.kinetic.workout.ui.components.KineticTopAppBar
import app.kinetic.workout.ui.components.ScrollableDatePickerDialog
import app.kinetic.workout.ui.components.SectionHeader
import app.kinetic.workout.ui.platform.rememberImageBitmap
import app.kinetic.workout.ui.platform.rememberPhotoPicker
import app.kinetic.workout.ui.platform.PHOTO_THUMBNAIL_EDGE
import app.kinetic.workout.ui.components.KineticTextFieldDefaults
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Add
import com.composables.icons.materialsymbols.outlined.Close
import com.composables.icons.materialsymbols.outlined.Delete
import com.composables.icons.materialsymbols.outlined.Edit
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

@Composable
fun BodyweightScreen(
    screenModel: BodyweightScreenModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by screenModel.state.collectAsState()

    BodyweightContent(
        state = state,
        onBack = onBack,
        onLogClick = { screenModel.showCheckInDialog() },
        onDeleteCheckIn = { screenModel.deleteCheckIn(it) },
        onEditCheckIn = { screenModel.showCheckInDialog(it) },
        onStatisticChange = screenModel::updateBodyweightStatistic,
        measurementTrend = screenModel.selectedMeasurementTrend(),
        onSectionChange = screenModel::selectSection,
        onSelectMeasurement = screenModel::selectMeasurement,
        onAddDefinition = screenModel::showCustomMeasurementDialog,
        onArchiveDefinition = screenModel::archiveMeasurementDefinition,
        modifier = modifier,
    )

    if (state.showCheckInDialog) {
        LogCheckInDialog(
            state = state,
            onWeightChange = screenModel::updateInputWeight,
            onNotesChange = screenModel::updateInputNotes,
            onDateChange = screenModel::updateInputDate,
            onTimeChange = screenModel::updateInputTime,
            onEmptyStomachChange = screenModel::updateInputEmptyStomach,
            onMeasurementValueChange = screenModel::updateMeasurementInput,
            onAddPhotos = screenModel::addCheckInPhotos,
            onPhotoPickerError = screenModel::reportPhotoPickerError,
            onRemovePhoto = screenModel::removeCheckInPhoto,
            onPreviewPhoto = screenModel::previewPhoto,
            onConfirm = screenModel::saveCheckIn,
            onDismiss = screenModel::hideCheckInDialog,
        )
    }

    if (state.previewingPhotoPath != null) {
        ImagePreviewDialog(
            filePath = state.previewingPhotoPath!!,
            onDismiss = { screenModel.previewPhoto(null) },
        )
    }

    if (state.showCustomMeasurementDialog) {
        CustomMeasurementDialog(
            state = state,
            onNameChange = screenModel::updateCustomMeasurementName,
            onConfirm = screenModel::createCustomMeasurement,
            onDismiss = screenModel::hideCustomMeasurementDialog,
        )
    }

    if (state.errorMessage != null) {
        AlertDialog(
            onDismissRequest = { screenModel.clearError() },
            confirmButton = {
                TextButton(onClick = { screenModel.clearError() }) { Text("OK") }
            },
            title = { Text("Error") },
            text = { Text(state.errorMessage!!) },
        )
    }
}

@Composable
private fun BodyweightContent(
    state: BodyweightUiState,
    onBack: () -> Unit,
    onLogClick: () -> Unit,
    onDeleteCheckIn: (String) -> Unit,
    onEditCheckIn: (BodyCheckIn) -> Unit,
    onStatisticChange: (BodyweightStatistic) -> Unit,
    measurementTrend: List<MeasurementTrendPoint>,
    onSectionChange: (BodyTrackingSection) -> Unit,
    onSelectMeasurement: (String) -> Unit,
    onAddDefinition: () -> Unit,
    onArchiveDefinition: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        KineticTopAppBar(
            title = "Body tracking",
            onBack = onBack,
        )

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val sections = listOf(
                BodyTrackingSection.CHECK_INS to "Check-ins",
                BodyTrackingSection.TRENDS to "Trends",
            )
            sections.forEach { (section, label) ->
                val isSelected = when (section) {
                    BodyTrackingSection.CHECK_INS -> state.selectedSection.isCheckIns
                    BodyTrackingSection.TRENDS -> state.selectedSection.isTrends
                    else -> state.selectedSection == section
                }
                FilterChip(
                    selected = isSelected,
                    onClick = { onSectionChange(section) },
                    label = { Text(label) },
                    border = null,
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                CurrentWeightCard(
                    currentWeightKg = state.currentWeightKg,
                    weightUnit = state.weightUnit,
                    latestWeightEntry = state.entries.firstOrNull(),
                    onLogClick = onLogClick,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                )
            }

            if (state.selectedSection.isCheckIns) {
                item {
                    SectionHeader(
                        title = "Check-in history",
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }

                if (state.checkIns.isEmpty() && !state.isLoading) {
                    item {
                        KineticCard(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    text = "No check-ins yet",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                } else {
                    items(state.checkIns, key = { it.id }) { checkIn ->
                        CheckInRow(
                            checkIn = checkIn,
                            weightUnit = state.weightUnit,
                            onEdit = { onEditCheckIn(checkIn) },
                            onDelete = { onDeleteCheckIn(checkIn.id) },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        )
                    }
                }
            } else {
                item {
                    WeightGraphCard(
                        entries = state.entries,
                        weightUnit = state.weightUnit,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    )
                }

                item {
                    BodyweightTrendCard(
                        weeklyWeights = state.weeklyWeights,
                        weightUnit = state.weightUnit,
                        statistic = state.bodyweightStatistic,
                        isUpdatingStatistic = state.isUpdatingStatistic,
                        onStatisticChange = onStatisticChange,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    )
                }

                item {
                    MeasurementTrendCard(
                        definitions = state.measurementDefinitions,
                        selectedId = state.selectedMeasurementId,
                        trend = measurementTrend,
                        heightUnit = state.heightUnit,
                        onSelect = onSelectMeasurement,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    )
                }

                item {
                    MeasurementDefinitionCard(
                        definitions = state.measurementDefinitions,
                        onAdd = onAddDefinition,
                        onArchive = onArchiveDefinition,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun CurrentWeightCard(
    currentWeightKg: Double?,
    weightUnit: WeightUnit,
    latestWeightEntry: BodyweightEntry?,
    onLogClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    KineticCard(modifier = modifier) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Latest weight",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (currentWeightKg != null) {
                Text(
                    text = "${currentWeightKg.kgToDisplay(weightUnit)} ${weightUnitLabel(weightUnit)}",
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (latestWeightEntry != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = formatBodyweightDateTime(latestWeightEntry.recordedAt),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Text(
                    text = "No weight recorded",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = onLogClick,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Icon(
                    imageVector = MaterialSymbols.Outlined.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Log check-in",
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
private fun CheckInRow(
    checkIn: BodyCheckIn,
    weightUnit: WeightUnit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirmDelete by remember(checkIn.id) { mutableStateOf(false) }
    KineticCard(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("body-check-in-${checkIn.id}")
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = formatBodyweightDate(checkIn.recordedAt),
                modifier = Modifier.weight(1f).padding(end = 12.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val weight = checkIn.weightKg
            if (weight != null) {
                Text(
                    text = "${weight.kgToDisplay(weightUnit)} ${weightUnitLabel(weightUnit)}",
                    textAlign = TextAlign.End,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            IconButton(
                onClick = onEdit,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = MaterialSymbols.Outlined.Edit,
                    contentDescription = "Edit check-in",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
            IconButton(
                onClick = { confirmDelete = true },
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = MaterialSymbols.Outlined.Delete,
                    contentDescription = "Delete check-in",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete check-in?") },
            text = { Text("This check-in will be permanently deleted.") },
            confirmButton = {
                Button(
                    onClick = {
                        confirmDelete = false
                        onDelete()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun LogCheckInDialog(
    state: BodyweightUiState,
    onWeightChange: (String) -> Unit,
    onNotesChange: (String) -> Unit,
    onDateChange: (LocalDate) -> Unit,
    onTimeChange: (Int, Int) -> Unit,
    onEmptyStomachChange: (Boolean?) -> Unit,
    onMeasurementValueChange: (String, String) -> Unit,
    onAddPhotos: (List<String>) -> Unit,
    onPhotoPickerError: () -> Unit,
    onRemovePhoto: (String) -> Unit,
    onPreviewPhoto: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    val launchPhotoPicker = rememberPhotoPicker(onPhotosSelected = onAddPhotos, onError = onPhotoPickerError)

    if (showDatePicker) {
        ScrollableDatePickerDialog(
            initialDate = state.inputRecordedAt?.toLocalDateTime(TimeZone.currentSystemDefault())?.date,
            title = "Check-in date",
            onDismiss = { showDatePicker = false },
            onDateSelected = {
                onDateChange(it)
                showDatePicker = false
            },
        )
    }

    if (showTimePicker) {
        TimeEntryDialog(
            recordedAt = state.inputRecordedAt,
            onDismiss = { showTimePicker = false },
            onConfirm = { hour, minute ->
                onTimeChange(hour, minute)
                showTimePicker = false
            },
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        title = {
            Text(
                text = if (state.editingCheckInId == null) "Log check-in" else "Edit check-in",
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        onClick = { showDatePicker = true },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = state.inputRecordedAt?.let(::formatBodyweightDate) ?: "Select date",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    Surface(
                        onClick = { showTimePicker = true },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = state.inputRecordedAt?.let(::formatBodyweightTime) ?: "Select time",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }

                Text(
                    text = "Weight (optional)",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                TextField(
                    value = state.inputWeight,
                    onValueChange = onWeightChange,
                    placeholder = { Text("Weight (${weightUnitLabel(state.weightUnit)})") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = KineticTextFieldDefaults.shape,
                    colors = KineticTextFieldDefaults.colors(),
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(
                    text = "Empty stomach",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(null to "Unspecified", true to "Yes", false to "No").forEach { (value, label) ->
                        val isSelected = state.inputIsEmptyStomach == value
                        FilterChip(
                            modifier = Modifier.heightIn(min = 48.dp),
                            selected = isSelected,
                            onClick = { onEmptyStomachChange(value) },
                            label = { Text(label) },
                            border = null,
                            shape = MaterialTheme.shapes.small,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        )
                    }
                }

                if (state.measurementDefinitions.isNotEmpty()) {
                    Text(
                        text = "Measurements (optional)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    state.measurementInputs.forEach { (definitionId, input) ->
                        val definition = state.measurementDefinitions.firstOrNull { it.id == definitionId } ?: return@forEach
                        val previous = state.measurementPreviousValues[definitionId]?.cmToDisplayHeight(state.heightUnit)
                        TextField(
                            value = input,
                            onValueChange = { onMeasurementValueChange(definitionId, it) },
                            label = { Text("${definition.name} (${heightUnitLabel(state.heightUnit)})") },
                            placeholder = {
                                Text(previous?.let { "Previous: ${formatMeasurementValue(it)}" } ?: "Optional")
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            shape = KineticTextFieldDefaults.shape,
                            colors = KineticTextFieldDefaults.colors(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                Text(
                    text = "Progress photos (optional)",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = launchPhotoPicker,
                        shape = MaterialTheme.shapes.small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Icon(
                            imageVector = MaterialSymbols.Outlined.Add,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add photos", style = MaterialTheme.typography.labelLarge)
                    }
                }

                if (state.inputPhotos.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        state.inputPhotos.forEach { path ->
                            val bitmap = rememberImageBitmap(path, maxEdge = PHOTO_THUMBNAIL_EDGE)
                            Box(
                                modifier = Modifier.size(72.dp),
                            ) {
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(MaterialTheme.shapes.small)
                                        .clickable { onPreviewPhoto(path) },
                                ) {
                                    if (bitmap != null) {
                                        Image(
                                            bitmap = bitmap,
                                            contentDescription = "Draft photo",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier.fillMaxSize(),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = "...",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                                IconButton(
                                    onClick = { onRemovePhoto(path) },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .align(Alignment.TopEnd),
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(11.dp),
                                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                    ) {
                                        Icon(
                                            imageVector = MaterialSymbols.Outlined.Close,
                                            contentDescription = "Remove photo",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(24.dp).padding(4.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Text(
                    text = "Notes (optional)",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                TextField(
                    value = state.inputNotes,
                    onValueChange = onNotesChange,
                    placeholder = {
                        Text(
                            "Notes (optional)",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    minLines = 2,
                    maxLines = 4,
                    shape = KineticTextFieldDefaults.shape,
                    colors = KineticTextFieldDefaults.colors(),
                    modifier = Modifier.fillMaxWidth(),
                )

                if (state.checkInInputError != null) {
                    Text(
                        text = state.checkInInputError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !state.isSavingCheckIn,
            ) {
                Text(if (state.isSavingCheckIn) "Saving..." else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun ImagePreviewDialog(
    filePath: String,
    onDismiss: () -> Unit,
) {
    val bitmap = rememberImageBitmap(filePath)
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth().padding(8.dp),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = "Full photo preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp)
                            .clip(RoundedCornerShape(12.dp)),
                    )
                } else {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(200.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Photo unavailable",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.End),
                ) {
                    Text("Close")
                }
            }
        }
    }
}

@Composable
private fun TimeEntryDialog(
    recordedAt: Instant?,
    onDismiss: () -> Unit,
    onConfirm: (Int, Int) -> Unit,
) {
    val localTime = recordedAt?.toLocalDateTime(TimeZone.currentSystemDefault())
    var hour by remember(recordedAt) { mutableStateOf(localTime?.hour?.toString()?.padStart(2, '0').orEmpty()) }
    var minute by remember(recordedAt) { mutableStateOf(localTime?.minute?.toString()?.padStart(2, '0').orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        title = { Text("Recording time") },
        text = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextField(
                    value = hour,
                    onValueChange = { hour = it.take(2) },
                    label = { Text("Hour") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = KineticTextFieldDefaults.shape,
                    colors = KineticTextFieldDefaults.colors(),
                    modifier = Modifier.weight(1f),
                )
                TextField(
                    value = minute,
                    onValueChange = { minute = it.take(2) },
                    label = { Text("Minute") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = KineticTextFieldDefaults.shape,
                    colors = KineticTextFieldDefaults.colors(),
                    modifier = Modifier.weight(1f),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(hour.toInt(), minute.toInt()) },
                enabled = hour.toIntOrNull() in 0..23 && minute.toIntOrNull() in 0..59,
            ) { Text("Done") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun CustomMeasurementDialog(
    state: BodyweightUiState,
    onNameChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    AlertDialog(
        onDismissRequest = { if (!state.isSavingDefinition) onDismiss() },
        shape = RoundedCornerShape(20.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        title = { Text("Add measurement") },
        text = {
            TextField(
                value = state.customMeasurementName,
                onValueChange = onNameChange,
                label = { Text("Name") },
                isError = state.customMeasurementError != null,
                supportingText = state.customMeasurementError?.let { { Text(it) } },
                enabled = !state.isSavingDefinition,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onConfirm() }),
                shape = KineticTextFieldDefaults.shape,
                colors = KineticTextFieldDefaults.colors(),
                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
            )
            LaunchedEffect(focusRequester) {
                withFrameNanos { }
                focusRequester.requestFocus()
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !state.isSavingDefinition,
            ) { Text("Add") }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !state.isSavingDefinition,
            ) { Text("Cancel") }
        },
    )
}

@Composable
private fun WeightGraphCard(
    entries: List<BodyweightEntry>,
    weightUnit: WeightUnit,
    modifier: Modifier = Modifier,
) {
    KineticCard(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            val unitLabel = weightUnitLabel(weightUnit)
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "Weight progression",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (entries.isNotEmpty()) {
                    val minKg = entries.minOf { it.weightKg }
                    val maxKg = entries.maxOf { it.weightKg }
                    val rangeText = if (kotlin.math.abs(maxKg - minKg) < 0.05) {
                        "${minKg.kgToDisplay(weightUnit)} $unitLabel"
                    } else {
                        "Min ${minKg.kgToDisplay(weightUnit)} · Max ${maxKg.kgToDisplay(weightUnit)} $unitLabel"
                    }
                    Text(
                        text = rangeText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (entries.isEmpty()) {
                Text(
                    text = "No weight recorded",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                WeightLineChart(
                    entries = entries,
                    weightUnit = weightUnit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                )
            }
        }
    }
}

@Composable
private fun WeightLineChart(
    entries: List<BodyweightEntry>,
    weightUnit: WeightUnit,
    modifier: Modifier = Modifier,
) {
    val sorted = remember(entries) { entries.sortedBy { it.recordedAt } }
    val primaryColor = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    val pointFillColor = MaterialTheme.colorScheme.surface

    Canvas(modifier = modifier.semantics {
        contentDescription = "Weight chart, ${sorted.size} entries" +
            sorted.firstOrNull()?.let { first ->
                ", ${formatBodyweightDate(first.recordedAt)} to ${formatBodyweightDate(sorted.last().recordedAt)}, " +
                    "latest ${sorted.last().weightKg.kgToDisplay(weightUnit)} ${weightUnitLabel(weightUnit)}"
            }.orEmpty()
    }) {
        if (sorted.isEmpty()) return@Canvas

        val horizontalPadding = 16.dp.toPx()
        val verticalPadding = 16.dp.toPx()
        val chartWidth = size.width - (horizontalPadding * 2)
        val chartHeight = size.height - (verticalPadding * 2)

        if (chartWidth <= 0 || chartHeight <= 0) return@Canvas

        val weights = sorted.map { kgToDisplayWeight(it.weightKg, weightUnit) }
        val minWeight = weights.minOrNull() ?: 0.0
        val maxWeight = weights.maxOrNull() ?: 0.0
        val weightRange = (maxWeight - minWeight).let { if (it <= 0.01) 1.0 else it }

        val points = sorted.mapIndexed { index, entry ->
            val weight = kgToDisplayWeight(entry.weightKg, weightUnit)
            val x = if (sorted.size == 1) {
                size.width / 2f
            } else {
                horizontalPadding + (index.toFloat() / (sorted.size - 1)) * chartWidth
            }
            val normalizedY = ((weight - minWeight) / weightRange).toFloat()
            val y = verticalPadding + chartHeight - (normalizedY * chartHeight)
            Offset(x, y)
        }

        for (i in 0..WEIGHT_GRID_LINES) {
            val y = verticalPadding + (chartHeight / WEIGHT_GRID_LINES) * i
            drawLine(
                color = gridColor,
                start = Offset(horizontalPadding, y),
                end = Offset(size.width - horizontalPadding, y),
                strokeWidth = 1.dp.toPx(),
            )
        }

        if (points.size > 1) {
            val fillPath = Path().apply {
                moveTo(points.first().x, size.height - verticalPadding)
                points.forEach { lineTo(it.x, it.y) }
                lineTo(points.last().x, size.height - verticalPadding)
                close()
            }
            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = 0.08f),
                        primaryColor.copy(alpha = 0.02f),
                    ),
                    startY = verticalPadding,
                    endY = size.height - verticalPadding,
                ),
            )

            val strokePath = Path().apply {
                moveTo(points.first().x, points.first().y)
                for (i in 1 until points.size) {
                    val prev = points[i - 1]
                    val curr = points[i]
                    val midX = (prev.x + curr.x) / 2f
                    cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
                }
            }
            drawPath(
                path = strokePath,
                color = primaryColor,
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round),
            )
        }

        points.forEach { point ->
            drawCircle(
                color = primaryColor,
                radius = 4.5.dp.toPx(),
                center = point,
            )
            drawCircle(
                color = pointFillColor,
                radius = 2.5.dp.toPx(),
                center = point,
            )
        }
    }
}

@Composable
private fun BodyweightTrendCard(
    weeklyWeights: List<WeeklyBodyweight>,
    weightUnit: WeightUnit,
    statistic: BodyweightStatistic,
    isUpdatingStatistic: Boolean,
    onStatisticChange: (BodyweightStatistic) -> Unit,
    modifier: Modifier = Modifier,
) {
    KineticCard(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Weekly summary",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    BodyweightStatistic.entries.forEach { stat ->
                        val isSelected = stat == statistic
                        FilterChip(
                            selected = isSelected,
                            onClick = { onStatisticChange(stat) },
                            enabled = !isUpdatingStatistic,
                            label = {
                                Text(
                                    when (stat) {
                                        BodyweightStatistic.MEAN -> "Mean"
                                        BodyweightStatistic.MEDIAN -> "Median"
                                    },
                                )
                            },
                            border = null,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (weeklyWeights.isEmpty()) {
                Text(
                    text = "No weekly trends yet",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                weeklyWeights.reversed().take(MAX_RECENT_WEEKS_DISPLAY).forEach { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = formatBodyweightDate(item.weekStart),
                            modifier = Modifier.weight(1f).padding(end = 12.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "${item.weightKg.kgToDisplay(weightUnit)} ${weightUnitLabel(weightUnit)}",
                            modifier = Modifier.weight(1f, fill = false),
                            textAlign = TextAlign.End,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MeasurementTrendCard(
    definitions: List<MeasurementDefinition>,
    selectedId: String?,
    trend: List<MeasurementTrendPoint>,
    heightUnit: HeightUnit,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    KineticCard(modifier = modifier) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Measurement trends",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                definitions.filterNot { it.isArchived }.forEach { definition ->
                    val isSelected = definition.id == selectedId
                    FilterChip(
                        modifier = Modifier.heightIn(min = 48.dp),
                        selected = isSelected,
                        onClick = { onSelect(definition.id) },
                        label = { Text(definition.name) },
                        border = null,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    )
                }
            }

            if (trend.isEmpty()) {
                Text(
                    text = "No measurements recorded",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                MeasurementLineChart(
                    trend = trend,
                    heightUnit = heightUnit,
                    modifier = Modifier.fillMaxWidth().height(140.dp),
                )
            }
        }
    }
}

@Composable
private fun MeasurementLineChart(
    trend: List<MeasurementTrendPoint>,
    heightUnit: HeightUnit,
    modifier: Modifier = Modifier,
) {
    val primaryColor = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    val pointFillColor = MaterialTheme.colorScheme.surface

    Canvas(modifier = modifier.semantics {
        contentDescription = "Measurement chart, ${trend.size} entries" +
            trend.lastOrNull()?.let { last ->
                ", latest ${formatMeasurementValue(last.valueCm.cmToDisplayHeight(heightUnit))} ${heightUnitLabel(heightUnit)}"
            }.orEmpty()
    }) {
        if (trend.isEmpty()) return@Canvas

        val horizontalPadding = 16.dp.toPx()
        val verticalPadding = 16.dp.toPx()
        val chartWidth = size.width - (horizontalPadding * 2)
        val chartHeight = size.height - (verticalPadding * 2)
        if (chartWidth <= 0 || chartHeight <= 0) return@Canvas

        val values = trend.map { it.valueCm.cmToDisplayHeight(heightUnit) }
        val minVal = values.minOrNull() ?: 0.0
        val maxVal = values.maxOrNull() ?: 0.0
        val range = (maxVal - minVal).let { if (it <= 0.01) 1.0 else it }

        val points = trend.mapIndexed { index, point ->
            val disp = point.valueCm.cmToDisplayHeight(heightUnit)
            val x = if (trend.size == 1) size.width / 2f else horizontalPadding + (index.toFloat() / (trend.size - 1)) * chartWidth
            val normY = ((disp - minVal) / range).toFloat()
            val y = verticalPadding + chartHeight - (normY * chartHeight)
            Offset(x, y)
        }

        for (i in 0..MEASUREMENT_GRID_LINES) {
            val y = verticalPadding + (chartHeight / MEASUREMENT_GRID_LINES) * i
            drawLine(
                color = gridColor,
                start = Offset(horizontalPadding, y),
                end = Offset(size.width - horizontalPadding, y),
                strokeWidth = 1.dp.toPx(),
            )
        }

        if (points.size > 1) {
            val strokePath = Path().apply {
                moveTo(points.first().x, points.first().y)
                for (i in 1 until points.size) {
                    val prev = points[i - 1]
                    val curr = points[i]
                    val midX = (prev.x + curr.x) / 2f
                    cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
                }
            }
            drawPath(
                path = strokePath,
                color = primaryColor,
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round),
            )
        }

        points.forEach { pt ->
            drawCircle(color = primaryColor, radius = 4.5.dp.toPx(), center = pt)
            drawCircle(color = pointFillColor, radius = 2.5.dp.toPx(), center = pt)
        }
    }
}

@Composable
private fun MeasurementDefinitionCard(
    definitions: List<MeasurementDefinition>,
    onAdd: () -> Unit,
    onArchive: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    KineticCard(modifier = modifier) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Measurements",
                    modifier = Modifier.weight(1f).padding(end = 12.dp),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Button(
                    onClick = onAdd,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Icon(
                        imageVector = MaterialSymbols.Outlined.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add measurement", style = MaterialTheme.typography.labelLarge)
                }
            }

            definitions.filterNot { it.isArchived }.forEach { definition ->
                var confirmArchive by remember(definition.id) { mutableStateOf(false) }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = definition.name,
                        modifier = Modifier.weight(1f).padding(end = 12.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (!definition.isBuiltIn) {
                        TextButton(
                            onClick = { confirmArchive = true },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text("Archive", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                if (confirmArchive) {
                    AlertDialog(
                        onDismissRequest = { confirmArchive = false },
                        title = { Text("Archive ${definition.name}?") },
                        text = { Text("It will be hidden from new check-ins. Historical values will remain.") },
                        confirmButton = {
                            Button(
                                onClick = {
                                    confirmArchive = false
                                    onArchive(definition.id)
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            ) {
                                Text("Archive")
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { confirmArchive = false }) { Text("Cancel") }
                        },
                    )
                }
            }
        }
    }
}

private fun formatBodyweightDate(instant: Instant): String {
    val localDate = instant.toLocalDateTime(TimeZone.currentSystemDefault())
    val day = localDate.dayOfMonth.toString().padStart(2, '0')
    val month = localDate.monthNumber.toString().padStart(2, '0')
    val year = (localDate.year % 100).toString().padStart(2, '0')
    return "$day/$month/$year"
}

private fun formatBodyweightDate(date: LocalDate): String {
    val day = date.dayOfMonth.toString().padStart(2, '0')
    val month = date.monthNumber.toString().padStart(2, '0')
    val year = (date.year % 100).toString().padStart(2, '0')
    return "$day/$month/$year"
}

private fun formatBodyweightDateTime(instant: Instant): String =
    "${formatBodyweightDate(instant)} · ${formatBodyweightTime(instant)}"

private fun formatBodyweightTime(instant: Instant): String {
    val local = instant.toLocalDateTime(TimeZone.currentSystemDefault())
    return "${local.hour.toString().padStart(2, '0')}:${local.minute.toString().padStart(2, '0')}"
}

private fun formatMeasurementValue(value: Double): String {
    val rounded = kotlin.math.round(value * MEASUREMENT_DISPLAY_SCALE) / MEASUREMENT_DISPLAY_SCALE
    return if (rounded == rounded.toLong().toDouble()) rounded.toLong().toString() else rounded.toString()
}

private fun kgToDisplayWeight(valueKg: Double, unit: WeightUnit): Double =
    if (unit == WeightUnit.LBS) valueKg * LBS_PER_KG else valueKg

private const val MEASUREMENT_DISPLAY_SCALE = 100.0
private const val LBS_PER_KG = 2.20462
private const val WEIGHT_GRID_LINES = 3
private const val MEASUREMENT_GRID_LINES = 3
private const val MAX_RECENT_WEEKS_DISPLAY = 5
