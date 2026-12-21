package app.kinetic.workout.data.backup

import app.kinetic.workout.data.local.entity.AnalyticsCacheEntity
import app.kinetic.workout.data.local.entity.BodyweightEntryEntity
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
import app.kinetic.workout.data.measurement.BuiltInMeasurements
import app.kinetic.workout.data.mapper.toDomain
import app.kinetic.workout.domain.model.MuscleGroup
import app.kinetic.workout.domain.model.Equipment
import app.kinetic.workout.core.theme.GhosttyThemes
import app.kinetic.workout.domain.model.preferences.ThemePreferences
import app.kinetic.workout.domain.model.preferences.KineticPreferences
import app.kinetic.workout.domain.model.preferences.ThemeMode
import app.kinetic.workout.domain.model.preferences.TimerPreferences
import app.kinetic.workout.domain.model.preferences.WeightUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

class KineticBackupCodecTest {
    @Test
    fun `expanded muscle and equipment values preserve raw backup fields and decode into the catalog`() {
        val base = representativeBackup()
        val secondary = setOf(MuscleGroup.HIP_FLEXORS, MuscleGroup.TIBIALIS_ANTERIOR)
        val equipment = setOf(Equipment.WRIST_ROLLER, Equipment.BATTLE_ROPES, Equipment.BICYCLE, Equipment.JUMP_ROPE, Equipment.SLED)
        val updated = base.copy(exercises = base.exercises.map { it.copy(
            primaryMuscleGroup = MuscleGroup.ADDUCTORS.name,
            secondaryMuscleGroupsJson = Json.encodeToString(secondary.map { group -> group.name }),
            equipmentJson = Json.encodeToString(equipment.map { item -> item.name }),
        ) })
        val decoded = assertIs<KineticBackupDecodeResult.Success>(KineticBackupCodec.decode(KineticBackupCodec.encode(updated))).backup
        assertEquals(updated, decoded)
        val exercise = decoded.exercises.single().toDomain()
        assertEquals(MuscleGroup.ADDUCTORS, exercise.primaryMuscleGroup)
        assertEquals(secondary, exercise.secondaryMuscleGroups)
        assertEquals(equipment, exercise.equipment)
        assertEquals(base.recordedSets, decoded.recordedSets)
    }

    @Test
    fun `bodyweight snapshot backup requires canonical measurement definitions when check-ins exist`() {
        val base = representativeBackup().let { it.copy(recordedSets = it.recordedSets.map { set -> set.copy(weightKg = 100.0, bodyweightKg = 80.0) }) }
        val unseeded = base.copy(measurementDefinitions = emptyList(), measurementValues = emptyList())
        assertFalse(KineticBackupValidator.isValid(unseeded.copy(version = 4)))
        assertFailsWith<IllegalArgumentException> { KineticBackupCodec.encode(unseeded) }
        val seeded = unseeded.copy(measurementDefinitions = BuiltInMeasurements.definitions)
        val restored = assertIs<KineticBackupDecodeResult.Success>(KineticBackupCodec.decode(KineticBackupCodec.encode(seeded)))
        assertEquals(4, restored.backup.version)
        assertEquals(80.0, restored.backup.recordedSets.single().bodyweightKg)
    }

    @Test
    fun `bodyweight components use backup v4 and old exports omit the nullable extension`() {
        val base = representativeBackup()
        val legacy = KineticBackupCodec.encode(base)
        assertFalse(legacy.contains("bodyweightKg"))
        val snapshot = base.copy(recordedSets = base.recordedSets.map { it.copy(weightKg = 100.0, bodyweightKg = 80.0) })
        val encoded = KineticBackupCodec.encode(snapshot)
        assertTrue(encoded.contains("\"version\":4"))
        val restored = assertIs<KineticBackupDecodeResult.Success>(KineticBackupCodec.decode(encoded))
        assertEquals(snapshot.copy(version = 4), restored.backup)
        assertEquals(KineticBackupDecodeResult.Invalid, KineticBackupCodec.decode(encoded.replace("\"version\":4", "\"version\":3")))
        assertEquals(KineticBackupDecodeResult.Invalid, KineticBackupCodec.decode(encoded.replace("\"bodyweightKg\":80.0", "\"bodyweightKg\":101.0")))
    }

