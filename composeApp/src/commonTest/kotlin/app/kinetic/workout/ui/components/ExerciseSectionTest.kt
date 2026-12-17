package app.kinetic.workout.ui.components

import app.kinetic.workout.core.display.kgToDisplay
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.ProgressionDraft
import app.kinetic.workout.domain.model.ProgressionRecommendation
import app.kinetic.workout.domain.model.ProgressionType
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.TemplateSetTarget
import app.kinetic.workout.domain.model.preferences.AdvancedTrackingMode
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.stats.PersonalRecordDimension
import app.kinetic.workout.presentation.workout.ExerciseInSessionUi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds

class ExerciseSectionTest {
    @Test
    fun `completion reports one correction only after considering suggestions`() {
        val messages = mutableListOf<String>()
        fun complete(input: SetInputState, hint: RecordedSet?) =
            resolveSetCompletion(input, hint, WeightUnit.KG, AdvancedTrackingMode.NONE, onInvalid = { messages.add(it) })
        val suggestion = RecordedSet(reps = 8, weightKg = 50.0)
        assertNull(complete(SetInputState(), null))
        assertNull(complete(SetInputState(reps = "0"), suggestion))
        assertNull(complete(SetInputState(), suggestion.copy(weightKg = null)))
        assertEquals(8, complete(SetInputState(), suggestion)?.reps)
        assertEquals(listOf("Enter reps", "Enter reps", "Enter weight"), messages)
    }

    @Test
    fun `ordinary and drop guidance stays blank until accepted while recorded rows hydrate`() {
        for (type in listOf(SetType.Normal, SetType.Drop)) {
            val occurrence = ExerciseInSession(exercise = exercise, order = 0, targetWeightKg = 60.0,
                plannedSetTargets = listOf(TemplateSetTarget(1, type, 8)))
            for (previous in listOf(null, RecordedSet(id = 1, setType = type, reps = 10, weightKg = 65.0))) {
                val ui = ExerciseInSessionUi(occurrence, suggestedSets = listOfNotNull(previous))
                val input = initialSetInputStates(ui, AdvancedTrackingMode.NONE, WeightUnit.KG).single()
                assertEquals("", input.weight)
                assertEquals("", input.reps)
                val suggestion = setEntrySuggestion(previous, occurrence, 1)
                val accepted = resolveSetCompletion(input, suggestion, WeightUnit.KG, AdvancedTrackingMode.NONE)!!
                assertEquals(previous?.weightKg ?: 60.0, accepted.weightKg)
                assertEquals(previous?.reps ?: 8, accepted.reps)
                assertEquals(true, accepted.input.completed)
                val hydrated = initialSetInputStates(ui.copy(exercise = occurrence.copy(sets = listOf(
                    RecordedSet(1, type, accepted.reps, accepted.weightKg)))), AdvancedTrackingMode.NONE, WeightUnit.KG).single()
                assertEquals(accepted.input.weight, hydrated.weight)
                assertEquals(accepted.input.reps, hydrated.reps)
            }
        }
    }

    @Test
    fun `trophy explanation lists every earned category in stable order`() {
        assertEquals(listOf("Highest weight", "Highest estimated 1RM", "Highest set volume"),
            personalRecordLabels(PersonalRecordDimension.entries.reversed().toSet()))
        assertEquals(listOf("Highest set volume"), personalRecordLabels(setOf(PersonalRecordDimension.SET_VOLUME)))
        assertEquals(emptyList(), personalRecordLabels(emptySet()))
    }

    @Test
    fun `bodyweight rows hydrate added load in KG and LBS and plain reps complete without load`() {
        val weighted = Exercise("builtin-weighted-pull-up", "Weighted", equipment = setOf(app.kinetic.workout.domain.model.Equipment.BODYWEIGHT))
        val ordinary = weighted.copy(id = "plain")
        val recorded = RecordedSet(id = 1, reps = 8, weightKg = 100.0, bodyweightKg = 80.0)
        for (unit in WeightUnit.entries) {
            val ui = ExerciseInSessionUi(ExerciseInSession(exercise = weighted, order = 0, sets = listOf(recorded)))
            val input = initialSetInputStates(ui, AdvancedTrackingMode.NONE, unit).single()
            assertEquals(if (unit == WeightUnit.KG) "20" else "44.09", input.weight)
            assertEquals(20.0, input.weightKg)
            val completion = resolveSetCompletion(input, null, unit, AdvancedTrackingMode.NONE)
            assertEquals(20.0, completion?.weightKg)
            val plain = initialSetInputStates(ui.copy(exercise = ui.exercise.copy(exercise = ordinary)), AdvancedTrackingMode.NONE, unit).single()
            assertEquals(0.0, plain.weightKg)
            assertEquals(0.0, resolveSetCompletion(SetInputState(reps = "8"), null, unit, AdvancedTrackingMode.NONE,
                load = app.kinetic.workout.domain.model.ExerciseLoad.BODYWEIGHT)?.weightKg)
        }
    }

