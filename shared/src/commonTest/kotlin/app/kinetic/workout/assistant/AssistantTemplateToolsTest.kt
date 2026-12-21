package app.kinetic.workout.assistant

import app.kinetic.workout.domain.model.ExerciseInTemplate
import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.ProgressionType
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.TemplateSetTarget
import app.kinetic.workout.domain.model.WorkoutPlan
import app.kinetic.workout.domain.model.WorkoutPlanDay
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.model.preferences.WeightUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class AssistantTemplateToolsTest {
    private val library = AssistantLibrary()

    /** Bench twice, so exercises can only be told apart by position. */
    private val push = WorkoutTemplate(
        id = "push",
        name = "Push",
        description = "Chest",
        notes = "Keep",
        estimatedDuration = 50.minutes,
        exercises = listOf(
            ExerciseInTemplate(BENCH, order = 1, targetSets = 2, targetReps = 8, targetWeightKg = 80.0, restBetweenSets = 120.seconds, notes = "Pause"),
            ExerciseInTemplate(ROW, order = 2, targetReps = 12),
            ExerciseInTemplate(BENCH, order = 3, targetReps = 15, targetWeightKg = 50.0),
        ),
    )

    private fun JsonObject.error(): String = getValue("error").jsonPrimitive.content

    private fun stored(id: String = "push") = library.templates.value.single { it.id == id }

    @Test
    fun `create saves every editor field in the user's unit`() = runTest {
        val pounds = AssistantLibrary(WeightUnit.LBS)
        val result = pounds.call(
            "create_template",
            """{"name":"Upper","description":"Heavy","exercises":[
              {"exercise_id":"bench","set_list":[{"type":"warmup","reps":12},{"reps":5},{"reps":5},{"type":"failure"}],"weight":200,
               "rest_seconds":180,"notes":"Slow","progression":{"type":"double","min_reps":5,"max_reps":8,"step":5}},
              {"exercise_id":"row"},{"exercise_id":"plank","sets":2}]}""",
        )

        val template = pounds.templates.value.single()
        assertEquals(template.id, result.getValue("template_id").jsonPrimitive.content)
        val (bench, row, plank) = template.exercises
        assertEquals(listOf(SetType.Warmup, SetType.Normal, SetType.Normal, SetType.Failure), bench.setTargets.map { it.setType })
        assertEquals(listOf(12, 5, 5, null), bench.setTargets.map { it.targetReps })
        assertEquals(4, bench.targetSets)
        assertEquals(200 / 2.20462, bench.targetWeightKg)
        assertEquals(180.seconds, bench.restBetweenSets)
        assertEquals("Slow", bench.notes)
        assertEquals(ProgressionType.DOUBLE_PROGRESSION, bench.progressionType)
        assertEquals(5 / 2.20462, bench.progressionIncrementKg)
        assertEquals(listOf(3, 10, 90), listOf(row.targetSets, row.targetReps, row.restBetweenSets.inWholeSeconds.toInt()))
        assertEquals(listOf<Int?>(null, null), plank.setTargets.map { it.targetReps })

        val card = pounds.approvals.single()
        assertEquals("Create template" to "Upper", card.title to card.summary)
        assertEquals(ApprovalKind.Normal, card.kind)
        val rows = card.preview.single().rows
        assertEquals(listOf("Description", "1. Bench Press", "2. Cable Row", "3. Plank"), rows.map { it.label })
        assertEquals(
            "1 × 12 warm-up, 2 × 5, 1 set to failure · 200 lb · Rest 180 s · Progression 5–8 reps, then +5 lb · Notes Slow",
            rows[1].detail,
        )
    }

    @Test
    fun `invalid templates explain how to fix the call and never ask for approval`() = runTest {
        library.templates.value = listOf(push)
        suspend fun create(exercise: String, name: String = "New") =
            library.call("create_template", """{"name":"$name","exercises":[$exercise]}""").error()

        assertEquals("A template named Push already exists (id push); use another name.", create("""{"exercise_id":"bench"}""", " push "))
        assertEquals("exercises needs at least one exercise.", create(""))
        assertEquals("exercises 1: No exercise has id nope; get ids from search_exercises.", create("""{"exercise_id":"nope"}"""))
        assertEquals("exercises 1: sets must be between 1 and 10.", create("""{"exercise_id":"bench","sets":11}"""))
        assertEquals("exercises 1: Push Up has no added weight; omit weight.", create("""{"exercise_id":"push-up","weight":10}"""))
        assertEquals("exercises 1: Plank is timed; omit reps and put the target time in notes.", create("""{"exercise_id":"plank","reps":10}"""))
        assertEquals("exercises 1: Use either set_list or sets and reps.", create("""{"exercise_id":"bench","sets":3,"set_list":[{"reps":5}]}"""))
        assertEquals(
            "exercises 1: progression: double needs min_reps, max_reps (not below min_reps) and a step above 0.",
            create("""{"exercise_id":"bench","progression":{"type":"double","min_reps":8}}"""),
        )
        assertTrue(create("""{"exercise_id":"bench","weekday":"monday"}""").startsWith("exercises 1: Unknown argument weekday. Use: exercise_id, sets"))
        assertEquals("A template can have at most 20 exercises.", create(List(21) { """{"exercise_id":"bench"}""" }.joinToString()))
        assertTrue(library.approvals.isEmpty())
        assertEquals(listOf(push), library.templates.value)
    }

    @Test
    fun `null optional arguments count as omitted`() = runTest {
        library.call("create_template", """{"name":"A","description":null,"exercises":[{"exercise_id":"bench","sets":null,"weight":null,"progression":null}]}""")

        assertEquals(3, library.templates.value.single().exercises.single().targetSets)
    }

    @Test
    fun `get_template returns positions and the fields update accepts`() = runTest {
        library.templates.value = listOf(push)

        val exercises = library.call("get_template", """{"template_id":"push"}""").getValue("exercises").jsonArray.map { it.jsonObject }

        assertEquals(listOf("1", "2", "3"), exercises.map { it.getValue("position").jsonPrimitive.content })
        assertEquals("80.0", exercises[0].getValue("weight").jsonPrimitive.content)
        assertEquals("120", exercises[0].getValue("rest_seconds").jsonPrimitive.content)
        assertTrue(library.approvals.isEmpty())
    }

    @Test
    fun `changing one field of one occurrence preserves everything else`() = runTest {
        library.templates.value = listOf(push)

        library.call("update_template", """{"template_id":"push","change":[{"position":3,"reps":20}]}""")

        val last = push.exercises[2]
        val expected = last.copy(targetReps = 20, setTargets = List(3) { TemplateSetTarget(it + 1, targetReps = 20) })
        assertEquals(push.copy(exercises = push.exercises.take(2) + expected), stored())
        assertEquals(listOf(ApprovalRow("Bench Press: sets", "3 × 20", before = "3 × 15")), library.approvals.single().preview.single().rows)
    }

    @Test
    fun `sets keep their types and reps skip warm-ups`() = runTest {
        val targets = listOf(TemplateSetTarget(1, SetType.Warmup, 12), TemplateSetTarget(2, SetType.Drop, 8))
        library.templates.value = listOf(push.copy(exercises = listOf(push.exercises[0].copy(setTargets = targets))))

        library.call("update_template", """{"template_id":"push","change":[{"position":1,"sets":3,"reps":6}]}""")

        assertEquals(
            listOf(TemplateSetTarget(1, SetType.Warmup, 12), TemplateSetTarget(2, SetType.Drop, 6), TemplateSetTarget(3, SetType.Normal, 6)),
            stored().exercises.single().setTargets,
        )
    }

    @Test
    fun `one call can rename, remove, reorder and add using the original positions`() = runTest {
        library.templates.value = listOf(push)

        library.call(
            "update_template",
            """{"template_id":"push","name":"Push A","change":[{"position":3,"clear":["weight"]}],"remove":[2],"order":[3,1],
              "add":[{"exercise_id":"push-up","after":3},{"exercise_id":"plank"}]}""",
        )

        val updated = stored()
        assertEquals("Push A", updated.name)
        assertEquals(listOf("bench", "push-up", "bench", "plank"), updated.exercises.map { it.exercise.id })
        assertEquals(listOf(1, 2, 3, 4), updated.exercises.map { it.order })
        assertEquals(listOf(null, null, 80.0, null), updated.exercises.map { it.targetWeightKg })
        assertEquals("Pause", updated.exercises[2].notes)
        assertEquals(listOf("Chest", "Keep", 50.minutes), listOf(updated.description, updated.notes, updated.estimatedDuration))
        val labels = library.approvals.single().preview.single().rows.map { it.label }
        assertEquals(
            listOf("Name", "Remove 2. Cable Row", "Order", "Bench Press: weight", "Add 2. Push Up", "Add 4. Plank"),
            labels,
        )
    }

    @Test
    fun `swapping clears the weight and what the new exercise cannot have`() = runTest {
        library.templates.value = listOf(push)
        library.call("update_template", """{"template_id":"push","change":[{"position":1,"progression":{"type":"percentage","percent":2.5,"step":2.5}}]}""")
        library.call("update_template", """{"template_id":"push","change":[{"position":1,"exercise_id":"push-up"}]}""")

        val swapped = stored().exercises.first()
        assertEquals("push-up", swapped.exercise.id)
        assertNull(swapped.targetWeightKg)
        assertEquals(ProgressionType.NONE, swapped.progressionType)
        assertEquals(listOf(2, 8, "Pause"), listOf(swapped.targetSets, swapped.targetReps, swapped.notes))
    }

    @Test
    fun `invalid edits explain how to fix the call`() = runTest {
        library.templates.value = listOf(push, push.copy(id = "other", name = "Pull"))
        suspend fun update(fields: String) = library.call("update_template", """{"template_id":"push",$fields}""").error()

        assertEquals("change 1: position must be between 1 and 3.", update(""""change":[{"position":4,"reps":5}]"""))
        assertEquals("order must list every remaining position once: 1, 3.", update(""""remove":[2],"order":[1,2,3]"""))
        assertEquals("add 1: after must be 0 or a remaining position: 1, 3.", update(""""remove":[2],"add":[{"exercise_id":"row","after":2}]"""))
        assertEquals("A template needs at least one exercise; use delete_template to delete it.", update(""""remove":[1,2,3]"""))
        assertEquals("A template named Pull already exists (id other); use another name.", update(""""name":"pull""""))
        assertEquals("This changes nothing; pass the fields to change.", update(""""name":"Push""""))
        assertTrue(library.approvals.isEmpty())
        assertEquals(push, stored())
    }

    @Test
    fun `declining writes nothing`() = runTest {
        library.templates.value = listOf(push)

        val edit = library.call("update_template", """{"template_id":"push","name":"X"}""") { false }
        val delete = library.call("delete_template", """{"template_id":"push"}""") { false }

        assertEquals("The user declined: Edit template: Push. Nothing was changed.", edit.error())
        assertEquals("The user declined: Delete template: Push. Nothing was changed.", delete.error())
        assertEquals(listOf(push), library.templates.value)
    }

    @Test
    fun `an item that changed or vanished after the card is left alone`() = runTest {
        val edited = push.copy(description = "Edited elsewhere")
        for (call in listOf("update_template" to """{"template_id":"push","name":"X"}""", "delete_template" to """{"template_id":"push"}""")) {
            library.templates.value = listOf(push)
            val changed = library.call(call.first, call.second) { library.templates.value = listOf(edited); true }
            assertTrue("changed after the card was shown; nothing was saved" in changed.error())
            assertEquals(listOf(edited), library.templates.value)

            library.templates.value = listOf(push)
            val vanished = library.call(call.first, call.second) { library.templates.value = emptyList(); true }
            assertTrue("nothing was saved" in vanished.error())
            assertTrue(library.templates.value.isEmpty())
        }
    }

    @Test
    fun `clearing app data drops an approved write`() = runTest {
        val result = library.call("create_template", """{"name":"A","exercises":[{"exercise_id":"bench"}]}""") {
            library.coordinator.withClear { }
            true
        }

        assertEquals("App data was cleared; nothing was saved.", result.error())
        assertTrue(library.templates.value.isEmpty())
    }

    @Test
    fun `deleting states which routines lose the workout and that history stays`() = runTest {
        library.templates.value = listOf(push)
        library.plans.value = listOf(
            WorkoutPlan("ppl", "PPL", days = listOf(WorkoutPlanDay(1, template = push)), createdAt = EPOCH, updatedAt = EPOCH),
            WorkoutPlan("other", "Other", createdAt = EPOCH, updatedAt = EPOCH),
        )

        library.call("delete_template", """{"template_id":"push"}""")

        val card = library.approvals.single()
        assertEquals(ApprovalKind.Destructive, card.kind)
        assertEquals("Delete template" to "Push", card.title to card.summary)
        assertEquals(
            listOf(ApprovalRow("Leaves an empty slot in", "PPL"), ApprovalRow("Workout history is kept"), ApprovalRow("This can't be undone")),
            card.preview.single().rows,
        )
        assertTrue(library.templates.value.isEmpty())
        assertNull(library.plans.value.first().days.single().template)
    }

    @Test
    fun `a routine that started using the template after the card stops the delete`() = runTest {
        library.templates.value = listOf(push)

        library.call("delete_template", """{"template_id":"push"}""") {
            library.plans.value = listOf(WorkoutPlan("ppl", "PPL", days = listOf(WorkoutPlanDay(1, template = push))))
            true
        }

        assertEquals(listOf(push), library.templates.value)
    }

    @Test
    fun `each delete call gets its own card and answer`() = runTest {
        library.templates.value = listOf(push, push.copy(id = "pull", name = "Pull"))

        library.call("delete_template", """{"template_id":"push"}""") { false }
        library.call("delete_template", """{"template_id":"pull"}""") { true }

        assertEquals(listOf("Push", "Pull"), library.approvals.map { it.summary })
        assertEquals(listOf("push"), library.templates.value.map { it.id })
        assertTrue(library.call("delete_template", """{"template_id":["push"]}""").error().isNotEmpty())
    }

    @Test
    fun `create_exercise refuses an existing match and saves a new one`() = runTest {
        assertEquals(
            "Bench Press already exists (id bench); use it instead.",
            library.call("create_exercise", """{"name":"bench press (Barbell)"}""").error(),
        )
        assertTrue(library.call("create_exercise", """{"name":"X","primary_muscle":"arms"}""").error().startsWith("primary_muscle must be one of: chest, back"))
        assertTrue(library.approvals.isEmpty())

        val id = library.call(
            "create_exercise",
            """{"name":"Copenhagen Hold","primary_muscle":"adductors","equipment":["bodyweight"],"timed":true,"rest_seconds":45}""",
        ).getValue("exercise_id").jsonPrimitive.content

        val created = library.exercises.value.single { it.id == id }
        assertEquals(ExerciseTrackingType.DURATION, created.trackingType)
        assertEquals(45, created.defaultRestSeconds)
        assertEquals("Create exercise", library.approvals.single().title)
    }

    @Test
    fun `no other delete tool exists and no schema mentions weekdays`() {
        val names = library.tools.specs.map { it.name }
        assertEquals(listOf("delete_template", "delete_routine"), names.filter { "delete" in it })
        assertFalse(library.tools.specs.any { spec -> "${spec.description}${spec.parameters}".contains(Regex("weekday|monday|\\bplan\\b", RegexOption.IGNORE_CASE)) })
    }
}