    @Test
    fun `superset groups use backup v5 and ungrouped exports omit the field`() {
        val base = representativeBackup()
        val legacy = KineticBackupCodec.encode(base)
        assertFalse(legacy.contains("supersetGroup"))
        val grouped = base.copy(
            templateExercises = base.templateExercises.map { it.copy(supersetGroup = 1) },
            sessionExercises = base.sessionExercises.map { it.copy(supersetGroup = 2) },
        )
        val encoded = KineticBackupCodec.encode(grouped)
        assertTrue(encoded.contains("\"version\":5"))
        val restored = assertIs<KineticBackupDecodeResult.Success>(KineticBackupCodec.decode(encoded))
        assertEquals(grouped.copy(version = 5), restored.backup)
        assertEquals(KineticBackupDecodeResult.Invalid, KineticBackupCodec.decode(encoded.replace("\"version\":5", "\"version\":4")))
        assertEquals(KineticBackupDecodeResult.Invalid, KineticBackupCodec.decode(encoded.replace("\"supersetGroup\":2", "\"supersetGroup\":0")))
        // Older backups without the field still restore as ungrouped.
        val old = assertIs<KineticBackupDecodeResult.Success>(KineticBackupCodec.decode(legacy)).backup
        assertTrue(old.templateExercises.all { it.supersetGroup == null } && old.sessionExercises.all { it.supersetGroup == null })
    }

    @Test
    fun `common validation rejects overflowing volume and preserves finite legacy set values exactly`() {
        val base = representativeBackup()
        val original = base.recordedSets.single()
        val overflow = base.copy(recordedSets = listOf(original.copy(weightKg = Double.MAX_VALUE, reps = 2)))
        assertFalse(KineticBackupValidator.isValid(overflow))
        val overflowingTotal = base.copy(recordedSets = listOf(
            original.copy(weightKg = Double.MAX_VALUE, reps = 1),
            original.copy(id = original.id + 1, setOrder = original.setOrder + 1, weightKg = Double.MAX_VALUE, reps = 1),
        ))
        assertFalse(KineticBackupValidator.isValid(overflowingTotal))
        for (load in listOf(null, 0.0, -20.0)) {
            val legacy = base.copy(recordedSets = listOf(original.copy(weightKg = load, reps = 0, rpe = 11.0, distanceMeters = -1.0)))
            val restored = assertIs<KineticBackupDecodeResult.Success>(KineticBackupCodec.decode(KineticBackupCodec.encode(legacy)))
            assertEquals(legacy, restored.backup)
        }
    }
    @Test fun `workout photo references use backup v3 and legacy v1 defaults remain empty`() {
        val original = representativeBackup()
        val photo = "check_in_photos/photo_front.jpg"
        val withPhotos = original.copy(workoutSessions = original.workoutSessions.map { it.copy(photoUris = photo) })
        val encoded = KineticBackupCodec.encode(withPhotos)
        assertTrue(encoded.contains("\"version\":3"))
        val decoded = assertIs<KineticBackupDecodeResult.Success>(KineticBackupCodec.decode(encoded))
        assertEquals(photo, decoded.backup.workoutSessions.first().photoUris)
        val periodicWithPhotos = withPhotos.copy(workoutPlans = withPhotos.workoutPlans.map {
            it.copy(deloadWeeksJson = "{\"mode\":\"periodic\",\"everyWeeks\":4}")
        })
        assertIs<KineticBackupDecodeResult.Success>(KineticBackupCodec.decode(KineticBackupCodec.encode(periodicWithPhotos)))
        assertEquals(KineticBackupDecodeResult.Invalid, KineticBackupCodec.decode(encoded.replace("\"version\":3", "\"version\":1")))
        assertEquals(KineticBackupDecodeResult.Invalid, KineticBackupCodec.decode(encoded.replace(photo, "../../private.jpg")))
        val legacy = KineticBackupCodec.encode(original)
        assertTrue(Json.parseToJsonElement(legacy).jsonObject["workoutSessions"]!!.jsonArray.all { "photoUris" !in it.jsonObject })
        assertTrue(assertIs<KineticBackupDecodeResult.Success>(KineticBackupCodec.decode(legacy)).backup.workoutSessions.all { it.photoUris.isEmpty() })
    }
    private val defaultsJson = Json { encodeDefaults = true }

