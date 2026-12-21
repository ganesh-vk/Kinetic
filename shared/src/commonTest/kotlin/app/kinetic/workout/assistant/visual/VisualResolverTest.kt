package app.kinetic.workout.assistant.visual

import app.kinetic.workout.assistant.ChatItem
import app.kinetic.workout.assistant.ToolCall
import app.kinetic.workout.assistant.MemoryConversationFiles
import app.kinetic.workout.assistant.history.ConversationStore
import app.kinetic.workout.assistant.tools.AssistantTools
import app.kinetic.workout.domain.model.BodyweightEntry
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.ExerciseInTemplate
import app.kinetic.workout.domain.model.MuscleGroup
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.WorkoutPlan
import app.kinetic.workout.domain.model.WorkoutPlanDay
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.stats.PersonalRecordDimension
import app.kinetic.workout.domain.stats.RadarMuscle
import app.kinetic.workout.domain.usecase.BodyweightUseCases
import app.kinetic.workout.domain.usecase.ExerciseUseCases
import app.kinetic.workout.domain.usecase.PlanUseCases
import app.kinetic.workout.domain.usecase.SessionUseCases
import app.kinetic.workout.domain.usecase.TemplateUseCases
import app.kinetic.workout.domain.usecase.UserUseCases
import app.kinetic.workout.domain.usecase.bodyweight.DeleteBodyweightEntryUseCase
import app.kinetic.workout.domain.usecase.bodyweight.GetBodyweightHistoryUseCase
import app.kinetic.workout.domain.usecase.bodyweight.LogBodyweightEntryUseCase
import app.kinetic.workout.domain.usecase.exercise.CreateExerciseUseCase
import app.kinetic.workout.domain.usecase.exercise.GetAllExercisesUseCase
import app.kinetic.workout.domain.usecase.exercise.GetExerciseByIdUseCase
import app.kinetic.workout.domain.usecase.exercise.SearchExercisesUseCase
import app.kinetic.workout.domain.usecase.plan.CreatePlanUseCase
import app.kinetic.workout.domain.usecase.plan.DeletePlanUseCase
import app.kinetic.workout.domain.usecase.plan.GetAllPlansUseCase
import app.kinetic.workout.domain.usecase.plan.GetPlanByIdUseCase
import app.kinetic.workout.domain.usecase.plan.UpdatePlanUseCase
import app.kinetic.workout.domain.usecase.session.CompleteSessionUseCase
import app.kinetic.workout.domain.usecase.session.DeleteSessionUseCase
import app.kinetic.workout.domain.usecase.session.GetActiveSessionUseCase
import app.kinetic.workout.domain.usecase.session.GetHistoryUseCase
import app.kinetic.workout.domain.usecase.session.GetSessionByIdUseCase
import app.kinetic.workout.domain.usecase.session.LogSetUseCase
import app.kinetic.workout.domain.usecase.session.ObserveActiveSessionUseCase
import app.kinetic.workout.domain.usecase.session.StartSessionUseCase
import app.kinetic.workout.domain.usecase.session.UpdateExerciseNotesUseCase
import app.kinetic.workout.domain.usecase.session.UpdateSessionUseCase
import app.kinetic.workout.domain.usecase.template.CreateTemplateUseCase
import app.kinetic.workout.domain.usecase.template.DeleteTemplateUseCase
import app.kinetic.workout.domain.usecase.template.GetAllTemplatesUseCase
import app.kinetic.workout.domain.usecase.template.GetTemplateByIdUseCase
import app.kinetic.workout.domain.usecase.template.UpdateTemplateUseCase
import app.kinetic.workout.domain.usecase.user.GetUserUseCase
import app.kinetic.workout.domain.usecase.user.ObserveUserUseCase
import app.kinetic.workout.domain.usecase.user.SaveUserUseCase
import app.kinetic.workout.domain.usecase.user.UpdatePreferencesUseCase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone

class VisualResolverTest {
    private val bench = Exercise("bench", "Bench press", primaryMuscleGroup = MuscleGroup.CHEST, secondaryMuscleGroups = setOf(MuscleGroup.TRICEPS))
    private val template = WorkoutTemplate("t1", "Push", exercises = listOf(ExerciseInTemplate(bench, order = 1, targetSets = 3, targetReps = 10)))
    private val routine = WorkoutPlan("r1", "Strength", days = listOf(WorkoutPlanDay(1, "Monday", template), WorkoutPlanDay(2, "Rest")))
    private val history = listOf(
        session("a", "2026-04-01T10:00:00Z", 80.0),
        session("b", "2026-06-01T10:00:00Z", 100.0),
        session("c", "2026-06-10T10:00:00Z", 90.0),
    )

    private fun session(id: String, start: String, kg: Double) = WorkoutSession(
        sessionId = id,
        name = "Push",
        startedAt = Instant.parse(start),
        status = SessionStatus.COMPLETED,
        exercises = listOf(ExerciseInSession(exercise = bench, order = 1, sets = listOf(RecordedSet(1, reps = 5, weightKg = kg), RecordedSet(2, reps = 5, weightKg = kg)))),
    )

