package app.kinetic.workout.data.importer

import app.kinetic.workout.domain.model.SetType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.datetime.TimeZone

class HevyCsvParserTest {
    private val parser = HevyCsvParser()
    private val utc = TimeZone.UTC

    @Test
    fun parses_workouts_exercises_and_sets() {
        val result = parser.parse(
            csv = HEADER + """
                |"Lower","13 Jul 2026, 20:52","13 Jul 2026, 21:58","Hard session","Front Squat",,"Rack, low","0","warmup",60,5,,,6
                |"Lower","13 Jul 2026, 20:52","13 Jul 2026, 21:58","Hard session","Front Squat",,"Rack, low","1","normal",92.5,5,,,9.5
                |"Lower","13 Jul 2026, 20:52","13 Jul 2026, 21:58","Hard session","Run",,"",0,"normal",,,1.25,300,
            """.trimMargin(),
            timeZone = utc,
        )

        assertEquals(1, result.workouts.size)
        assertEquals(2, result.exerciseCount)
        assertEquals(3, result.setCount)
        assertEquals("Hard session", result.workouts.single().description)
        assertEquals("Rack, low", result.workouts.single().exercises.first().notes)
        assertIs<SetType.Warmup>(result.workouts.single().exercises.first().sets.first().setType)
        assertEquals(1_250.0, result.workouts.single().exercises.last().sets.single().distanceMeters)
        assertEquals(1, result.workouts.single().exercises.last().sets.single().reps)
    }

    @Test
    fun supports_bom_crlf_escaped_quotes_and_multiline_notes() {
        val csv = "\uFEFF$HEADER\r\n" +
            "\"Upper\",\"1 Jun 2026, 08:05\",\"1 Jun 2026, 09:05\",\"\",\"Bench Press (Barbell)\",,\"Felt \"\"great\"\"\nsecond line\",0,normal,70,5,,,9"

        val result = parser.parse(csv, utc)

        assertEquals("Felt \"great\"\nsecond line", result.workouts.single().exercises.single().notes)
    }

    @Test
    fun preserves_repeated_non_contiguous_exercise_blocks() {
        val result = parser.parse(
            HEADER + """
                |"Upper","1 Jun 2026, 08:05","1 Jun 2026, 09:05","","Curl",,"",0,normal,20,10,,,
                |"Upper","1 Jun 2026, 08:05","1 Jun 2026, 09:05","","Pushdown",,"",0,normal,20,10,,,
                |"Upper","1 Jun 2026, 08:05","1 Jun 2026, 09:05","","Curl",,"",0,normal,20,8,,,
            """.trimMargin(),
            utc,
        )

        assertEquals(listOf("Curl", "Pushdown", "Curl"), result.workouts.single().exercises.map { it.name })
    }

    @Test
    fun skips_uncompleted_rows_and_keeps_superset_ids() {
        val result = parser.parse(
            HEADER + """
                |"Upper","1 Jun 2026, 08:05","1 Jun 2026, 09:05","","Curl","group-1","",0,failure,,0,,,
                |"Upper","1 Jun 2026, 08:05","1 Jun 2026, 09:05","","Curl","group-1","",1,normal,20,8,,,
            """.trimMargin(),
            utc,
        )

        assertEquals(1, result.skippedRows)
        assertEquals(1, result.setCount)
        assertTrue(result.warnings.none { "Superset" in it })
        assertEquals("group-1", result.workouts.single().exercises.single().supersetId)
    }

    @Test
    fun parses_positive_duration_as_a_single_internal_repetition() {
        val result = parser.parse(
            HEADER + """
                |"Cardio","1 Jun 2026, 08:05","1 Jun 2026, 09:05","","Treadmill Walk",,"",0,normal,,99,,45,
            """.trimMargin(),
            utc,
        )

        val set = result.workouts.single().exercises.single().sets.single()
        assertEquals(1, set.reps)
        assertEquals(null, set.weightKg)
        assertEquals(45.seconds, set.duration)
    }