    @Test
    fun `template order survives backup round trip`() {
        val base = representativeBackup()
        val order = listOf("template", "another-template")
        val preferences = KineticPreferences().let { it.copy(workout = it.workout.copy(templateOrder = order)) }
        val backup = base.copy(users = base.users.map { it.copy(preferencesJson = Json.encodeToString(preferences)) })

        val decoded = assertIs<KineticBackupDecodeResult.Success>(KineticBackupCodec.decode(KineticBackupCodec.encode(backup)))
        val restored = Json.decodeFromString<KineticPreferences>(decoded.backup.users.single().preferencesJson)
        assertEquals(order, restored.workout.templateOrder)
    }

    @Test
    fun `legacy backup with workout dates and reschedules restores the same up next workout`() {
        val base = representativeBackup()
        val legacy = """{"workout":{"selectedPlanId":"plan-a","planDayWeekdays":{"plan-a":[1,4]},
            "upNextPlanDayIndices":{"plan-a":1},"upNextDates":{"plan-a":"2026-08-20"},"planAdherenceEvents":[
            {"id":"reschedule:plan-a:1:2026-08-13","type":"RESCHEDULED_OCCURRENCE","date":"2026-08-20",
            "recordedAtEpochMillis":1,"planId":"plan-a","planDayIndex":1,"occurrenceId":"plan-a:1:2026-08-13",
            "occurrenceDate":"2026-08-13","targetDate":"2026-08-20"}]}}"""
        val backup = base.copy(users = base.users.map { it.copy(preferencesJson = legacy) })

        val decoded = assertIs<KineticBackupDecodeResult.Success>(KineticBackupCodec.decode(KineticBackupCodec.encode(backup)))
        val restored = decoded.backup.users.single().toDomain().preferences.workout

        assertEquals("plan-a", restored.selectedPlanId)
        assertEquals(mapOf("plan-a" to 1), restored.upNextPlanDayIndices)
        assertEquals("RESCHEDULED_OCCURRENCE", restored.planAdherenceEvents.single().type.name)
    }

    @Test
    fun `custom themes survive complete backup and invalid theme definitions are rejected`() {
        val theme = ThemePreferences(
            selectedTheme = "Midnight",
            customThemes = mapOf("Midnight" to GhosttyThemes.default.copy(background = "#000000").export()),
        )
        val preferences = KineticPreferences().let { it.copy(ui = it.ui.copy(theme = theme)) }
        val base = representativeBackup()
        val backup = base.copy(users = base.users.map { it.copy(preferencesJson = Json.encodeToString(preferences)) })
        val decoded = assertIs<KineticBackupDecodeResult.Success>(KineticBackupCodec.decode(KineticBackupCodec.encode(backup)))
        val restored = Json.decodeFromString<KineticPreferences>(decoded.backup.users.single().preferencesJson)
        assertEquals(theme, restored.ui.theme)
        val invalid = preferences.copy(ui = preferences.ui.copy(theme = theme.copy(customThemes = mapOf("Midnight" to "bad"))))
        assertFalse(KineticBackupValidator.isValid(base.copy(users = base.users.map {
            it.copy(preferencesJson = Json.encodeToString(invalid))
        })))
    }

    @Test
    fun `representative complete state round trips deterministically`() {
        val backup = representativeBackup()

        val encoded = KineticBackupCodec.encode(backup)
        val decoded = assertIs<KineticBackupDecodeResult.Success>(KineticBackupCodec.decode(encoded))

        assertEquals(backup, decoded.backup)
        assertEquals(encoded, KineticBackupCodec.encode(decoded.backup))
        assertEquals("active", decoded.backup.workoutSessions.single().sessionId)
        assertEquals("plan", decoded.backup.workoutSessions.single().planId)
        assertEquals(7L, decoded.backup.recordedSets.single().sessionExerciseId)
        assertEquals("alias", Json.decodeFromString<List<String>>(decoded.backup.exercises.single().aliasesJson).single())
        assertEquals("LBS", decoded.backup.exercises.single().weightUnitOverride)
        assertEquals(LocalDate(1990, 1, 2), decoded.backup.users.single().birthDate)
    }

