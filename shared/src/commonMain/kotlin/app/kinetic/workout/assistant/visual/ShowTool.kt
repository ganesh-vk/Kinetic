package app.kinetic.workout.assistant.visual

import app.kinetic.workout.assistant.model.ToolSpec
import app.kinetic.workout.assistant.tools.arrayParam
import app.kinetic.workout.assistant.tools.numberParam
import app.kinetic.workout.assistant.tools.parameters
import app.kinetic.workout.assistant.tools.stringParam
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

private const val DESCRIPTION =
    "Show a native visual in your reply when it explains better than text. Text before the call appears above it. " +
        "The user sees it, so never show the same thing twice or restate it; use the returned numbers in your text. " +
        "Blocks: text; stat (label, value, delta); progress (label, fraction 0-1); button (label, action); " +
        "one_rep_max and plates calculators (weight, reps); line or bar chart of the user's data (label, metric, range, exercise_id) " +
        "or of points you make up, marked Example; muscle_map (template_id, session_id or range); muscle_balance (range); " +
        "calendar (month); records (exercise_id optional); template; routine; drawing (label, height, shapes) on a canvas 320 wide, y down. " +
        "Never copy the user's data into points. " +
        "Example: {\"title\":\"Bench press\",\"blocks\":[{\"type\":\"line\",\"label\":\"Top set\",\"metric\":\"top_weight\"," +
        "\"exercise_id\":\"…\",\"range\":\"6m\"},{\"type\":\"button\",\"label\":\"Plan next week\",\"action\":\"send\",\"text\":\"Plan my next bench week\"}]}"

/** One flat block list with shared optional fields: no `$ref` or `oneOf`, which some providers reject. */
internal val SHOW_SPEC = ToolSpec(
    SHOW_TOOL,
    DESCRIPTION,
    parameters(
        "title" to stringParam("Short title."),
        "blocks" to arrayParam(
            "Top to bottom, at most $MAX_BLOCKS.",
            parameters(
                "type" to choiceParam(BLOCK_TYPES),
                "row" to numberParam("Same number puts neighbouring text, stat, progress or button blocks side by side."),
                "label" to stringParam("Name; describe charts and drawings for screen readers."),
                "text" to stringParam("Text, or the message a send button sends."),
                "style" to choiceParam(TEXT_STYLES.keys),
                "value" to stringParam("Shown value."),
                "delta" to stringParam("Change, e.g. +5 kg."),
                "fraction" to numberParam("0-1."),
                "action" to choiceParam(ACTION_NAMES),
                "template_id" to stringParam("From list_templates."),
                "routine_id" to stringParam("From list_routines."),
                "session_id" to stringParam("From get_history."),
                "exercise_id" to stringParam("From search_exercises."),
                "metric" to choiceParam(ChartMetric.entries.map { it.key }),
                "range" to choiceParam(VisualRange.entries.map { it.key }),
                "month" to stringParam("YYYY-MM."),
                "weight" to numberParam("User's unit."),
                "reps" to numberParam("Reps."),
                "limit" to numberParam("Max records."),
                "unit" to stringParam("Unit of example points."),
                "points" to arrayParam(
                    "Example points.",
                    parameters("label" to stringParam("X label."), "value" to numberParam("Y."), required = listOf("label", "value")),
                ),
                "height" to numberParam("40-480, default 200."),
                "shapes" to arrayParam("Drawn in order.", shapeSchema()),
                required = listOf("type"),
            ),
        ),
        required = listOf("title", "blocks"),
    ),
)

private fun shapeSchema(): JsonObject = parameters(
    "kind" to choiceParam(SHAPE_TYPES),
    "at" to arrayParam(
        "line/arrow: x,y,x,y…; rect: x,y,w,h; circle: cx,cy,r; arc: cx,cy,r,start°,sweep°; text: center x,y.",
        buildJsonObject { put("type", "number") },
    ),
    "path" to stringParam("SVG path data."),
    "text" to stringParam("Text."),
    "size" to numberParam("Text size, default 12."),
    "stroke" to choiceParam(COLOR_NAMES),
    "fill" to choiceParam(COLOR_NAMES),
    "line_width" to numberParam("Default 2."),
    "dashed" to buildJsonObject { put("type", "boolean") },
    "opacity" to numberParam("0-1."),
    required = listOf("kind"),
)

private fun choiceParam(options: Collection<String>): JsonObject = buildJsonObject {
    put("type", "string")
    putJsonArray("enum") { options.forEach { add(JsonPrimitive(it)) } }
}