    @Test
    fun converts_imperial_hevy_measurements_to_canonical_metric_values() {
        val result = parser.parse(
            csv =
                "\"title\",\"start_time\",\"end_time\",\"exercise_title\",\"set_index\",\"set_type\"," +
                    "\"weight_lbs\",\"reps\",\"distance_miles\"\n" +
                    "\"Conditioning\",\"1 Jun 2026, 08:05\",\"1 Jun 2026, 09:05\",\"Sled Push\",0,normal,220,1,1.5",
            timeZone = utc,
        )

        val set = result.workouts.single().exercises.single().sets.single()
        assertEquals(99.7903214, requireNotNull(set.weightKg), absoluteTolerance = 0.000_000_1)
        assertEquals(2_414.016, requireNotNull(set.distanceMeters), absoluteTolerance = 0.000_001)
    }

    @Test
    fun rejects_non_hevy_csv() {
        val error = assertFailsWith<IllegalArgumentException> {
            parser.parse("name,value\nfoo,bar", utc)
        }

        assertTrue(error.message.orEmpty().contains("Hevy CSV"))
    }

    @Test
    fun notes_do_not_split_sets_and_notes_on_skipped_sets_are_retained() {
        val result = parser.parse(HEADER + """
            |"Upper","1 Jun 2026, 08:05","1 Jun 2026, 09:05","","Curl",,"First",0,normal,20,10,,,
            |"Upper","1 Jun 2026, 08:05","1 Jun 2026, 09:05","","Curl",,"",1,normal,20,8,,,
            |"Upper","1 Jun 2026, 08:05","1 Jun 2026, 09:05","","Curl",,"Last",2,normal,,0,,,
        """.trimMargin(), utc)
        val exercise = result.workouts.single().exercises.single()
        assertEquals("First\nLast", exercise.notes)
        assertEquals(listOf(1, 2), exercise.sets.map { it.id })
        assertEquals(1, result.skippedRows)
    }

    @Test
    fun repeated_adjacent_exercises_are_separate_when_set_index_restarts() {
        val result = parser.parse(HEADER + """
            |"Upper","1 Jun 2026, 08:05","1 Jun 2026, 09:05","","Curl",,"First",0,normal,20,10,,,
            |"Upper","1 Jun 2026, 08:05","1 Jun 2026, 09:05","","Curl",,"First",1,normal,20,8,,,
            |"Upper","1 Jun 2026, 08:05","1 Jun 2026, 09:05","","Curl",,"Second",0,normal,20,6,,,
        """.trimMargin(), utc)
        assertEquals(listOf(2, 1), result.workouts.single().exercises.map { it.sets.size })
        assertEquals(listOf("First", "Second"), result.workouts.single().exercises.map { it.notes })
    }

    @Test
    fun explicit_exercise_index_overrides_note_changes_and_normalizes_one_based_sets() {
        val header = HEADER.trimEnd() + ",exercise_index\n"
        val result = parser.parse(header + """
            |"Upper","1 Jun 2026, 08:05","1 Jun 2026, 09:05","","Curl",,"First",1,normal,20,10,,,,0
            |"Upper","1 Jun 2026, 08:05","1 Jun 2026, 09:05","","Curl",,"Last",2,normal,20,8,,,,0
            |"Upper","1 Jun 2026, 08:05","1 Jun 2026, 09:05","","Curl",,"Other",1,normal,20,6,,,,1
        """.trimMargin(), utc)
        assertEquals(listOf(2, 1), result.workouts.single().exercises.map { it.sets.size })
        assertEquals("First\nLast", result.workouts.single().exercises.first().notes)
    }

    @Test
    fun quoted_crlf_is_one_note_line_break() {
        val result = parser.parse(HEADER + "\"Upper\",\"1 Jun 2026, 08:05\",\"1 Jun 2026, 09:05\",\"\",\"Curl\",,\"First\r\nLast\",0,normal,20,10,,,", utc)
        assertEquals("First\nLast", result.workouts.single().exercises.single().notes)
    }

    private companion object {
        const val HEADER = "\"title\",\"start_time\",\"end_time\",\"description\",\"exercise_title\",\"superset_id\",\"exercise_notes\",\"set_index\",\"set_type\",\"weight_kg\",\"reps\",\"distance_km\",\"duration_seconds\",\"rpe\"\n"
    }
}