    @Test
    fun `warmup suggestion preference has an enabled default and survives backup`() {
        assertTrue(KineticPreferences().workout.warmupSetSuggestions)
        val disabled = KineticPreferences().copy(
            workout = KineticPreferences().workout.copy(warmupSetSuggestions = false),
        )
        val backup = representativeBackup().copy(
            users = representativeBackup().users.map { user ->
                user.copy(preferencesJson = Json.encodeToString(disabled))
            },
        )

        val decoded = assertIs<KineticBackupDecodeResult.Success>(KineticBackupCodec.decode(KineticBackupCodec.encode(backup)))
        val restored = Json.decodeFromString<KineticPreferences>(decoded.backup.users.single().preferencesJson)

        assertFalse(restored.workout.warmupSetSuggestions)
    }

    @Test
    fun `legacy backup without warmup suggestion preference uses enabled default`() {
        val base = representativeBackup()
        val preferencesJson = defaultsJson.encodeToString(KineticPreferences())
        val encoded = KineticBackupCodec.encode(
            base.copy(
                users = base.users.map { user -> user.copy(preferencesJson = preferencesJson) },
            ),
        )
        val legacy = encoded.replace("\\\"warmupSetSuggestions\\\":true,", "")

        assertTrue(encoded != legacy)
        val decoded = assertIs<KineticBackupDecodeResult.Success>(KineticBackupCodec.decode(legacy))
        val restored = Json.decodeFromString<KineticPreferences>(decoded.backup.users.single().preferencesJson)

        assertTrue(restored.workout.warmupSetSuggestions)
    }

    @Test
    fun `timer alert preferences survive backup and legacy fields use safe defaults`() {
        val base = representativeBackup()
        val disabled = KineticPreferences().copy(
            timer = TimerPreferences(
                vibrateOnTimerComplete = false,
                playSoundOnTimerComplete = false,
            ),
        )
        val encoded = KineticBackupCodec.encode(
            base.copy(
                users = base.users.map { user -> user.copy(preferencesJson = Json.encodeToString(disabled)) },
            ),
        )
        val restored = Json.decodeFromString<KineticPreferences>(
            assertIs<KineticBackupDecodeResult.Success>(KineticBackupCodec.decode(encoded))
                .backup.users.single().preferencesJson,
        )
        assertFalse(restored.timer.vibrateOnTimerComplete)
        assertFalse(restored.timer.playSoundOnTimerComplete)

        val legacy = KineticBackupCodec.encode(base)
            .replace("\"vibrateOnTimerComplete\":true,", "")
            .replace("\"playSoundOnTimerComplete\":true,", "")
        val legacyRestored = Json.decodeFromString<KineticPreferences>(
            assertIs<KineticBackupDecodeResult.Success>(KineticBackupCodec.decode(legacy))
                .backup.users.single().preferencesJson,
        )
        assertTrue(legacyRestored.timer.vibrateOnTimerComplete)
        assertTrue(legacyRestored.timer.playSoundOnTimerComplete)
    }

    @Test
    fun `unsupported version and corrupt input are rejected`() {
        val valid = KineticBackupCodec.encode(representativeBackup())

        assertEquals(
            KineticBackupDecodeResult.UnsupportedVersion,
            KineticBackupCodec.decode(valid.replace("\"version\":1", "\"version\":99")),
        )
        assertEquals(KineticBackupDecodeResult.Invalid, KineticBackupCodec.decode("{not-json"))
        assertEquals(
            KineticBackupDecodeResult.Invalid,
            KineticBackupCodec.decode(valid.replace("\"sessionExerciseId\":7", "\"sessionExerciseId\":999")),
        )
    }