    @Test
    fun `zero loads complete explicitly and from suggestions in either display unit`() {
        for (unit in WeightUnit.entries) {
            for ((input, suggestion) in listOf(
                SetInputState(weight = "0", reps = "8") to null,
                SetInputState() to RecordedSet(reps = 8, weightKg = 0.0),
                SetInputState(weight = "0") to RecordedSet(reps = 8, weightKg = 60.0),
            )) {
                val completion = resolveSetCompletion(input, suggestion, unit, AdvancedTrackingMode.NONE)
                assertEquals(0.0, completion?.weightKg)
                assertEquals(8, completion?.reps)
                assertEquals(true, completion?.input?.completed)
            }
        }
    }

    @Test
    fun `recorded RPE and zero planned load hydrate concisely without changing stored values`() {
        for (rpe in listOf(8.0, 8.5)) {
            val ui = ExerciseInSessionUi(ExerciseInSession(
                exercise = Exercise("exercise", "Exercise"), order = 0,
                targetWeightKg = 0.0,
                plannedSetTargets = listOf(TemplateSetTarget(order = 1), TemplateSetTarget(order = 2)),
                sets = listOf(RecordedSet(id = 1, reps = 8, weightKg = 0.0, rpe = rpe)),
            ))
            val rows = initialSetInputStates(ui, AdvancedTrackingMode.RPE, WeightUnit.KG)
            assertEquals(if (rpe == 8.0) "8" else "8.5", rows.first().rpe)
            assertEquals(listOf("0", ""), rows.map { it.weight })
            assertEquals(rpe, ui.exercise.sets.single().rpe)
        }
    }

    private val exercise = Exercise(id = "exercise-1", name = "Bench Press")

    @Test
    fun `row keys survive planned insertion and null order fallbacks remain unique`() {
        val survivors = listOf(SetInputState(2, weight = "70"), SetInputState(), SetInputState())
        val restored = listOf(SetInputState(1)) + survivors
        assertEquals(survivors.indices.map { survivors.setInputRowKey(it) }, (1..3).map { restored.setInputRowKey(it) })
        assertEquals(4, restored.indices.map { restored.setInputRowKey(it) }.toSet().size)
        assertEquals(2, restored.setInputRowKey(1))
    }

    @Test
    fun `add restores missing planned order and type without resurrecting completion`() {
        val occurrence = ExerciseInSession(exercise = exercise, order = 0, plannedSetTargets = listOf(
            TemplateSetTarget(1), TemplateSetTarget(2), TemplateSetTarget(3), TemplateSetTarget(4, SetType.Failure),
        ))
        val original = initialSetInputStates(ExerciseInSessionUi(occurrence), AdvancedTrackingMode.NONE, WeightUnit.KG)
        for (removed in original) {
            val surviving = original.filterNot { it.setOrder == removed.setOrder }
            val restored = nextSetInputState(surviving, occurrence)
            assertEquals(removed.setOrder, restored.setOrder)
            assertEquals(removed.setType, restored.setType)
            assertEquals(false, restored.completed)
            assertEquals("", restored.weight)
            assertEquals("", restored.reps)
            val rows = (surviving + restored).sortedBy { it.setOrder }
            assertEquals(listOf(1, 2, 3, 4), rows.map { it.setOrder })
            assertEquals(listOf(SetType.Normal, SetType.Normal, SetType.Normal, SetType.Failure), rows.map { it.setType })
        }
        assertEquals(SetInputState(setOrder = 5), nextSetInputState(original, occurrence))
    }

    @Test
    fun `missing warmup restored before an extra row is appended`() {
        val occurrence = ExerciseInSession(exercise = exercise, order = 0, plannedSetTargets = listOf(
            TemplateSetTarget(1, SetType.Warmup), TemplateSetTarget(2),
        ))
        val rows = listOf(SetInputState(2, completed = true), SetInputState(3, weight = "70", reps = "8"))
        assertEquals(SetInputState(1, SetType.Warmup), nextSetInputState(rows, occurrence))
        assertEquals(SetInputState(4), nextSetInputState(rows + SetInputState(1, SetType.Warmup), occurrence))
    }

