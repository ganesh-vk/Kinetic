package app.kinetic.workout.assistant

import app.kinetic.workout.application.PlannedWorkout
import app.kinetic.workout.domain.model.ExerciseInTemplate
import app.kinetic.workout.domain.model.MuscleGroup
import app.kinetic.workout.domain.model.WorkoutPlan
import app.kinetic.workout.domain.model.WorkoutPlanDay
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.model.preferences.WeightUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive

class AssistantRoutineToolsTest {
    private val push = template("push", "Push")
    private val pull = template("pull", "Pull")
    private val legs = template("legs", "Legs")
    private val arms = template("arms", "Arms")
    private val ppl = WorkoutPlan(
        id = "ppl",
        name = "PPL",
        description = "Three workouts",
        days = listOf(push, pull, legs).mapIndexed { index, template -> WorkoutPlanDay(index + 1, label = "L$index", template = template) },
        createdAt = EPOCH,
        updatedAt = EPOCH,
        version = 4,
        durationWeeks = 8,
        blockStartedOn = LocalDate(2026, 1, 1),
        deloadWeeks = setOf(4, 8),
    )
    private val library = AssistantLibrary().apply {
        templates.value = listOf(push, pull, legs, arms)
        plans.value = listOf(ppl)
        updateWorkoutPreferences { it.copy(selectedPlanId = "ppl") }
    }

    private fun template(id: String, name: String) = WorkoutTemplate(id, name, exercises = listOf(ExerciseInTemplate(BENCH, order = 1)))

    private fun JsonObject.error(): String = getValue("error").jsonPrimitive.content

    private fun stored(id: String = "ppl") = library.plans.value.single { it.id == id }

    @Test
    fun `create mixes existing and new templates and can become active`() = runTest {
        val result = library.call(
            "create_routine",
            """{"name":"Mix","workouts":[{"template_id":"push"},{"new_template":{"name":"Back","exercises":[{"exercise_id":"row","sets":4}]}}],
              "indefinite":true,"deload_every_weeks":6,"make_active":true}""",
        )

        val id = result.getValue("routine_id").jsonPrimitive.content
        val created = stored(id)
        val back = library.templates.value.single { it.name == "Back" }
        assertEquals(listOf("push", back.id), created.days.map { it.template?.id })
        assertEquals(listOf(1, 2), created.days.map { it.dayNumber })
        assertNull(created.durationWeeks)
        assertEquals(6, created.periodicDeloadEveryWeeks)
        assertEquals(id, library.preferences.selectedPlanId)
        val card = library.approvals.single()
        assertEquals("Create routine", card.title)
        val routine = requireNotNull(card.routine)
        assertEquals(listOf("Push", "Back"), routine.workouts.map { it.name })
        assertEquals(RoutinePreview(null, null, emptySet(), 6, becomesActive = true, workouts = routine.workouts), routine)
        assertEquals(ExercisePreview("Cable Row", "4 × 10", 90, extra = null), routine.workouts.last().exercises.single())
    }

    @Test
    fun `create previews every field of its workouts`() = runTest {
        val pounds = AssistantLibrary(WeightUnit.LBS)
        pounds.exercises.value += listOf(
            BENCH.copy(id = "fly", name = "Fly", primaryMuscleGroup = MuscleGroup.CHEST, secondaryMuscleGroups = setOf(MuscleGroup.SHOULDERS)),
            BENCH.copy(id = "press", name = "Press", primaryMuscleGroup = MuscleGroup.SHOULDERS),
        )
        pounds.call(
            "create_routine",
            """{"name":"New","description":"Block","weeks":12,"deload_weeks":[8,4],"workouts":[{"new_template":{"name":"Upper","description":"Heavy","exercises":[
              {"exercise_id":"fly","set_list":[{"type":"warmup","reps":12},{"reps":5},{"reps":5}],"weight":200,"rest_seconds":180,"notes":"Slow",
               "progression":{"type":"double","min_reps":5,"max_reps":8,"step":5}},
              {"exercise_id":"press","set_list":[{"type":"warmup"},{"reps":8},{"reps":6},{"reps":6,"type":"drop"}]},
              {"exercise_id":"plank","sets":1,"notes":"45 s"}]}}]}""",
        )

        val expected = WorkoutPreview(
            name = "Upper",
            description = "Heavy",
            muscleSets = mapOf(MuscleGroup.CHEST to 2, MuscleGroup.SHOULDERS to 3),
            heatScores = mapOf(MuscleGroup.CHEST to 2.0, MuscleGroup.SHOULDERS to 4.0),
            exercises = listOf(
                ExercisePreview("Fly", "2 × 5", 180, "1 × 12 warm-up · 200 lb · Progression 5–8 reps, then +5 lb · Slow"),
                ExercisePreview("Press", "3 sets", 90, "1 set warm-up, 1 × 8, 1 × 6, 1 × 6 drop"),
                ExercisePreview("Plank", "1 set", 90, "45 s"),
            ),
        )
        // Without another routine, the new one becomes active unasked.
        assertEquals(RoutinePreview("Block", 12, setOf(4, 8), null, becomesActive = true, workouts = listOf(expected)), pounds.approvals.single().routine)
    }