    @Test
    fun `backup without stomach status decodes as unspecified`() {
        val current = KineticBackupCodec.encode(representativeBackup())
        val previous = current.replace(",\"isEmptyStomach\":true", "")

        val decoded = assertIs<KineticBackupDecodeResult.Success>(KineticBackupCodec.decode(previous))

        assertEquals(null, decoded.backup.bodyweightEntries.single().isEmptyStomach)
    }

    @Test
    fun `legacy backup without exercise unit override inherits global`() {
        val current = KineticBackupCodec.encode(representativeBackup())
        val legacy = current.replace(",\"weightUnitOverride\":\"LBS\"", "")

        val decoded = assertIs<KineticBackupDecodeResult.Success>(KineticBackupCodec.decode(legacy))

        assertEquals(null, decoded.backup.exercises.single().weightUnitOverride)
    }

    @Test
    fun `legacy backup without exercise tracking type defaults to weighted`() {
        val current = KineticBackupCodec.encode(representativeBackup())
        val legacy = current.replace(",\"trackingType\":\"WEIGHT_REPS\"", "")

        val decoded = assertIs<KineticBackupDecodeResult.Success>(KineticBackupCodec.decode(legacy))

        assertEquals("WEIGHT_REPS", decoded.backup.exercises.single().trackingType)
    }

    @Test
    fun `duration exercise backup validates duration sets and rejects invalid ones`() {
        val base = representativeBackup()
        val durationExercise = base.exercises.single().copy(trackingType = "DURATION")
        val valid = base.copy(
            exercises = listOf(durationExercise),
            recordedSets = base.recordedSets.map {
                it.copy(reps = 1, weightKg = null, durationSeconds = 120)
            },
        )

        assertTrue(KineticBackupValidator.isValid(valid))
        assertFalse(
            KineticBackupValidator.isValid(
                valid.copy(recordedSets = valid.recordedSets.map { it.copy(durationSeconds = 0) }),
            ),
        )
    }

    @Test
    fun `legacy backup without session plan provenance remains valid`() {
        val current = KineticBackupCodec.encode(representativeBackup())
        val legacy = current.replace("\"version\":4,\"planId\":\"plan\"", "\"version\":4")

        val decoded = assertIs<KineticBackupDecodeResult.Success>(KineticBackupCodec.decode(legacy))

        assertEquals(null, decoded.backup.workoutSessions.single().planId)
    }

    @Test
    fun `legacy backup without measurement fields remains valid`() {
        val current = KineticBackupCodec.encode(representativeBackup())
        val legacy = current
            .replace(Regex(",\"measurementDefinitions\":\\[.*?],\"measurementCheckIns\""), ",\"measurementCheckIns\"")
            .replace(Regex(",\"measurementCheckIns\":\\[.*?],\"measurementValues\""), ",\"measurementValues\"")
            .replace(Regex(",\"measurementValues\":\\[.*?],\"workoutPlans\""), ",\"workoutPlans\"")

        val decoded = assertIs<KineticBackupDecodeResult.Success>(KineticBackupCodec.decode(legacy))

        assertTrue(decoded.backup.measurementDefinitions.isEmpty())
        assertTrue(decoded.backup.measurementCheckIns.isEmpty())
        assertTrue(decoded.backup.measurementValues.isEmpty())
    }

    @Test
    fun `legacy backup without plan duration uses the finite default`() {
        val current = KineticBackupCodec.encode(representativeBackup())
        val legacy = current.replace(",\"durationWeeks\":8", "")

        assertTrue(current != legacy)
        val decoded = assertIs<KineticBackupDecodeResult.Success>(KineticBackupCodec.decode(legacy))

        assertEquals(8, decoded.backup.workoutPlans.single().durationWeeks)
    }