    @Test
    fun `planned targets create one incomplete input per set`() {
        val plannedTargets = listOf(
            TemplateSetTarget(order = 1, setType = SetType.Warmup, targetReps = 10),
            TemplateSetTarget(order = 2, setType = SetType.Normal, targetReps = 8),
            TemplateSetTarget(order = 3, setType = SetType.Failure, targetReps = 6),
        )

        val rows = initialSetInputStates(
            exerciseUi = ExerciseInSessionUi(
                exercise = ExerciseInSession(
                    exercise = exercise,
                    order = 1,
                    targetWeightKg = 60.0,
                    plannedSetTargets = plannedTargets,
                ),
            ),
            advancedTrackingMode = AdvancedTrackingMode.NONE,
            effectiveUnit = WeightUnit.KG,
        )

        assertEquals(3, rows.size)
        assertEquals(plannedTargets.map { it.setType }, rows.map { it.setType })
        assertEquals(listOf("", "", ""), rows.map { it.reps })
        assertEquals(listOf("", "", ""), rows.map { it.weight })
        assertEquals(listOf(false, false, false), rows.map { it.completed })
    }

    @Test
    fun `planned target weight stays unaccepted in either display unit`() {
        val rows = initialSetInputStates(
            exerciseUi = ExerciseInSessionUi(
                exercise = ExerciseInSession(
                    exercise = exercise,
                    order = 1,
                    targetWeightKg = 60.0,
                    plannedSetTargets = listOf(TemplateSetTarget(order = 1, targetReps = 8)),
                ),
            ),
            advancedTrackingMode = AdvancedTrackingMode.NONE,
            effectiveUnit = WeightUnit.LBS,
        )

        assertEquals(listOf(""), rows.map { it.weight })
        assertEquals(listOf(null), rows.map { it.weightKg })
    }

    @Test
    fun `recorded set weight is displayed in the display unit`() {
        val rows = initialSetInputStates(
            exerciseUi = ExerciseInSessionUi(
                exercise = ExerciseInSession(
                    exercise = exercise,
                    order = 1,
                    sets = listOf(RecordedSet(id = 1, reps = 8, weightKg = 100.0)),
                ),
            ),
            advancedTrackingMode = AdvancedTrackingMode.NONE,
            effectiveUnit = WeightUnit.LBS,
        )

        assertEquals(listOf("220.46"), rows.map { it.weight })
        assertEquals(listOf(100.0), rows.map { it.weightKg })
    }

    @Test
    fun `warmup drafts are unchecked and retain canonical kg in lb display`() {
        val rows = initialSetInputStates(
            exerciseUi = ExerciseInSessionUi(
                exercise = ExerciseInSession(exercise = exercise, order = 1),
                warmupDrafts = listOf(
                    RecordedSet(id = 4, setType = SetType.Warmup, reps = 8, weightKg = 40.0),
                ),
            ),
            advancedTrackingMode = AdvancedTrackingMode.NONE,
            effectiveUnit = WeightUnit.LBS,
        )

        assertEquals(listOf(4), rows.map { it.setOrder })
        assertEquals(listOf(SetType.Warmup), rows.map { it.setType })
        assertEquals(listOf(false), rows.map { it.completed })
        assertEquals("88.18", rows.last().weight)
        assertEquals(40.0, rows.last().weightKg)
    }

    @Test
    fun `custom exercise gets one blank default input`() {
        val rows = initialSetInputStates(
            exerciseUi = ExerciseInSessionUi(
                exercise = ExerciseInSession(exercise = exercise, order = 1),
            ),
            advancedTrackingMode = AdvancedTrackingMode.NONE,
            effectiveUnit = WeightUnit.KG,
        )

        assertEquals(listOf(SetInputState(setOrder = 1)), rows)
    }

    @Test
    fun `duration exercise inputs use seconds and hide weighted values`() {
        val durationExercise = exercise.copy(trackingType = ExerciseTrackingType.DURATION)
        val rows = initialSetInputStates(
            exerciseUi = ExerciseInSessionUi(
                exercise = ExerciseInSession(
                    exercise = durationExercise,
                    order = 1,
                    targetWeightKg = 60.0,
                    plannedSetTargets = listOf(TemplateSetTarget(order = 1, targetReps = 8)),
                    sets = listOf(RecordedSet(id = 1, reps = 1, weightKg = null, duration = 90.seconds)),
                ),
            ),
            advancedTrackingMode = AdvancedTrackingMode.RPE,
            effectiveUnit = WeightUnit.LBS,
        )

        assertEquals("90", rows.single().durationSeconds)
        assertEquals("", rows.single().weight)
        assertEquals("", rows.single().reps)
    }

