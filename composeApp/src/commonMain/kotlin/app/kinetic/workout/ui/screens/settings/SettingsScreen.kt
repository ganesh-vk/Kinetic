package app.kinetic.workout.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import app.kinetic.workout.core.display.displayWeightToKg
import app.kinetic.workout.core.display.cmToDisplayHeight
import app.kinetic.workout.core.display.kgToDisplay
import app.kinetic.workout.core.display.heightUnitLabel
import app.kinetic.workout.core.display.weightUnitLabel
import app.kinetic.workout.domain.model.preferences.AdvancedTrackingMode
import app.kinetic.workout.domain.model.preferences.DayOfWeek
import app.kinetic.workout.domain.model.preferences.FirstDayOfWeek
import app.kinetic.workout.domain.model.preferences.HeightUnit
import app.kinetic.workout.domain.model.preferences.OneRepMaxFormula
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.stats.PlateMathCalculator
import app.kinetic.workout.presentation.assistant.AssistantSettingsScreenModel
import app.kinetic.workout.presentation.settings.ClearAllDataUiState
import app.kinetic.workout.presentation.settings.BackupUiState
import app.kinetic.workout.presentation.settings.SettingsScreenModel
import app.kinetic.workout.presentation.settings.SettingsUiState
import app.kinetic.workout.presentation.settings.HevyImportUiState
import app.kinetic.workout.ui.components.ChoiceBottomSheet
import app.kinetic.workout.ui.components.ChoiceBottomSheetOption
import app.kinetic.workout.ui.components.KineticCard
import app.kinetic.workout.ui.components.SectionHeader
import app.kinetic.workout.ui.components.WorkoutReminderDaysDialog
import app.kinetic.workout.ui.components.WorkoutReminderTimeDialog
import app.kinetic.workout.ui.platform.appVersionLabel
import app.kinetic.workout.ui.platform.rememberCsvFilePicker
import app.kinetic.workout.ui.platform.rememberKineticBackupFileActions
import app.kinetic.workout.ui.platform.rememberWorkoutReminderPermissionRequester
import app.kinetic.workout.ui.screens.assistant.AssistantSettingsCard
import app.kinetic.workout.ui.components.KineticTextFieldDefaults
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Chevron_right
import com.composables.icons.materialsymbols.outlined.Delete

private const val HEIGHT_DECIMAL_SCALE = 10.0