    private fun TestScope.tools(
        unit: WeightUnit = WeightUnit.KG,
        sessions: List<WorkoutSession> = history,
        weights: List<BodyweightEntry> = emptyList(),
    ): AssistantTools {
        val users = FakeUsers(unit)
        val exercises = FakeExercises(listOf(bench))
        val templates = FakeTemplates(listOf(template))
        val plans = FakePlans(listOf(routine))
        val bodyweight = FakeBodyweight(weights)
        val resolver = VisualResolver(
            user = UserUseCases(GetUserUseCase(users), ObserveUserUseCase(users), SaveUserUseCase(users), UpdatePreferencesUseCase(users)),
            exercises = ExerciseUseCases(
                GetAllExercisesUseCase(exercises), GetExerciseByIdUseCase(exercises), SearchExercisesUseCase(exercises), CreateExerciseUseCase(exercises),
            ),
            sessions = sessionUseCases(FakeSessions(sessions)),
            templates = TemplateUseCases(
                GetAllTemplatesUseCase(templates), GetTemplateByIdUseCase(templates), CreateTemplateUseCase(templates),
                UpdateTemplateUseCase(templates), DeleteTemplateUseCase(templates),
            ),
            plans = PlanUseCases(
                GetAllPlansUseCase(plans), GetPlanByIdUseCase(plans), CreatePlanUseCase(plans), UpdatePlanUseCase(plans), DeletePlanUseCase(plans),
            ),
            bodyweight = BodyweightUseCases(LogBodyweightEntryUseCase(bodyweight), GetBodyweightHistoryUseCase(bodyweight), DeleteBodyweightEntryUseCase(bodyweight)),
            clock = object : Clock {
                override fun now(): Instant = Instant.parse("2026-06-15T12:00:00Z")
            },
            zone = { TimeZone.UTC },
            dispatcher = StandardTestDispatcher(testScheduler),
        )
        return AssistantTools(listOf(resolver.tool()))
    }

    private fun sessionUseCases(sessions: FakeSessions) = SessionUseCases(
        StartSessionUseCase(sessions), LogSetUseCase(sessions), CompleteSessionUseCase(sessions), GetActiveSessionUseCase(sessions),
        GetSessionByIdUseCase(sessions), ObserveActiveSessionUseCase(sessions), GetHistoryUseCase(sessions), DeleteSessionUseCase(sessions),
        UpdateExerciseNotesUseCase(sessions), UpdateSessionUseCase(sessions),
    )

    private suspend fun AssistantTools.show(block: String): String =
        execute(ToolCall("c", SHOW_TOOL, """{"title":"T","blocks":[$block]}""")) { error("show never asks for approval") }

    private fun block(output: String): VisualBlock = assertNotNull(shownVisual(output), output).rows.single().single()

    @Test
    fun `exercise charts resolve stored values in the user's unit`() = runTest {
        val output = tools(WeightUnit.LBS).show("""{"type":"line","label":"Top set","metric":"top_weight","exercise_id":"bench","range":"1m"}""")

        val chart = assertIs<VisualBlock.Chart>(block(output))
        assertEquals(listOf(220.46, 198.42), chart.points.map { it.value })
        assertEquals("lb", chart.unit)
        assertEquals("1 Jun 2026", chart.points.first().detail)
        val modelText = ChatItem.ToolResult("c", SHOW_TOOL, output).modelOutput()
        assertTrue("\"first\":\"220.46 (1 Jun 2026)\"" in modelText && "\"min\":\"198.42" in modelText, modelText)
        assertTrue("rows" !in modelText)
    }

    @Test
    fun `workouts and volume fill whole weeks or months including empty ones`() = runTest {
        val weekly = assertIs<VisualBlock.Chart>(block(tools().show("""{"type":"bar","label":"W","metric":"workouts","range":"1m"}""")))
        assertEquals(listOf(0.0, 0.0, 0.0, 1.0, 1.0, 0.0), weekly.points.map { it.value })
        assertEquals("Week of 11 May 2026", weekly.points.first().detail)

        val monthly = assertIs<VisualBlock.Chart>(block(tools().show("""{"type":"bar","label":"V","metric":"volume","range":"all"}""")))
        assertEquals(listOf("Apr" to 800.0, "May" to 0.0, "Jun" to 1900.0), monthly.points.map { it.label to it.value })
    }

    @Test
    fun `missing data and unknown targets show nothing`() = runTest {
        val empty = tools(sessions = emptyList())
        listOf(
            """{"type":"line","label":"A","metric":"top_weight","exercise_id":"bench"}""" to "No data",
            """{"type":"line","label":"A","metric":"bodyweight"}""" to "No data",
            """{"type":"muscle_map"}""" to "No working sets",
            """{"type":"muscle_balance"}""" to "No working sets",
            """{"type":"records"}""" to "No records",
            """{"type":"template","template_id":"gone"}""" to "Unknown template_id gone",
            """{"type":"button","label":"Go","action":"start_template","template_id":"gone"}""" to "Unknown template_id gone",
            """{"type":"button","label":"Go","action":"open_routine","routine_id":"gone"}""" to "Unknown routine_id gone",
            """{"type":"line","label":"A","metric":"reps","exercise_id":"gone"}""" to "Unknown exercise_id gone",
        ).forEach { (block, message) ->
            val output = empty.show(block)
            assertTrue(output.startsWith("{\"error\"") && message in output, output)
            assertNull(shownVisual(output))
        }
    }