    @Test
    fun `duration completion requires positive seconds and stores one internal rep`() {
        val completion = resolveDurationSetCompletion(
            input = SetInputState(durationSeconds = "90"),
            suggestion = null,
        )

        assertEquals(90, completion?.durationSeconds)
        assertEquals("1", completion?.input?.reps)
        assertEquals(true, completion?.input?.completed)
        assertNull(
            resolveDurationSetCompletion(
                input = SetInputState(durationSeconds = "0"),
                suggestion = null,
            ),
        )
    }

    @Test
    fun `duration prior suggestions format as minutes and seconds`() {
        val completion = resolveDurationSetCompletion(
            input = SetInputState(),
            suggestion = RecordedSet(reps = 1, weightKg = null, duration = 90.seconds),
        )

        assertEquals(90, completion?.durationSeconds)
        assertEquals("90", completion?.input?.durationSeconds)
        assertEquals("01:30", app.kinetic.workout.presentation.exercise.formatExerciseDuration(90))
    }

    @Test
    fun `recorded sets overlay planned rows by set order rather than completion order`() {
        val rows = initialSetInputStates(
            exerciseUi = ExerciseInSessionUi(
                exercise = ExerciseInSession(
                    exercise = exercise,
                    order = 0,
                    plannedSetTargets = listOf(
                        TemplateSetTarget(order = 1, targetReps = 8),
                        TemplateSetTarget(order = 2, targetReps = 9),
                        TemplateSetTarget(order = 3, targetReps = 10),
                    ),
                    sets = listOf(
                        RecordedSet(id = 1, reps = 7, weightKg = 50.0),
                        RecordedSet(id = 3, reps = 11, weightKg = 60.0),
                    ),
                ),
            ),
            advancedTrackingMode = AdvancedTrackingMode.NONE,
            effectiveUnit = WeightUnit.KG,
        )

        assertEquals(listOf(true, false, true), rows.map { it.completed })
        assertEquals(listOf("7", "", "11"), rows.map { it.reps })
        assertEquals(listOf(1, 2, 3), rows.map { it.setOrder })
    }

    @Test
    fun `history guidance matches gapped rows by set order`() {
        val history = listOf(
            RecordedSet(id = 1, reps = 8, weightKg = 50.0),
            RecordedSet(id = 3, reps = 10, weightKg = 60.0),
        )

        assertEquals(60.0, history.matchingSet(setOrder = 3, fallbackIndex = 1)?.weightKg)
        assertNull(history.matchingSet(setOrder = 2, fallbackIndex = 1))
        assertEquals(60.0, history.matchingSet(setOrder = null, fallbackIndex = 1)?.weightKg)
    }

    @Test
    fun `checkbox completion requires nonnegative finite entered weight and positive reps`() {
        val valid = resolveSetCompletion(
            input = SetInputState(weight = "62.5", reps = "8"),
            suggestion = null,
            effectiveUnit = WeightUnit.KG,
            advancedTrackingMode = AdvancedTrackingMode.NONE,
        )

        assertEquals(62.5, valid?.weightKg)
        assertEquals(8, valid?.reps)
        assertEquals(true, valid?.input?.completed)
        listOf(
            SetInputState(weight = "", reps = "8"),
            SetInputState(weight = "-1", reps = "8"),
            SetInputState(weight = "62.5", reps = ""),
            SetInputState(weight = "62.5", reps = "0"),
            SetInputState(weight = "62.5", weightKg = Double.NaN, reps = "8"),
        ).forEach { input ->
            assertNull(
                resolveSetCompletion(
                    input = input,
                    suggestion = null,
                    effectiveUnit = WeightUnit.KG,
                    advancedTrackingMode = AdvancedTrackingMode.NONE,
                ),
            )
        }
    }

    @Test
    fun `checkbox completion adopts and persists the exact complete prior suggestion`() {
        val completion = resolveSetCompletion(
            input = SetInputState(),
            suggestion = RecordedSet(reps = 7, weightKg = 62.567),
            effectiveUnit = WeightUnit.LBS,
            advancedTrackingMode = AdvancedTrackingMode.NONE,
        )

        assertEquals(62.567, completion?.weightKg)
        assertEquals(62.567, completion?.input?.weightKg)
        assertEquals(7, completion?.reps)
        assertEquals("7", completion?.input?.reps)
        assertEquals(true, completion?.input?.completed)
    }

    @Test
    fun `checkbox completion fills suggested weight while preserving entered reps`() {
        val completion = resolveSetCompletion(
            input = SetInputState(reps = "10"),
            suggestion = RecordedSet(reps = 0, weightKg = 62.567),
            effectiveUnit = WeightUnit.LBS,
            advancedTrackingMode = AdvancedTrackingMode.NONE,
        )

        assertEquals(62.567, completion?.weightKg)
        assertEquals(62.567, completion?.input?.weightKg)
        assertEquals("137.94", completion?.input?.weight)
        assertEquals(10, completion?.reps)
        assertEquals("10", completion?.input?.reps)
        assertEquals(true, completion?.input?.completed)
    }