@Composable
fun SettingsScreen(
    screenModel: SettingsScreenModel,
    onNavigateToBodyweight: () -> Unit = {},
    onNavigateToImportCleanup: () -> Unit = {},
    onNavigateToRestTimerSettings: () -> Unit = {},
    assistantModel: AssistantSettingsScreenModel? = null,
    onNavigateToAssistantChat: () -> Unit = {},
    onNavigateToAssistantModels: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val state by screenModel.state.collectAsState()
    val assistantSection: (@Composable () -> Unit)? = if (assistantModel == null) {
        null
    } else {
        @Composable {
            val assistantState by assistantModel.state.collectAsState()
            AssistantSettingsCard(
                state = assistantState,
                onEnabledChange = assistantModel::setEnabled,
                onOpenChat = onNavigateToAssistantChat,
                onOpenModels = onNavigateToAssistantModels,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
        }
    }

    SettingsContent(
        state = state,
        screenModel = screenModel,
        onNavigateToBodyweight = onNavigateToBodyweight,
        onNavigateToImportCleanup = onNavigateToImportCleanup,
        onNavigateToRestTimerSettings = onNavigateToRestTimerSettings,
        assistantSection = assistantSection,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsContent(
    state: SettingsUiState,
    screenModel: SettingsScreenModel,
    onNavigateToBodyweight: () -> Unit,
    onNavigateToImportCleanup: () -> Unit,
    onNavigateToRestTimerSettings: () -> Unit,
    assistantSection: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
) {
    var showEditProfileSheet by remember { mutableStateOf(false) }
    var showFirstDaySheet by remember { mutableStateOf(false) }
    var showWeeklyGoalSheet by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showWorkoutReminderTimeDialog by remember { mutableStateOf(false) }
    var showWorkoutReminderDaysDialog by remember { mutableStateOf(false) }
    var showImportChooser by remember { mutableStateOf(false) }
    var showAdvancedTrackingSheet by remember { mutableStateOf(false) }
    var showOneRepMaxFormulaSheet by remember { mutableStateOf(false) }
    var showDefaultBarWeightDialog by remember { mutableStateOf(false) }
    val hevyFilePicker = rememberCsvFilePicker(
        onFileSelected = screenModel::prepareHevyImport,
        onError = screenModel::reportHevyFileError,
    )
    val backupFileActions = rememberKineticBackupFileActions(
        onBackupImported = screenModel::prepareKineticRestore,
        onExported = screenModel::reportBackupSaved,
        onExportCancelled = screenModel::reportBackupSaveCancelled,
        onError = screenModel::reportBackupFileError,
    )
    val requestWorkoutReminderPermission = rememberWorkoutReminderPermissionRequester(
        onResult = screenModel::onWorkoutReminderPermissionResult,
    )
    val dataActionsEnabled = state.backupState == BackupUiState.Idle &&
        !state.isExporting &&
        state.hevyImportState == HevyImportUiState.Idle &&
        state.clearAllDataState !is ClearAllDataUiState.Clearing

    LaunchedEffect(state.notificationPermissionRequest) {
        if (screenModel.consumeNotificationPermissionRequest()) requestWorkoutReminderPermission()
    }

    LaunchedEffect(state.backupToSave) {
        state.backupToSave?.let {
            screenModel.backupSaveStarted()
            backupFileActions.export(it)
        }
    }

    if (state.errorMessage != null) {
        AlertDialog(
            onDismissRequest = { screenModel.clearError() },
            confirmButton = {
                TextButton(onClick = { screenModel.clearError() }) { Text("OK") }
            },
            title = { Text("Error") },
            text = { Text(state.errorMessage!!) }
        )
    }

    when (val clearState = state.clearAllDataState) {
        ClearAllDataUiState.Idle -> Unit
        ClearAllDataUiState.Clearing -> AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            title = { Text("Clearing app data") },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(16.dp))
                    Text("Deleting personal workouts, plans, exercises, and settings...")
                }
            },
        )
        ClearAllDataUiState.Success -> AlertDialog(
            onDismissRequest = screenModel::dismissClearAllDataStatus,
            confirmButton = {
                TextButton(onClick = screenModel::dismissClearAllDataStatus) { Text("OK") }
            },
            title = { Text("App data cleared") },
            text = { Text("Your personal data was cleared. Built-in exercises and default plans remain available.") },
        )
        is ClearAllDataUiState.Failure -> AlertDialog(
            onDismissRequest = screenModel::dismissClearAllDataStatus,
            confirmButton = {
                TextButton(onClick = screenModel::dismissClearAllDataStatus) { Text("OK") }
            },
            title = { Text("Clear failed") },
            text = { Text(clearState.message) },
        )
    }

    when (val importState = state.hevyImportState) {
        HevyImportUiState.Idle -> Unit
        HevyImportUiState.Preparing,
        HevyImportUiState.Importing,
        -> AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            title = { Text(if (importState == HevyImportUiState.Preparing) "Reading Hevy export" else "Importing workouts") },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(16.dp))
                    Text(if (importState == HevyImportUiState.Preparing) "Checking workouts and exercises..." else "Adding workouts to Kinetic...")
                }
            },
        )
        is HevyImportUiState.Preview -> AlertDialog(
            onDismissRequest = screenModel::cancelHevyImport,
            title = { Text("Import Hevy workouts?") },
            text = { HevyImportDetails(importState) },
            confirmButton = {
                Button(onClick = screenModel::confirmHevyImport) {
                    Text("Import ${importState.workoutCount - importState.duplicateWorkoutCount}")
                }
            },
            dismissButton = {
                TextButton(onClick = screenModel::cancelHevyImport) { Text("Cancel") }
            },
        )
        is HevyImportUiState.Success -> AlertDialog(
            onDismissRequest = screenModel::cancelHevyImport,
            title = { Text("Import complete") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Imported ${importState.importedWorkoutCount} workouts.")
                    if (importState.duplicateWorkoutCount > 0) Text("Skipped ${importState.duplicateWorkoutCount} workouts already in Kinetic.")
                    if (importState.customExerciseCount > 0) Text("Created ${importState.customExerciseCount} custom exercises.")
                    if (importState.skippedRowCount > 0) Text("Skipped ${importState.skippedRowCount} incomplete or invalid rows.")
                    if (importState.warnings.isNotEmpty()) Text("Completed with ${importState.warnings.size} warnings.")
                }
            },
            confirmButton = {
                if (importState.customExerciseCount > 0) {
                    Button(
                        onClick = {
                            screenModel.cancelHevyImport()
                            onNavigateToImportCleanup()
                        },
                    ) {
                        Text("Review exercises")
                    }
                } else {
                    TextButton(onClick = screenModel::cancelHevyImport) { Text("OK") }
                }
            },
            dismissButton = if (importState.customExerciseCount > 0) {
                { TextButton(onClick = screenModel::cancelHevyImport) { Text("Later") } }
            } else null,
        )
        is HevyImportUiState.Error -> AlertDialog(
            onDismissRequest = screenModel::cancelHevyImport,
            title = { Text("Import failed") },
            text = { Text(importState.message) },
            confirmButton = {
                TextButton(onClick = screenModel::cancelHevyImport) { Text("OK") }
            },
        )
    }

    when (val backupState = state.backupState) {
        BackupUiState.Idle -> Unit
        BackupUiState.Exporting,
        BackupUiState.Saving,
        BackupUiState.Restoring,
        -> AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            title = {
                Text(
                    when (backupState) {
                        BackupUiState.Exporting -> "Preparing Kinetic backup"
                        BackupUiState.Saving -> "Saving Kinetic backup"
                        else -> "Restoring Kinetic backup"
                    },
                )
            },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(16.dp))
                    Text(
                        when (backupState) {
                            BackupUiState.Exporting -> "Collecting all local app data..."
                            BackupUiState.Saving -> "Choose where to save the backup file..."
                            else -> "Replacing local app data safely..."
                        },
                    )
                }
            },
        )
        BackupUiState.ConfirmRestore -> AlertDialog(
            onDismissRequest = screenModel::dismissBackupStatus,
            title = { Text("Restore Kinetic backup?") },
            text = {
                Text(
                    "This replaces all current workouts, the active workout, plans, exercises, body tracking history, " +
                        "profile, and preferences with the selected backup. Photo files are not included; keep separate copies. The file is validated before any data changes.",
                )
            },
            confirmButton = { Button(onClick = screenModel::confirmKineticRestore) { Text("Restore backup") } },
            dismissButton = { TextButton(onClick = screenModel::dismissBackupStatus) { Text("Cancel") } },
        )
        is BackupUiState.Success -> AlertDialog(
            onDismissRequest = screenModel::dismissBackupStatus,
            title = { Text("Kinetic backup") },
            text = { Text(backupState.message) },
            confirmButton = { TextButton(onClick = screenModel::dismissBackupStatus) { Text("OK") } },
        )
        is BackupUiState.Failure -> AlertDialog(
            onDismissRequest = screenModel::dismissBackupStatus,
            title = { Text("Kinetic backup error") },
            text = { Text(backupState.message) },
            confirmButton = { TextButton(onClick = screenModel::dismissBackupStatus) { Text("OK") } },
        )
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Clear all data?") },
            text = {
                Text(
                    "This will permanently delete your workouts, body tracking history, custom measurements, " +
                        "custom/imported exercises, plans, and settings. Built-in measurements and exercises and " +
                        "default plans/templates will remain. This cannot be undone.",
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        screenModel.clearAllData()
                        showClearConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Delete everything")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // 1. PROFILE SECTION
        item {
            SectionHeader(title = "Profile")
        }
        item {
            KineticCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Column {
                    SettingsRow(
                        label = "Edit profile",
                        value = state.user?.displayName ?: "",
                        onClick = { showEditProfileSheet = true }
                    )
                    SettingsDivider()
                    SettingsRow(label = "Body tracking", onClick = onNavigateToBodyweight)
                    SettingsDivider()
                    SettingsRow(
                        label = "Height",
                        value = state.user?.height?.let { formatHeight(it, state.heightUnit) } ?: "Not set",
                        onClick = { showEditProfileSheet = true },
                    )
                    SettingsDivider()
                    SettingsStaticRow(label = "Estimated BMI", value = state.estimatedBmi?.toString() ?: "—")
                }
            }
        }

        // 2. APPEARANCE SECTION
        item {
            SectionHeader(title = "Appearance")
        }
        item {
            ThemeSettings(state, screenModel, Modifier.fillMaxWidth().padding(horizontal = 16.dp))
        }

        // 3. PREFERENCES SECTION
        item {
            SectionHeader(title = "Preferences")
        }
        item {
            KineticCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Column {
                    SettingsRow(
                        label = "Rest timer",
                        value = formatTimerDuration(state.defaultRestTimeSeconds),
                        onClick = onNavigateToRestTimerSettings,
                    )
                    SettingsDivider()
                    SettingsRow(
                        label = "Advanced tracking",
                        value = state.advancedTrackingMode.displayName(),
                        onClick = { showAdvancedTrackingSheet = true }
                    )
                    SettingsDivider()
                    SettingsRow(
                        label = "1RM formula",
                        value = state.oneRepMaxFormula.displayName(),
                        onClick = { showOneRepMaxFormulaSheet = true }
                    )
                    SettingsDivider()
                    SettingsRow(
                        label = "First day of week",
                        value = state.firstDayOfWeek.displayName(),
                        onClick = { showFirstDaySheet = true }
                    )
                    SettingsDivider()
                    WeeklyWorkoutGoalRow(
                        value = "${state.weeklyWorkoutGoal} workouts/week",
                        onClick = { showWeeklyGoalSheet = true }
                    )
                    SettingsDivider()
                    ToggleRow(
                        label = "Plate calculator",
                        checked = state.plateMathEnabled,
                        onCheckedChange = screenModel::updatePlateMathEnabled
                    )
                    SettingsDivider()
                    ToggleRow(
                        label = "Warm-up suggestions",
                        checked = state.warmupSetSuggestions,
                        onCheckedChange = screenModel::updateWarmupSetSuggestions,
                    )
                    SettingsDivider()
                    SettingsRow(
                        label = "Default bar weight",
                        value = "${PlateMathCalculator.barWeightKgFor(state.defaultBarWeightKg, state.weightUnit).kgToDisplay(state.weightUnit)} ${weightUnitLabel(state.weightUnit)}",
                        onClick = { showDefaultBarWeightDialog = true }
                    )
                    SettingsDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Weight unit",
                            modifier = Modifier.weight(1f).padding(end = 12.dp),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        SegmentedToggle(
                            options = listOf("KG", "LBS"),
                            selectedOption = if (state.weightUnit == WeightUnit.KG) "KG" else "LBS",
                            onOptionSelected = { option ->
                                screenModel.updateWeightUnit(if (option == "KG") WeightUnit.KG else WeightUnit.LBS)
                            }
                        )
                    }
                    SettingsDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Height unit",
                            modifier = Modifier.weight(1f).padding(end = 12.dp),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        SegmentedToggle(
                            options = listOf("CM", "IN"),
                            selectedOption = if (state.heightUnit == HeightUnit.CM) "CM" else "IN",
                            onOptionSelected = { option ->
                                screenModel.updateHeightUnit(if (option == "CM") HeightUnit.CM else HeightUnit.IN)
                            }
                        )
                    }
                }
            }
        }

        if (assistantSection != null) {
            item {
                SectionHeader(title = "Assistant")
            }
            item {
                assistantSection()
            }
        }

        if (state.workoutRemindersSupported) {
            item {
                SectionHeader(title = "Workout reminders")
            }
            item {
                KineticCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    Column {
                        ToggleRow(
                            label = "Workout reminders",
                            checked = state.workoutRemindersEnabled,
                            onCheckedChange = screenModel::updateWorkoutRemindersEnabled,
                        )
                        SettingsDivider()
                        SettingsRow(
                            label = "Time",
                            value = state.workoutReminderTime,
                            enabled = state.workoutRemindersEnabled,
                            onClick = { showWorkoutReminderTimeDialog = true },
                        )
                        SettingsDivider()
                        SettingsRow(
                            label = "Days",
                            value = state.workoutReminderDays.reminderDaysSummary(),
                            enabled = state.workoutRemindersEnabled,
                            onClick = { showWorkoutReminderDaysDialog = true },
                        )
                    }
                }
            }
        }

        // 4. DATA MANAGEMENT SECTION
        item {
            SectionHeader(title = "Data management")
        }
        item {
            KineticCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Column {
                    SettingsRow(label = "Import", enabled = dataActionsEnabled, onClick = { showImportChooser = true })
                    SettingsDivider()
                    SettingsRow(label = "Export", enabled = dataActionsEnabled, onClick = screenModel::exportKineticBackup)
                    SettingsDivider()
                    SettingsRow(
                        label = "Review imported exercises",
                        enabled = dataActionsEnabled,
                        onClick = onNavigateToImportCleanup,
                    )
                    SettingsDivider()
                    Text(
                        text = "Clear app data",
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(
                                enabled = dataActionsEnabled,
                                role = Role.Button,
                                onClick = { showClearConfirm = true },
                            )
                            .heightIn(min = 56.dp)
                            .wrapContentHeight(Alignment.CenterVertically)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (dataActionsEnabled) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline,
                    )
                }
            }
        }

        // 5. ABOUT SECTION
        item {
            SectionHeader(title = "About")
        }
        item {
            KineticCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Column {
                    SettingsStaticRow(label = "Version", value = appVersionLabel())
                }
            }
        }
    }

    if (showImportChooser) {
        ModalBottomSheet(
            onDismissRequest = { showImportChooser = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 12.dp),
            ) {
                Text("Import", style = MaterialTheme.typography.titleLarge)
                ImportChoice(
                    label = "Hevy workouts",
                    description = "Workout history from a Hevy CSV",
                    onClick = {
                        showImportChooser = false
                        hevyFilePicker()
                    },
                )
                SettingsDivider()
                ImportChoice(
                    label = "Kinetic backup",
                    description = "Restore and replace app data",
                    onClick = {
                        showImportChooser = false
                        backupFileActions.import()
                    },
                )
            }
        }
    }

    if (showFirstDaySheet) {
        ChoiceBottomSheet(
            title = "First day of week",
            options = FirstDayOfWeek.entries.map { ChoiceBottomSheetOption(it, it.displayName()) },
            selected = state.firstDayOfWeek,
            onSelect = {
                screenModel.updateFirstDayOfWeek(it)
                showFirstDaySheet = false
            },
            onDismiss = { showFirstDaySheet = false },
        )
    }

    if (showWeeklyGoalSheet) {
        ChoiceBottomSheet(
            title = "Weekly workout goal",
            options = (1..7).map { ChoiceBottomSheetOption(it, "$it workout${if (it > 1) "s" else ""}/week") },
            selected = state.weeklyWorkoutGoal,
            onSelect = {
                screenModel.updateWeeklyWorkoutGoal(it)
                showWeeklyGoalSheet = false
            },
            onDismiss = { showWeeklyGoalSheet = false },
        )
    }

    if (showEditProfileSheet) {
        var editNameText by remember(state.user?.displayName) { mutableStateOf(state.user?.displayName ?: "") }
        var pendingDob by remember(state.user?.birthDate) { mutableStateOf(state.user?.birthDate) }
        var pendingHeight by remember(state.user?.height, state.heightUnit) {
            mutableStateOf(state.user?.height?.let { formatHeightInput(it, state.heightUnit) } ?: "")
        }

        if (showDatePicker) {
            app.kinetic.workout.ui.components.ScrollableDatePickerDialog(
                initialDate = pendingDob,
                onDismiss = { showDatePicker = false },
                onDateSelected = { date ->
                    pendingDob = date
                    showDatePicker = false
                }
            )
        }

        AlertDialog(
            onDismissRequest = { showEditProfileSheet = false },
            title = { Text("Edit profile") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column {
                        TextField(
                            value = editNameText,
                            label = { Text("Name") },
                            onValueChange = { editNameText = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = KineticTextFieldDefaults.shape,
                            colors = KineticTextFieldDefaults.dialogColors(),
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        )
                    }

                    Column {
                        TextField(
                            value = pendingHeight,
                            label = { Text("Height (${heightUnitLabel(state.heightUnit)})") },
                            onValueChange = { pendingHeight = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = KineticTextFieldDefaults.shape,
                            colors = KineticTextFieldDefaults.dialogColors(),
                            placeholder = { Text("Not set") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                        )
                    }

                    Column {
                        Text(
                            text = "Date of birth",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .clip(KineticTextFieldDefaults.shape)
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                .semantics(mergeDescendants = true) {
                                    contentDescription = "Date of birth: ${pendingDob ?: "Not set"}"
                                }
                                .clickable { showDatePicker = true }
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = pendingDob?.toString() ?: "Not set",
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (pendingDob != null) MaterialTheme.colorScheme.onSurface
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Icon(
                                imageVector = MaterialSymbols.Outlined.Chevron_right,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        screenModel.saveProfile(editNameText, pendingDob, pendingHeight, state.heightUnit) {
                            showEditProfileSheet = false
                        }
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditProfileSheet = false }) { Text("Cancel") }
            }
        )
    }

    if (showWorkoutReminderTimeDialog) {
        WorkoutReminderTimeDialog(
            initialTime = state.workoutReminderTime,
            onDismiss = { showWorkoutReminderTimeDialog = false },
            onConfirm = { time ->
                screenModel.updateWorkoutReminderTime(time)
                showWorkoutReminderTimeDialog = false
            },
        )
    }

    if (showWorkoutReminderDaysDialog) {
        WorkoutReminderDaysDialog(
            initialDays = state.workoutReminderDays,
            onDismiss = { showWorkoutReminderDaysDialog = false },
            onConfirm = { days ->
                screenModel.updateWorkoutReminderDays(days)
                showWorkoutReminderDaysDialog = false
            },
        )
    }

    if (showAdvancedTrackingSheet) {
        ChoiceBottomSheet(
            title = "Advanced tracking",
            options = AdvancedTrackingMode.entries.map {
                ChoiceBottomSheetOption(it, "${it.displayName()} · ${it.description()}")
            },
            selected = state.advancedTrackingMode,
            onSelect = {
                screenModel.updateAdvancedTrackingMode(it)
                showAdvancedTrackingSheet = false
            },
            onDismiss = { showAdvancedTrackingSheet = false },
        )
    }

    if (showOneRepMaxFormulaSheet) {
        ChoiceBottomSheet(
            title = "1RM formula",
            options = OneRepMaxFormula.entries.map { ChoiceBottomSheetOption(it, it.displayName()) },
            selected = state.oneRepMaxFormula,
            onSelect = {
                screenModel.updateOneRepMaxFormula(it)
                showOneRepMaxFormulaSheet = false
            },
            onDismiss = { showOneRepMaxFormulaSheet = false },
        )
    }

    if (showDefaultBarWeightDialog) {
        var barWeightText by remember(state.defaultBarWeightKg, state.weightUnit) {
            mutableStateOf(PlateMathCalculator.barWeightKgFor(state.defaultBarWeightKg, state.weightUnit).kgToDisplay(state.weightUnit))
        }
        val parsedBarWeight = barWeightText.toDoubleOrNull()
        val isValid = parsedBarWeight != null && parsedBarWeight > 0.0

        AlertDialog(
            onDismissRequest = { showDefaultBarWeightDialog = false },
            title = { Text("Default bar weight") },
            text = {
                TextField(
                    value = barWeightText,
                    onValueChange = { newValue ->
                        if (newValue.isEmpty() || newValue.all { it.isDigit() || it == '.' }) {
                            barWeightText = newValue
                        }
                    },
                    label = { Text("Weight (${weightUnitLabel(state.weightUnit)})") },
                    singleLine = true,
                    shape = KineticTextFieldDefaults.shape,
                    colors = KineticTextFieldDefaults.dialogColors(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val displayWeight = parsedBarWeight ?: return@Button
                        screenModel.updateDefaultBarWeightKg(displayWeight.displayWeightToKg(state.weightUnit))
                        showDefaultBarWeightDialog = false
                    },
                    enabled = isValid,
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDefaultBarWeightDialog = false }) { Text("Cancel") }
            }
        )
    }
}

private fun formatHeight(heightCm: Double, heightUnit: HeightUnit): String =
    "${formatHeightInput(heightCm, heightUnit)} ${heightUnitLabel(heightUnit)}"

private fun formatTimerDuration(totalSeconds: Int): String {
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return if (seconds == 0) {
        "${minutes}m"
    } else {
        "${minutes}m ${seconds}s"
    }
}

private fun formatHeightInput(heightCm: Double, heightUnit: HeightUnit): String {
    val value = heightCm.cmToDisplayHeight(heightUnit)
    val rounded = kotlin.math.round(value * HEIGHT_DECIMAL_SCALE) / HEIGHT_DECIMAL_SCALE
    return if (rounded == rounded.toLong().toDouble()) rounded.toLong().toString() else rounded.toString()
}

@Composable
private fun HevyImportDetails(state: HevyImportUiState.Preview) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("${state.workoutCount} workouts, ${state.exerciseCount} exercises, and ${state.setCount} sets found.")
        if (state.duplicateWorkoutCount > 0) {
            Text("${state.duplicateWorkoutCount} workouts are already in Kinetic and will be skipped.")
        }
        if (state.customExerciseCount > 0) {
            Text("${state.customExerciseCount} unmatched exercises will be created as custom exercises.")
        }
        if (state.skippedRowCount > 0) {
            Text("${state.skippedRowCount} incomplete or invalid rows will be skipped.")
        }
        state.warnings.take(3).forEach { warning ->
            Text("- $warning", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (state.warnings.size > 3) {
            Text("And ${state.warnings.size - 3} more warnings.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SegmentedToggle(
    options: List<String>,
    selectedOption: String,
    onOptionSelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { option ->
            val isSelected = option == selectedOption
            Box(
                modifier = Modifier
                    .widthIn(min = 48.dp)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        if (isSelected) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerHigh,
                    )
                    .selectable(
                        selected = isSelected,
                        role = Role.RadioButton,
                        onClick = { onOptionSelected(option) },
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = option.lowercase(),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
internal fun SettingsRow(
    label: String,
    value: String? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val contentColor = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f).padding(end = 12.dp),
            style = MaterialTheme.typography.bodyLarge,
            color = contentColor,
        )
        if (value != null) {
            // Unweighted so the value hugs the chevron; the label takes the remaining width.
            Text(
                text = value,
                modifier = Modifier.widthIn(max = 200.dp),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.End,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.width(4.dp))
        }
        Icon(
            imageVector = MaterialSymbols.Outlined.Chevron_right,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun ImportChoice(
    label: String,
    description: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Icon(
            imageVector = MaterialSymbols.Outlined.Chevron_right,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outline,
        )
    }
}

@Composable
private fun WeeklyWorkoutGoalRow(
    value: String,
    onClick: () -> Unit,
) {
    SettingsRow(label = "Weekly workout goal", value = value, onClick = onClick)
}

@Composable
private fun SettingsStaticRow(
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.semantics { contentDescription = label },
        )
    }
}

@Composable
internal fun SettingsDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(1.dp)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)),
    )
}

@Composable
internal fun settingsTextFieldColors() = TextFieldDefaults.colors(
    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    errorContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent,
    disabledIndicatorColor = Color.Transparent,
    errorIndicatorColor = Color.Transparent,
)

private fun FirstDayOfWeek.displayName(): String = name.lowercase().replaceFirstChar(Char::titlecase)

private fun Set<DayOfWeek>.reminderDaysSummary(): String = when (size) {
    7 -> "Every day"
    else -> DayOfWeek.entries
        .filter { it in this }
        .joinToString(", ") { it.name.take(3).lowercase().replaceFirstChar(Char::titlecase) }
}

private fun AdvancedTrackingMode.displayName(): String = when (this) {
    AdvancedTrackingMode.NONE -> "None"
    AdvancedTrackingMode.RPE -> "RPE"
    AdvancedTrackingMode.RIR -> "RIR"
}

private fun AdvancedTrackingMode.description(): String = when (this) {
    AdvancedTrackingMode.NONE -> "No tracking column"
    AdvancedTrackingMode.RPE -> "Rate of perceived exertion"
    AdvancedTrackingMode.RIR -> "Reps in reserve"
}

private fun OneRepMaxFormula.displayName(): String = when (this) {
    OneRepMaxFormula.EPLEY -> "Epley"
    OneRepMaxFormula.BRZYCKI -> "Brzycki"
    OneRepMaxFormula.LANDER -> "Lander"
    OneRepMaxFormula.LOMBARDI -> "Lombardi"
}