    @Test
    fun `periodic plan backup round trips and rejects invalid schedule objects`() {
        val base = representativeBackup()
        val plan = base.workoutPlans.single().copy(
            durationWeeks = null,
            deloadWeeksJson = "{\"mode\":\"periodic\",\"everyWeeks\":4}",
        )
        val periodic = base.copy(workoutPlans = listOf(plan))
        val encoded = KineticBackupCodec.encode(periodic)
        assertTrue(encoded.contains("\"version\":2"))
        val decoded = assertIs<KineticBackupDecodeResult.Success>(KineticBackupCodec.decode(encoded))
        assertEquals(plan, decoded.backup.workoutPlans.single())
        assertEquals(2, decoded.backup.version)
        assertFalse(KineticBackupValidator.isValid(periodic))
        assertIs<KineticBackupDecodeResult.Invalid>(
            KineticBackupCodec.decode(encoded.replace("\"version\":2", "\"version\":1")),
        )
        assertIs<KineticBackupDecodeResult.Success>(KineticBackupCodec.decode(KineticBackupCodec.encode(base)))
        val invalid = periodic.copy(workoutPlans = listOf(plan.copy(
            deloadWeeksJson = "{\"mode\":\"periodic\",\"everyWeeks\":0}",
        )))
        assertFalse(KineticBackupValidator.isValid(invalid))
    }

    @Test
    fun `consolidated check-ins require and accept any supported parameter`() {
        val backup = representativeBackup().copy(measurementValues = emptyList())
        val checkIn = backup.measurementCheckIns.single()

        assertTrue(KineticBackupValidator.isValid(backup))
        assertTrue(
            KineticBackupValidator.isValid(
                backup.copy(
                    measurementCheckIns = listOf(checkIn.copy(notes = null, weightKg = 75.0, photoUris = "")),
                ),
            ),
        )
        assertTrue(
            KineticBackupValidator.isValid(
                backup.copy(
                    measurementCheckIns = listOf(
                        checkIn.copy(notes = null, weightKg = null, photoUris = "/files/progress.jpg"),
                    ),
                ),
            ),
        )
        assertFalse(
            KineticBackupValidator.isValid(
                backup.copy(
                    measurementCheckIns = listOf(checkIn.copy(notes = null, weightKg = null, photoUris = "")),
                ),
            ),
        )
    }

    @Test
    fun `duplicate natural keys and non finite values are rejected before restore`() {
        val backup = representativeBackup()
        val duplicateOrder = backup.templateExercises.single().copy(id = 99)

        assertFalse(
            KineticBackupValidator.isValid(
                backup.copy(templateExercises = backup.templateExercises + duplicateOrder),
            ),
        )
        assertFalse(
            KineticBackupValidator.isValid(
                backup.copy(bodyweightEntries = backup.bodyweightEntries.map { it.copy(weightKg = Double.NaN) }),
            ),
        )
        assertFalse(
            KineticBackupValidator.isValid(
                backup.copy(measurementValues = backup.measurementValues.map { it.copy(valueCm = Double.NaN) }),
            ),
        )
        assertFalse(
            KineticBackupValidator.isValid(
                backup.copy(exercises = backup.exercises.map { it.copy(weightUnitOverride = "OUNCES") }),
            ),
        )
        assertFalse(
            KineticBackupValidator.isValid(
                backup.copy(
                    measurementDefinitions = backup.measurementDefinitions.map {
                        if (it.id == "builtin-waist") it.copy(name = "Shadowed") else it
                    },
                ),
            ),
        )
        assertFalse(
            KineticBackupValidator.isValid(
                backup.copy(
                    measurementDefinitions = backup.measurementDefinitions.map {
                        if (it.id == "builtin-waist") it.copy(displayOrder = -1) else it
                    },
                ),
            ),
        )
        assertFalse(
            KineticBackupValidator.isValid(
                backup.copy(workoutPlans = backup.workoutPlans.map { it.copy(durationWeeks = 0) }),
            ),
        )
    }

    @Test
    fun `plan day referencing a deleted template exports as an empty day`() {
        val backup = representativeBackup()
        val withDeletedTemplate = backup.copy(planDays = backup.planDays + PlanDayEntity(7, "plan", 2, "Day B", "deleted-template"))
        assertFalse(KineticBackupValidator.isValid(withDeletedTemplate))

        val exported = withDeletedTemplate.withoutDeletedPlanDayTemplates()

        assertEquals(listOf("template", null), exported.planDays.map { it.templateId })
        assertEquals("Day B", exported.planDays.last().label)
        assertIs<KineticBackupDecodeResult.Success>(KineticBackupCodec.decode(KineticBackupCodec.encode(exported)))
    }