    @Test
    fun `kinetic pieces are filled from stored data`() = runTest {
        val tools = tools(weights = listOf(BodyweightEntry("w", Instant.parse("2026-06-02T08:00:00Z"), 80.5)))

        assertEquals(mapOf(MuscleGroup.TRICEPS to 1.5, MuscleGroup.CHEST to 3.0), assertIs<VisualBlock.Muscles>(block(tools.show("""{"type":"muscle_map","template_id":"t1"}"""))).sets)
        assertEquals(2.0, assertIs<VisualBlock.Muscles>(block(tools.show("""{"type":"muscle_map","session_id":"b"}"""))).sets[MuscleGroup.CHEST])
        assertEquals(6.0, assertIs<VisualBlock.Balance>(block(tools.show("""{"type":"muscle_balance"}"""))).sets[RadarMuscle.CHEST])
        assertEquals(setOf(1, 10), assertIs<VisualBlock.Calendar>(block(tools.show("""{"type":"calendar","month":"2026-06"}"""))).days)
        assertEquals(listOf(80.5), assertIs<VisualBlock.Chart>(block(tools.show("""{"type":"line","label":"B","metric":"bodyweight"}"""))).points.map { it.value })
        val records = assertIs<VisualBlock.Records>(block(tools.show("""{"type":"records","exercise_id":"bench"}"""))).records
        assertEquals(PersonalRecordDimension.entries, records.map { it.dimension })
        assertTrue(records.all { it.weightKg == 100.0 })
        assertEquals(VisualBlock.Template("t1", "Push", listOf(TemplateLine("Bench press", "3 × 10"))), block(tools.show("""{"type":"template","template_id":"t1"}""")))
        assertEquals(VisualBlock.Routine("r1", "Strength", listOf("Push")), block(tools.show("""{"type":"routine","routine_id":"r1"}""")))
    }

    @Test
    fun `calculators start from the user's settings`() = runTest {
        val plates = assertIs<VisualBlock.Plates>(block(tools(WeightUnit.LBS).show("""{"type":"plates","weight":225}""")))
        assertEquals(WeightUnit.LBS, plates.unit)
        assertEquals(20.0, plates.barKg)
        assertEquals(102.06, plates.weightKg, 0.01)
        assertEquals(5, assertIs<VisualBlock.OneRepMax>(block(tools().show("""{"type":"one_rep_max","weight":100}"""))).reps)
    }

    @Test
    fun `thinning keeps the ends and extremes`() {
        val points = List(500) { ChartPoint("$it", if (it == 123) 999.0 else if (it == 321) -1.0 else it.toDouble()) }
        val thinned = thinned(points, MAX_LINE_POINTS)

        assertTrue(thinned.size <= MAX_LINE_POINTS)
        assertTrue(thinned.map { it.label }.containsAll(listOf("0", "123", "321", "499")))
    }

    @Test
    fun `a snapshot survives saving and later data changes`() = runTest {
        val output = tools().show("""{"type":"line","label":"Top set","metric":"top_weight","exercise_id":"bench","range":"all"}""")
        val items = listOf(ChatItem.User("Hi"), ChatItem.Assistant("", listOf(ToolCall("c", SHOW_TOOL, "{}"))), ChatItem.ToolResult("c", SHOW_TOOL, output))
        val files = MemoryConversationFiles()
        val dispatcher = StandardTestDispatcher(testScheduler)
        val id = ConversationStore(files, dispatcher = dispatcher).save(null, items)

        val loaded = assertNotNull(ConversationStore(files, dispatcher = dispatcher).load(id)).items

        assertEquals(items, loaded)
        assertEquals(3, assertIs<VisualBlock.Chart>(block(assertIs<ChatItem.ToolResult>(loaded.last()).output)).points.size)
    }

    @Test
    fun `a visual with too much data is refused`() = runTest {
        val weights = List(200) { BodyweightEntry("$it", Instant.parse("2026-06-02T08:00:00Z"), 80.0 + it) }
        val chart = """{"type":"line","label":"${"B".repeat(MAX_LABEL_LENGTH)}","metric":"bodyweight"}"""

        val output = tools(weights = weights).show(List(MAX_BLOCKS) { chart }.joinToString())

        assertTrue("Too much data" in output, output.take(200))
    }

    @Test
    fun `unreadable snapshots are ignored`() {
        listOf("", "[]", "{\"shown\":true}", "{\"shown\":true}\n{\"title\":1", "{\"shown\":true}\n{\"title\":\"T\",\"rows\":[[{\"type\":\"future\"}]]}")
            .forEach { assertNull(shownVisual(it)) }
    }
}
