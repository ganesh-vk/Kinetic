package app.kinetic.workout.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ExerciseSearchTest {
    private val bench = Exercise("bench", "Bench Press", aliases = listOf("Chest Press"))
    private val incline = Exercise("incline", "Incline Bench Press")
    private val dumbbell = Exercise("dumbbell", "Dumbbell Bench Press")
    private val squat = Exercise("squat", "Squat")
    private val catalog = listOf(incline, squat, dumbbell, bench)

    @Test fun `projected exercise choices use the same fuzzy names aliases and ranking as the catalog`() {
        val options = catalog.map { it.id to it.name }
        val aliases = catalog.associate { it.id to it.aliases }
        for (query in listOf("", "  ", "becnh press", "benc press", "dumbel bench", "chest pres", "bench dumbbell", "xyz")) {
            assertEquals(searchExercises(catalog, query).map { it.id to it.name },
                searchExercises(options, query, { it.second }, { aliases[it.first].orEmpty() }), query)
        }
    }

    @Test fun `blank search preserves catalog order`() {
        assertEquals(catalog, searchExercises(catalog, "  "))
    }

    @Test fun `exact prefix and substring rank above typo matches`() {
        val typo = Exercise("typo", "Benc Press")
        assertEquals(listOf(bench, dumbbell, incline, typo), searchExercises(catalog + typo, "bench press"))
    }

    @Test fun `search tolerates insertion deletion substitution and transposition`() {
        for (query in listOf("benche press", "benc press", "bonch press", "becnh press")) {
            assertEquals(bench, searchExercises(catalog, query).first(), query)
        }
        assertEquals(dumbbell, searchExercises(catalog, "dumbel bench").first())
    }

    @Test fun `search normalizes case spacing and punctuation and finds aliases`() {
        assertEquals(listOf(bench), searchExercises(catalog, "  CHEST--press "))
        assertEquals(listOf(bench), searchExercises(catalog, "chest pres"))
        assertEquals(dumbbell, searchExercises(catalog, "bench dumbbell").first())
    }

    @Test fun `all query words must match and short queries do not fuzz`() {
        assertTrue(searchExercises(catalog, "bench squat").isEmpty())
        assertTrue(searchExercises(catalog, "xyz").isEmpty())
        assertEquals(listOf(bench, dumbbell, incline), searchExercises(catalog, "ben"))
        assertTrue(searchExercises(catalog, "unrelated movement").isEmpty())
    }

    @Test fun `exact exercise name ranks before exact alias`() {
        val alias = Exercise("alias", "Other exercise", aliases = listOf("Bench Press"))
        assertEquals(listOf(bench, alias), searchExercises(listOf(alias, bench), "bench press"))
    }
}