    @Test
    fun `duplicate normalized template and plan names are rejected before restore`() {
        val backup = representativeBackup()

        assertFalse(
            KineticBackupValidator.isValid(
                backup.copy(
                    workoutTemplates = backup.workoutTemplates +
                        backup.workoutTemplates.single().copy(id = "other-template", name = " push "),
                ),
            ),
        )
        assertFalse(
            KineticBackupValidator.isValid(
                backup.copy(
                    workoutPlans = backup.workoutPlans +
                        backup.workoutPlans.single().copy(id = "other-plan", name = " strength "),
                ),
            ),
        )
    }
}

@Suppress("LongMethod")
private fun representativeBackup(): KineticBackup {
    val now = Instant.parse("2026-08-10T10:00:00Z")
    val preferences = KineticPreferences().copy(
        ui = KineticPreferences().ui.copy(themeMode = ThemeMode.DARK),
        user = KineticPreferences().user.copy(weightUnit = WeightUnit.LBS),
    )
    return KineticBackup(
        users = listOf(
            UserEntity(
                id = "user",
                username = "local",
                displayName = "Ada",
                firstName = "Ada",
                lastName = null,
                bio = "Lifter",
                profilePhotoUrl = null,
                birthDate = LocalDate(1990, 1, 2),
                gender = null,
                experienceLevel = "INTERMEDIATE",
                bodyWeightKg = 70.0,
                heightCm = 170.0,
                preferencesJson = Json.encodeToString(preferences),
                createdAt = now,
                updatedAt = now,
                version = 3,
            ),
        ),
        exercises = listOf(
            ExerciseEntity(
                id = "exercise",
                name = "Press",
                aliasesJson = "[\"alias\"]",
                description = "Custom",
                primaryMuscleGroup = "CHEST",
                secondaryMuscleGroupsJson = "[\"TRICEPS\"]",
                equipmentJson = "[\"BARBELL\"]",
                mechanicsType = "COMPOUND",
                forceType = "PUSH",
                category = "STRENGTH",
                weightUnitOverride = "LBS",
                createdAt = now,
                updatedAt = now,
            ),
        ),
        workoutTemplates = listOf(WorkoutTemplateEntity("template", "Push", "Plan", 3600, "notes")),
        templateExercises = listOf(TemplateExerciseEntity(4, "template", "exercise", 0, 3, 5, 50.0, 120, "cue")),
        templateSetTargets = listOf(TemplateSetTargetEntity(5, "template", 0, 0, "Normal", 5)),
        bodyweightEntries = listOf(BodyweightEntryEntity("weight", now, 70.0, "morning", isEmptyStomach = true)),
        measurementDefinitions = BuiltInMeasurements.definitions,
        measurementCheckIns = listOf(MeasurementCheckInEntity("check-in", now, "morning")),
        measurementValues = listOf(MeasurementValueEntity("check-in", "builtin-waist", 80.0)),
        workoutPlans = listOf(WorkoutPlanEntity("plan", "Strength", "Four weeks", now, now, 2)),
        planDays = listOf(PlanDayEntity(6, "plan", 1, "Day A", "template")),
        workoutSessions = listOf(
            WorkoutSessionEntity(
                3,
                "active",
                "template",
                "Push",
                "Late log",
                null,
                now,
                null,
                "IN_PROGRESS",
                "session note",
                4,
                planId = "plan",
            ),
        ),
        sessionExercises = listOf(SessionExerciseEntity(7, "active", "exercise", 0, 3, 5, 50.0, 120, "session cue")),
        sessionPlannedSetTargets = listOf(SessionPlannedSetTargetEntity(8, 7, 0, "Normal", 5)),
        recordedSets = listOf(RecordedSetEntity(9, 7, 0, "Normal", 5, 50.0, null, 8.0, 120, null, "set note")),
        sessionSummaries = emptyList(),
        analyticsCache = listOf(AnalyticsCacheEntity("analytics-v8", "payload")),
    )
}
