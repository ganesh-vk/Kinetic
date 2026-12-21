package app.kinetic.workout.assistant.visual

import app.kinetic.workout.assistant.tools.ToolArgumentException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

class VisualParserTest {
    private fun parse(blocks: String) = parseVisual(Json.parseToJsonElement("""{"title":"T","blocks":[$blocks]}""").jsonObject)

    private fun error(blocks: String): String = assertFailsWith<ToolArgumentException> { parse(blocks) }.message.orEmpty()

    private fun drawing(shape: String) = """{"type":"drawing","label":"D","shapes":[$shape]}"""

    @Test
    fun `neighbouring compact blocks with one row number share a row`() {
        val stat = """{"type":"stat","label":"A","value":80,"row":1}"""
        val rows = parse("""$stat,$stat,{"type":"text","text":"x","row":0},{"type":"calendar","row":2},$stat""").rows

        assertEquals(listOf(2, 1, 1, 1), rows.map { it.size })
        assertEquals(VisualBlock.Stat("A", "80"), assertIs<BlockRequest.Ready>(rows[0][0]).block)
    }

    @Test
    fun `blank and null optional fields count as absent`() {
        val request = parse("""{"type":"bar","label":"Volume","metric":"volume","exercise_id":"","points":[],"range":null}""").rows.single().single()

        assertEquals(BlockRequest.Chart("Volume", ChartMetric.Volume, null, VisualRange.Quarter, bars = true), request)
    }

    @Test
    fun `literal points are marked as an example`() {
        val request = parse("""{"type":"line","label":"Wave","points":[{"label":"W1","value":70},{"label":"W2","value":75}]}""").rows.single().single()

        assertTrue(assertIs<VisualBlock.Chart>(assertIs<BlockRequest.Ready>(request).block).example)
    }

    @Test
    fun `errors name the block and the problem`() {
        assertTrue(error("""{"type":"video"}""").startsWith("blocks[0]: type must be one of text"))
        assertEquals("blocks[1] (stat): value is required.", error("""{"type":"calendar"},{"type":"stat","label":"A"}"""))
        assertTrue("action must be one of" in error("""{"type":"button","label":"Go","action":"delete_template","template_id":"t"}"""))
        assertTrue("template_id is required" in error("""{"type":"button","label":"Go","action":"start_template"}"""))
        assertTrue("exercise_id is required" in error("""{"type":"line","label":"A","metric":"top_weight"}"""))
        assertTrue("not both" in error("""{"type":"line","label":"A","metric":"volume","points":[{"label":"a","value":1}]}"""))
        assertTrue("label is required" in error("""{"type":"drawing","shapes":[{"kind":"circle","at":[1,2,3]}]}"""))
        assertTrue("shapes[0]: at must be center" in error(drawing("""{"kind":"circle","at":[1,2]}""")))
        assertTrue("stroke must be one of" in error(drawing("""{"kind":"line","at":[1,2,3,4],"stroke":"#ff0000"}""")))
        assertEquals("month must be YYYY-MM.", error("""{"type":"calendar","month":"June"}""").substringAfter(": "))
    }

    @Test
    fun `non-finite and out of range numbers are rejected`() {
        assertTrue("fraction" in error("""{"type":"progress","label":"A","fraction":"NaN"}"""))
        assertTrue("fraction" in error("""{"type":"progress","label":"A","fraction":1.5}"""))
        assertTrue("value" in error("""{"type":"line","label":"A","points":[{"label":"a","value":1e999}]}"""))
        assertTrue("at must hold numbers" in error(drawing("""{"kind":"line","at":[0,0,1e30,4]}""")))
    }

    @Test
    fun `caps bound the size of a visual`() {
        val block = """{"type":"text","text":"x"}"""
        assertEquals(MAX_BLOCKS, parse(List(MAX_BLOCKS) { block }.joinToString()).rows.size)
        assertTrue("blocks has more than" in error(List(MAX_BLOCKS + 1) { block }.joinToString()))
        assertTrue("text is longer" in error("""{"type":"text","text":"${"x".repeat(MAX_TEXT_LENGTH + 1)}"}"""))
        assertTrue("shapes has more" in error(drawing(List(MAX_SHAPES + 1) { """{"kind":"circle","at":[1,2,3]}""" }.joinToString())))
        assertTrue("at has more" in error(drawing("""{"kind":"line","at":[${List(MAX_SHAPE_NUMBERS + 2) { 1 }.joinToString()}]}""")))
        assertTrue("path is longer" in error(drawing("""{"kind":"path","path":"M0 0${"L1 1".repeat(MAX_PATH_LENGTH)}"}""")))
        assertNotNull(showArgumentsError("x".repeat(MAX_SHOW_ARGUMENTS + 1)))
        assertNotNull(showArgumentsError("[".repeat(MAX_JSON_DEPTH + 1)))
        assertNull(showArgumentsError("""{"title":"[[[[[[[[[[[\"{{{{","blocks":[{"shapes":[{"at":[1]}]}]}"""))
    }

    @Test
    fun `svg paths are normalised or refused`() {
        assertEquals("M 1.0 2.5 l 0.5 -3.0 z", normalizedSvgPath("M1,2.5l.5-3z", 100f))
        assertNotNull(normalizedSvgPath("M0 0 A5 5 0 0 1 10 10 C1 1 2 2 3 3 4 4 5 5 6 6 H4 V5", 100f))
        listOf("", "L1 1", "M1", "M1 1 L2", "M1 1 X3", "M1 1 #", "M1 1 Z4", "M0 0 A0 5 0 0 1 9 9", "M0 0 A5 5 0 2 1 9 9", "M0 0 L1e9 0").forEach {
            assertNull(normalizedSvgPath(it, 100f), it)
        }
    }

    @Test
    fun `the schema avoids references and stays small`() {
        val schema = SHOW_SPEC.parameters.toString()

        assertTrue("\$ref" !in schema && "oneOf" !in schema)
        val size = schema.length + SHOW_SPEC.description.length
        assertTrue(size < 5_500, "show costs $size characters on every request")
    }
}