    @Test
    fun `a template edited after the create card stops the save`() = runTest {
        val bench = push.exercises.single()
        val edits = listOf(
            push.copy(exercises = listOf(bench.copy(restBetweenSets = 45.seconds))),
            push.copy(exercises = listOf(bench.copy(exercise = BENCH.copy(primaryMuscleGroup = MuscleGroup.CHEST)))),
        )
        for (edited in edits) {
            library.templates.value = listOf(push)
            val result = library.call("create_routine", """{"name":"B","workouts":[{"template_id":"push"}]}""") {
                library.templates.value = listOf(edited)
                true
            }

            assertTrue("nothing was saved" in result.error())
            assertEquals(listOf(ppl), library.plans.value)
        }
    }

    @Test
    fun `blank ids sent alongside a new template count as omitted`() = runTest {
        library.call("create_routine", """{"name":"Mix","workouts":[{"template_id":"","new_template":{"name":"Back","exercises":[{"exercise_id":"row"}]}}]}""")

        assertEquals("Back", library.plans.value.single { it.name == "Mix" }.days.single().template?.name)
    }

    @Test
    fun `create leaves the active routine alone unless asked`() = runTest {
        library.call("create_routine", """{"name":"B","workouts":[{"template_id":"push"}]}""")

        assertEquals("ppl", library.preferences.selectedPlanId)
        assertEquals(8, library.plans.value.last().durationWeeks)
        assertEquals(8 to false, library.approvals.single().routine?.let { it.weeks to it.becomesActive })
    }

    @Test
    fun `a failed create leaves no templates behind`() = runTest {
        library.failPlanCreation = true
        val before = library.templates.value

        val result = library.call(
            "create_routine",
            """{"name":"B","make_active":true,"workouts":[{"new_template":{"name":"New","exercises":[{"exercise_id":"row"}]}}]}""",
        )

        assertEquals("Could not create the routine (StorageError); nothing was saved.", result.error())
        assertEquals(before, library.templates.value)
        assertEquals("ppl", library.preferences.selectedPlanId)
    }

    @Test
    fun `invalid routines explain how to fix the call`() = runTest {
        suspend fun create(workouts: String, extra: String = "", name: String = "New") =
            library.call("create_routine", """{"name":"$name","workouts":[$workouts]$extra}""").error()
        val one = """{"template_id":"push"}"""
        val inline = """{"new_template":{"name":"Same","exercises":[{"exercise_id":"row"}]}}"""

        assertEquals("A routine named PPL already exists (id ppl); use another name.", create(one, name = "ppl"))
        assertEquals("A routine needs 1 to 7 workouts; this would make 8.", create(List(8) { one }.joinToString()))
        assertEquals("workouts 1: give template_id or new_template.", create("{}"))
        assertEquals("workouts 1: No template has id x; get ids from list_templates.", create("""{"template_id":"x"}"""))
        assertEquals("Two new templates are named Same; give each its own name.", create("$inline,$inline"))
        assertEquals("deload_weeks must be between 1 and 4.", create(one, ""","weeks":4,"deload_weeks":[5]"""))
        assertEquals(
            "deload_weeks needs a length in weeks; use deload_every_weeks for an indefinite routine.",
            create(one, ""","indefinite":true,"deload_weeks":[5]"""),
        )
        assertTrue(create("""{"template_id":"push","weekday":1}""").startsWith("workouts 1: Unknown argument weekday."))
        assertTrue(library.approvals.isEmpty())
    }

    @Test
    fun `renaming preserves everything else and uses the version check`() = runTest {
        library.call("update_routine", """{"routine_id":"ppl","name":"Push Pull Legs"}""")

        val updated = stored()
        assertEquals(ppl.copy(name = "Push Pull Legs", version = 5, updatedAt = updated.updatedAt), updated)
        assertEquals(listOf(ApprovalRow("Name", "Push Pull Legs", before = "PPL")), library.approvals.single().preview.single().rows)
    }