    @Test
    fun `checkbox completion fills suggested reps while preserving entered weight`() {
        val completion = resolveSetCompletion(
            input = SetInputState(weight = "132.28", weightKg = 60.0),
            suggestion = RecordedSet(reps = 7, weightKg = null),
            effectiveUnit = WeightUnit.LBS,
            advancedTrackingMode = AdvancedTrackingMode.NONE,
        )

        assertEquals(60.0, completion?.weightKg)
        assertEquals("132.28", completion?.input?.weight)
        assertEquals(7, completion?.reps)
        assertEquals("7", completion?.input?.reps)
        assertEquals(true, completion?.input?.completed)
    }

    @Test
    fun `suggestions do not replace invalid explicit entries`() {
        listOf(
            SetInputState(weight = "-1"),
            SetInputState(weight = "invalid"),
            SetInputState(reps = "0"),
            SetInputState(reps = "invalid"),
        ).forEach { input ->
            assertNull(
                resolveSetCompletion(
                    input = input,
                    suggestion = RecordedSet(reps = 8, weightKg = 60.0),
                    effectiveUnit = WeightUnit.KG,
                    advancedTrackingMode = AdvancedTrackingMode.NONE,
                ),
            )
        }
    }

    @Test
    fun `checkbox completion does not adopt partial or invalid prior suggestions`() {
        listOf(
            RecordedSet(reps = 8, weightKg = null),
            RecordedSet(reps = 0, weightKg = 60.0),
            RecordedSet(reps = 8, weightKg = -1.0),
            RecordedSet(reps = 8, weightKg = Double.NaN),
        ).forEach { suggestion ->
            assertNull(
                resolveSetCompletion(
                    input = SetInputState(),
                    suggestion = suggestion,
                    effectiveUnit = WeightUnit.KG,
                    advancedTrackingMode = AdvancedTrackingMode.NONE,
                ),
            )
        }
    }

    @Test
    fun `RPE entry and selection complete only rows with valid load data`() {
        val input = SetInputState(weight = "80", reps = "5")
        val entered = resolveSetCompletion(
            input = input,
            suggestion = null,
            effectiveUnit = WeightUnit.KG,
            advancedTrackingMode = AdvancedTrackingMode.RPE,
            trackingValue = "8.5",
        )
        val selected = resolveSetCompletion(
            input = input,
            suggestion = null,
            effectiveUnit = WeightUnit.KG,
            advancedTrackingMode = AdvancedTrackingMode.RPE,
            trackingValue = "9.0",
        )

        assertEquals(8.5, entered?.rpe)
        assertEquals(9.0, selected?.rpe)
        val adopted = resolveSetCompletion(
            input = SetInputState(),
            suggestion = RecordedSet(reps = 5, weightKg = 80.0),
            effectiveUnit = WeightUnit.KG,
            advancedTrackingMode = AdvancedTrackingMode.RPE,
            trackingValue = "8.5",
        )
        assertEquals(80.0, adopted?.weightKg)
        assertEquals(5, adopted?.reps)
    }

    @Test
    fun `RIR selection completes only rows with valid load data`() {
        val completion = resolveSetCompletion(
            input = SetInputState(weight = "80", reps = "5"),
            suggestion = null,
            effectiveUnit = WeightUnit.KG,
            advancedTrackingMode = AdvancedTrackingMode.RIR,
            trackingValue = "2",
        )

        assertEquals(7.5, completion?.rpe)
        assertNull(
            resolveSetCompletion(
                input = SetInputState(weight = "80"),
                suggestion = null,
                effectiveUnit = WeightUnit.KG,
                advancedTrackingMode = AdvancedTrackingMode.RIR,
                trackingValue = "2",
            ),
        )

        val adopted = resolveSetCompletion(
            input = SetInputState(),
            suggestion = RecordedSet(reps = 6, weightKg = 75.0),
            effectiveUnit = WeightUnit.KG,
            advancedTrackingMode = AdvancedTrackingMode.RIR,
            trackingValue = "2",
        )
        assertEquals(75.0, adopted?.weightKg)
        assertEquals(6, adopted?.reps)
        assertEquals(7.5, adopted?.rpe)
    }

    @Test
    fun `prior notes are guidance only while current notes are blank`() {
        assertEquals("Keep elbows tucked", exerciseNotesGuidance("", "Keep elbows tucked"))
        assertNull(exerciseNotesGuidance("   ", "Keep elbows tucked"))
        assertNull(exerciseNotesGuidance("Current cue", "Keep elbows tucked"))
        assertNull(exerciseNotesGuidance("", "   "))
        assertNull(exerciseNotesGuidance("", null))
    }

    @Test
    fun `active prior notes remain guidance independently of current notes`() {
        assertEquals("Keep elbows tucked", activeExerciseNotesGuidance("Keep elbows tucked"))
        assertNull(activeExerciseNotesGuidance("   "))
        assertNull(activeExerciseNotesGuidance(null))
    }

    @Test
    fun `active notes use one line only when current and prior notes are blank`() {
        assertEquals(1, activeExerciseNotesMaxLines("", null))
        assertEquals(1, activeExerciseNotesMaxLines("", "   "))
        assertEquals(2, activeExerciseNotesMaxLines("Current cue", null))
        assertEquals(2, activeExerciseNotesMaxLines("", "Prior cue"))
        assertEquals(2, activeExerciseNotesMaxLines("Current cue", "Prior cue"))
    }

    @Test
    fun `duration digit conversion correctly formats and converts keypad entry`() {
        // Typing 1 -> 00:01 (1 sec)
        assertEquals("00:01", formatDurationDigits("1"))
        assertEquals("1", durationDigitsToSeconds("1"))

        // Typing 3 -> 00:13 (13 sec)
        assertEquals("00:13", formatDurationDigits("13"))
        assertEquals("13", durationDigitsToSeconds("13"))

        // Typing 0 -> 01:30 (90 sec)
        assertEquals("01:30", formatDurationDigits("130"))
        assertEquals("90", durationDigitsToSeconds("130"))

        // Pre-filled 90 sec -> converts to digits "130" which formats as 01:30
        assertEquals("130", secondsToDurationDigits("90"))
        assertEquals("01:30", formatDurationDigits(secondsToDurationDigits("90")))

        // Pre-filled 60 sec -> digits "100" which formats as 01:00
        assertEquals("100", secondsToDurationDigits("60"))
        assertEquals("01:00", formatDurationDigits(secondsToDurationDigits("60")))

        // Pre-filled 15 sec -> digits "15" which formats as 00:15
        assertEquals("15", secondsToDurationDigits("15"))
        assertEquals("00:15", formatDurationDigits(secondsToDurationDigits("15")))

        // Empty or 0 -> empty digits, displays empty (placeholder 00:00)
        assertEquals("", secondsToDurationDigits(""))
        assertEquals("", secondsToDurationDigits("0"))
        assertEquals("", formatDurationDigits(""))
        assertEquals("", durationDigitsToSeconds(""))
    }

    @Test
    fun `completing an empty set saves last time's hint or the differing progression hint`() {
        val occurrence = ExerciseInSession(exercise = exercise, order = 0, plannedSetTargets = listOf(TemplateSetTarget(1, targetReps = 8)))
        val previous = RecordedSet(id = 1, reps = 12, weightKg = 50.0)
        val lastTime = setEntryHint(setEntrySuggestion(previous, occurrence, 1), draft = null)
        val fromLastTime = resolveSetCompletion(SetInputState(setOrder = 1), lastTime, WeightUnit.KG, AdvancedTrackingMode.NONE)!!
        assertEquals(50.0, fromLastTime.weightKg)
        assertEquals(12, fromLastTime.reps)
        assertEquals("50", fromLastTime.input.weight)
        assertEquals(true, fromLastTime.input.completed)

        val progressed = setEntryHint(lastTime, ProgressionDraft(order = 1, setType = SetType.Normal, reps = 12, weightKg = 52.5))
        val fromSuggestion = resolveSetCompletion(SetInputState(setOrder = 1), progressed, WeightUnit.KG, AdvancedTrackingMode.NONE)!!
        assertEquals(52.5, fromSuggestion.weightKg)
        assertEquals(12, fromSuggestion.reps)

        val draftOnly = setEntryHint(null, ProgressionDraft(order = 2, setType = SetType.Normal, reps = 6, weightKg = 40.0))
        assertEquals(RecordedSet(id = 2, reps = 6, weightKg = 40.0), draftOnly)
    }

    @Test
    fun `routine history is muted but explicit recommendations are accented even when unchanged`() {
        val latest = RecordedSet(1, reps = 9, weightKg = 45.0)
        val routine = latest.copy(reps = 10, weightKg = 40.0)
        val ui = ExerciseInSessionUi(ExerciseInSession(exercise = exercise, order = 0),
            lastSessionSets = listOf(latest), suggestedSets = listOf(routine))
        val normal = listOf(SetType.Normal)
        assertEquals(SetGuidance(latest, routine, false, false), ExerciseGuidance(ui, WeightUnit.KG, normal).row(0))
        val draft = ProgressionDraft(1, SetType.Normal, 9, 45.0)
        val recommendation = ProgressionRecommendation(ProgressionType.DOUBLE_PROGRESSION, listOf(draft), "Keep load")
        val recommended = ExerciseGuidance(ui.copy(progressionSuggestion = recommendation), WeightUnit.KG, normal)
        assertEquals(SetGuidance(latest, latest, true, true), recommended.row(0))
    }