    @Test
    fun `workouts can be removed, reordered, replaced and added in one call`() = runTest {
        library.call(
            "update_routine",
            """{"routine_id":"ppl","remove":[2],"order":[3,1],"replace":[{"position":1,"template_id":"arms"}],"add":[{"template_id":"pull","after":0}]}""",
        )

        assertEquals(listOf("pull", "legs", "arms"), stored().days.map { it.template?.id })
        assertEquals(listOf(1, 2, 3), stored().days.map { it.dayNumber })
        assertEquals(
            listOf("Remove 2. Pull", "Order", "Add 1. Pull", "Workout 1"),
            library.approvals.single().preview.single().rows.map { it.label },
        )
    }

    @Test
    fun `progress follows its workouts through an edit`() = runTest {
        library.updateWorkoutPreferences {
            it.copy(
                lastCompletedPlanId = "ppl", lastCompletedPlanDayIndex = 0, upNextPlanDayIndices = mapOf("ppl" to 2, "other" to 1),
                pendingPlanId = "ppl", pendingPlanDayIndex = 2, pendingSessionId = "session",
            )
        }

        library.call("update_routine", """{"routine_id":"ppl","remove":[2],"order":[3,1]}""")

        assertEquals(1, library.preferences.lastCompletedPlanDayIndex)
        assertEquals(mapOf("ppl" to 0, "other" to 1), library.preferences.upNextPlanDayIndices)
        assertEquals(0, library.preferences.pendingPlanDayIndex)
        assertEquals(PlannedWorkout("ppl", 0), library.progression.peek("session"))
    }

    @Test
    fun `a shorter length drops later deloads and says so`() = runTest {
        library.call("update_routine", """{"routine_id":"ppl","weeks":6}""")

        assertEquals(6 to setOf(4), stored().durationWeeks to stored().deloadWeeks)
        assertEquals(
            listOf(ApprovalRow("Length", "6 weeks", before = "8 weeks"), ApprovalRow("Deloads", "Week 4", before = "Week 4, 8")),
            library.approvals.single().preview.single().rows,
        )
    }

    @Test
    fun `a routine edited after the card is left alone`() = runTest {
        val edited = ppl.copy(name = "Elsewhere", version = 5)
        for (call in listOf("update_routine" to """{"routine_id":"ppl","weeks":6}""", "delete_routine" to """{"routine_id":"ppl"}""")) {
            library.plans.value = listOf(ppl)
            val result = library.call(call.first, call.second) { library.plans.value = listOf(edited); true }
            assertTrue("nothing was saved" in result.error())
            assertEquals(listOf(edited), library.plans.value)
        }
    }

    @Test
    fun `switching the active routine skips archived ones`() = runTest {
        library.plans.value += listOf(ppl.copy(id = "b", name = "B"), ppl.copy(id = "old", name = "Old", archivedAt = EPOCH))

        assertEquals("Old is archived and can't be active; pick another routine.", library.call("set_active_routine", """{"routine_id":"old"}""").error())
        assertEquals("PPL is already the active routine.", library.call("set_active_routine", """{"routine_id":"ppl"}""").error())
        library.call("set_active_routine", """{"routine_id":"b"}""")

        assertEquals("b", library.preferences.selectedPlanId)
    }

    @Test
    fun `deleting the active routine names its successor and keeps templates`() = runTest {
        library.plans.value += ppl.copy(id = "b", name = "B", createdAt = EPOCH + 1.days)
        library.updateWorkoutPreferences {
            it.copy(upNextPlanDayIndices = mapOf("ppl" to 1), lastCompletedPlanId = "ppl", lastCompletedPlanDayIndex = 0)
        }

        library.call("delete_routine", """{"routine_id":"ppl"}""")

        val card = library.approvals.single()
        assertEquals(ApprovalKind.Destructive, card.kind)
        assertEquals(ApprovalRow("B becomes active"), card.preview.single().rows.first())
        assertEquals(listOf("b"), library.plans.value.map { it.id })
        assertEquals("b", library.preferences.selectedPlanId)
        assertTrue(library.preferences.upNextPlanDayIndices.isEmpty())
        assertNull(library.preferences.lastCompletedPlanDayIndex)
        assertEquals(4, library.templates.value.size)
    }
}