    @Test
    fun `removing a warm-up never moves warm-up guidance or drafts onto working sets`() {
        val warmup = RecordedSet(1, SetType.Warmup, reps = 10, weightKg = 20.0)
        val working = listOf(RecordedSet(2, reps = 8, weightKg = 60.0), RecordedSet(3, reps = 8, weightKg = 60.0),
            RecordedSet(4, reps = 10, weightKg = 55.0))
        val history = listOf(warmup) + working
        val targets = listOf(TemplateSetTarget(1, SetType.Warmup)) + (2..4).map { TemplateSetTarget(it) }
        val drafts = (2..4).map { ProgressionDraft(it, SetType.Normal, 9, 60.0 + it) }
        val ui = ExerciseInSessionUi(ExerciseInSession(exercise = exercise, order = 0, plannedSetTargets = targets),
            lastSessionSets = history, suggestedSets = history,
            progressionSuggestion = ProgressionRecommendation(ProgressionType.DOUBLE_PROGRESSION, drafts, "Add reps"))
        val normal = List(3) { SetType.Normal }

        val afterRemoval = ExerciseGuidance(ui, WeightUnit.KG, normal)
        assertEquals(working, (0..2).map { afterRemoval.row(it)?.previous })
        assertEquals(listOf(62.0, 63.0, 64.0), (0..2).map { afterRemoval.row(it)?.hint?.weightKg })
        assertEquals(drafts, (0..2).map { afterRemoval.draft(it) })
        // A blank check on the first working row logs its own recommendation, not the warm-up.
        assertEquals(62.0, resolveSetCompletion(SetInputState(), afterRemoval.row(0)?.hint, WeightUnit.KG,
            AdvancedTrackingMode.NONE)?.weightKg)

        val withWarmup = ExerciseGuidance(ui, WeightUnit.KG, listOf(SetType.Warmup) + normal)
        assertEquals(history, (0..3).map { withWarmup.row(it)?.previous })
        assertNull(withWarmup.draft(0))

        // Free workouts take their slots from last time's sets.
        val free = ExerciseGuidance(ui.copy(exercise = ui.exercise.copy(plannedSetTargets = emptyList()),
            progressionSuggestion = null), WeightUnit.KG, normal.take(2))
        assertEquals(working.take(2), (0..1).map { free.row(it)?.previous })
        // Added warm-ups take free warm-up slots first; extra ones never show working history.
        val addedWarmups = ExerciseGuidance(ui, WeightUnit.KG, normal + SetType.Warmup + SetType.Warmup)
        assertEquals(warmup, addedWarmups.row(3)?.previous)
        assertNull(addedWarmups.row(4)?.previous)
        assertNull(addedWarmups.row(4)?.hint)
    }

    @Test
    fun `deload drafts follow working slots after warm-up removal and an added set is never heavier`() {
        val history = listOf(RecordedSet(1, SetType.Warmup, reps = 10, weightKg = 20.0),
            RecordedSet(2, reps = 8, weightKg = 60.0), RecordedSet(3, reps = 8, weightKg = 70.0))
        val targets = listOf(TemplateSetTarget(1, SetType.Warmup), TemplateSetTarget(2), TemplateSetTarget(3))
        val drafts = listOf(ProgressionDraft(2, SetType.Normal, 8, 37.5), ProgressionDraft(3, SetType.Normal, 8, 40.0))
        val ui = ExerciseInSessionUi(ExerciseInSession(exercise = exercise, order = 0, plannedSetTargets = targets),
            lastSessionSets = history, suggestedSets = history, isDeload = true,
            progressionSuggestion = ProgressionRecommendation(ProgressionType.DOUBLE_PROGRESSION, drafts, "Deload",
                isDeload = true))
        val guidance = ExerciseGuidance(ui, WeightUnit.KG, List(3) { SetType.Normal })
        assertEquals(listOf(37.5, 40.0, 40.0), (0..2).map { guidance.row(it)?.hint?.weightKg })
        assertEquals(listOf(true, true, true), (0..2).map { guidance.row(it)?.recommendWeight })
        assertNull(guidance.row(2)?.previous)
    }

    @Test
    fun `apply fills only blank fields and leaves manual and completed entries untouched`() {
        val draft = ProgressionDraft(1, SetType.Normal, 8, 52.5)
        val manual = SetInputState(1, weight = "50", weightKg = 50.0)
        assertEquals(manual.copy(reps = "8"), manual.withProgressionDraft(draft, WeightUnit.KG))
        val manualReps = SetInputState(1, reps = "12")
        assertEquals(manualReps.copy(weight = 52.5.kgToDisplay(WeightUnit.KG), weightKg = 52.5),
            manualReps.withProgressionDraft(draft, WeightUnit.KG))
        val completed = SetInputState(1, completed = true)
        assertEquals(completed, completed.withProgressionDraft(draft, WeightUnit.KG))
    }

    @Test
    fun `deload reduces every eligible source once including a missing routine row and target fallback`() {
        val first = RecordedSet(1, reps = 9, weightKg = 45.0)
        val second = RecordedSet(2, reps = 10, weightKg = 40.0)
        val occurrence = ExerciseInSession(exercise = exercise, order = 0, targetWeightKg = 40.0,
            plannedSetTargets = (1..3).map { TemplateSetTarget(it, targetReps = 8) })
        val draft = ProgressionDraft(1, SetType.Normal, 10, 25.0)
        val ui = ExerciseInSessionUi(occurrence, lastSessionSets = listOf(first, second), suggestedSets = listOf(first),
            isDeload = true, progressionSuggestion = ProgressionRecommendation(ProgressionType.DOUBLE_PROGRESSION,
                listOf(draft), "Deload", isDeload = true))
        val guidance = ExerciseGuidance(ui, WeightUnit.KG, List(4) { SetType.Normal })
        val rows = (0..3).map { requireNotNull(guidance.row(it)) }
        // The added fourth set follows the reduced row above it rather than a heavier history set.
        assertEquals(listOf(25.0, 25.0, 25.0, 25.0), rows.map { it.hint?.weightKg })
        assertEquals(listOf(true, true, true, true), rows.map { it.recommendWeight })
        assertEquals(listOf(true, false, false, false), rows.map { it.recommendReps })
        assertEquals(40.0, rows[1].previous?.weightKg)
        assertEquals(25.0, resolveSetCompletion(SetInputState(), rows[1].hint, WeightUnit.KG, AdvancedTrackingMode.NONE)?.weightKg)
        assertEquals(false, ExerciseGuidance(ui, WeightUnit.KG, listOf(SetType.Warmup)).row(0)?.recommendWeight)
        val lighter = first.copy(reps = 16, weightKg = 12.5)
        val light = ExerciseGuidance(ui.copy(suggestedSets = listOf(lighter), progressionSuggestion = null), WeightUnit.KG,
            listOf(SetType.Normal))
        assertEquals(SetGuidance(first, lighter.copy(weightKg = 7.5), true, false), light.row(0))
    }

    @Test
    fun `tapping previous copies weight reps and effort without completing the row`() {
        val previous = RecordedSet(id = 1, reps = 12, weightKg = 50.0, rpe = 8.5)
        val row = SetInputState(setOrder = 2, setType = SetType.Failure, weight = "45", weightKg = 45.0)
        val copied = row.withPreviousValues(previous, exercise, AdvancedTrackingMode.RPE, WeightUnit.LBS)
        assertEquals(SetInputState(setOrder = 2, setType = SetType.Failure, weight = "110.23", weightKg = 50.0, reps = "12", rpe = "8.5"), copied)
        assertEquals("", row.withPreviousValues(previous.copy(rpe = null), exercise, AdvancedTrackingMode.RPE, WeightUnit.KG).rpe)

        val timed = exercise.copy(trackingType = ExerciseTrackingType.DURATION)
        val duration = SetInputState(setOrder = 1).withPreviousValues(
            RecordedSet(id = 1, reps = 1, weightKg = null, duration = 90.seconds), timed, AdvancedTrackingMode.NONE, WeightUnit.KG,
        )
        assertEquals("90", duration.durationSeconds)
        assertEquals("", duration.weight)
        assertEquals(false, duration.completed)
    }

    @Test
    fun `set number entry accepts a decimal comma once and keeps reps whole`() {
        assertEquals("72.5", numberFieldInput("72,5", allowDecimal = true))
        assertEquals("72.5", numberFieldInput("72.5", allowDecimal = true))
        assertEquals("", numberFieldInput("", allowDecimal = true))
        assertNull(numberFieldInput("72.5.", allowDecimal = true))
        assertNull(numberFieldInput("72,5,", allowDecimal = true))
        assertNull(numberFieldInput("7a", allowDecimal = true))
        assertEquals("8", numberFieldInput("8", allowDecimal = false))
        assertNull(numberFieldInput("8.", allowDecimal = false))
        assertNull(numberFieldInput("8,", allowDecimal = false))
    }
}
