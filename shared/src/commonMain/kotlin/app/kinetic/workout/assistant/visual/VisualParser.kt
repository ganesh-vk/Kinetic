package app.kinetic.workout.assistant.visual

import app.kinetic.workout.assistant.tools.ToolArgumentException
import app.kinetic.workout.domain.stats.ExerciseProgressionMetric
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

internal const val MAX_SHOW_ARGUMENTS = 24_000
internal const val MAX_JSON_DEPTH = 8
internal const val MAX_BLOCKS = 16
internal const val MAX_ROW_BLOCKS = 4
internal const val MAX_LABEL_LENGTH = 80
private const val MAX_DESCRIPTION_LENGTH = 300
internal const val MAX_TEXT_LENGTH = 600
internal const val MAX_EXAMPLE_POINTS = 40
internal const val MAX_SHAPES = 60
internal const val MAX_SHAPE_NUMBERS = 200
internal const val MAX_PATH_LENGTH = 2_000
private const val MAX_COORDINATE = 2_000f
private const val MIN_DRAWING_HEIGHT = 40.0
private const val DEFAULT_DRAWING_HEIGHT = 200.0
private const val MAX_DRAWING_HEIGHT = 480.0
private const val MAX_VALUE = 1e9
private const val MAX_WEIGHT = 2_000.0
private const val MAX_REPS = 30.0
private const val DEFAULT_REPS = 5
private const val MAX_RECORDS = 10
private const val DEFAULT_RECORDS = 5
private const val MAX_LINE_WIDTH = 20.0
private const val MIN_TEXT_SIZE = 9.0
private const val MAX_TEXT_SIZE = 32.0
private const val MIN_OPACITY = 0.05
private const val MONTH_LENGTH = 7
private const val PAIR = 2
private const val RECT_NUMBERS = 4
private const val CIRCLE_NUMBERS = 3
private const val ARC_NUMBERS = 5
private const val FULL_CIRCLE = 360f

/** A block ready to show, or one whose app data must be looked up first. Only [compact] blocks share a row. */
internal sealed interface BlockRequest {
    data class Ready(val block: VisualBlock) : BlockRequest

    data class Button(val label: String, val action: VisualAction) : BlockRequest

    data class OneRepMax(val weight: Double, val reps: Int) : BlockRequest

    data class Plates(val weight: Double) : BlockRequest

    data class Chart(val label: String, val metric: ChartMetric, val exerciseId: String?, val range: VisualRange, val bars: Boolean) : BlockRequest

    data class MuscleMap(val label: String, val templateId: String?, val sessionId: String?, val range: VisualRange) : BlockRequest

    data class Balance(val label: String, val range: VisualRange) : BlockRequest

    data class Calendar(val month: LocalDate?) : BlockRequest

    data class Records(val exerciseId: String?, val limit: Int) : BlockRequest

    data class Template(val id: String) : BlockRequest

    data class Routine(val id: String) : BlockRequest
}

internal data class VisualRequest(val title: String, val rows: List<List<BlockRequest>>)

@Suppress("MagicNumber")
internal enum class VisualRange(val key: String, val months: Int?) {
    Month("1m", 1),
    Quarter("3m", 3),
    HalfYear("6m", 6),
    Year("1y", 12),
    All("all", null),
}

/** App data a chart can show. [exercise] metrics need an exercise id; volume works with or without one. */
internal enum class ChartMetric(val key: String, val exercise: ExerciseProgressionMetric? = null) {
    TopWeight("top_weight", ExerciseProgressionMetric.TOP_SET),
    OneRepMax("one_rep_max", ExerciseProgressionMetric.ESTIMATED_ONE_REP_MAX),
    SetVolume("set_volume", ExerciseProgressionMetric.BEST_SET_VOLUME),
    Volume("volume", ExerciseProgressionMetric.TOTAL_VOLUME),
    Reps("reps", ExerciseProgressionMetric.TOTAL_REPS),
    Duration("duration", ExerciseProgressionMetric.DURATION),
    Workouts("workouts"),
    Bodyweight("bodyweight"),
}

private val PARSERS: Map<String, (BlockReader) -> BlockRequest> = mapOf(
    "text" to ::paragraph,
    "stat" to { block ->
        BlockRequest.Ready(VisualBlock.Stat(block.requireText("label"), block.requireText("value"), block.text("delta")))
    },
    "progress" to { block ->
        BlockRequest.Ready(VisualBlock.Progress(block.requireText("label"), block.requireNumber("fraction", 0.0, 1.0).toFloat(), block.text("value")))
    },
    "button" to ::button,
    "one_rep_max" to { block ->
        BlockRequest.OneRepMax(block.requireNumber("weight", 1.0, MAX_WEIGHT), block.number("reps", 1.0, MAX_REPS)?.toInt() ?: DEFAULT_REPS)
    },
    "plates" to { block -> BlockRequest.Plates(block.requireNumber("weight", 1.0, MAX_WEIGHT)) },
    "line" to { block -> chart(block, bars = false) },
    "bar" to { block -> chart(block, bars = true) },
    "muscle_map" to { block ->
        BlockRequest.MuscleMap(block.text("label") ?: "Muscles", block.text("template_id"), block.text("session_id"), block.range())
    },
    "muscle_balance" to { block -> BlockRequest.Balance(block.text("label") ?: "Muscle balance", block.range()) },
    "calendar" to { block -> BlockRequest.Calendar(block.month()) },
    "records" to { block ->
        BlockRequest.Records(block.text("exercise_id"), block.number("limit", 1.0, MAX_RECORDS.toDouble())?.toInt() ?: DEFAULT_RECORDS)
    },
    "template" to { block -> BlockRequest.Template(block.requireText("template_id")) },
    "routine" to { block -> BlockRequest.Routine(block.requireText("routine_id")) },
    "drawing" to ::drawing,
)

internal val BLOCK_TYPES: Set<String> = PARSERS.keys
private val COMPACT_TYPES = setOf("text", "stat", "progress", "button")

private val SHAPE_KINDS = ShapeKind.entries.associateBy { it.name.lowercase() }
internal val SHAPE_TYPES: Set<String> = SHAPE_KINDS.keys
private val COLOR_ROLES = ColorRole.entries.associateBy { it.name.lowercase() }
internal val COLOR_NAMES: Set<String> = COLOR_ROLES.keys
internal val ACTION_NAMES = listOf("send", "open_template", "open_routine", "start_template")
internal val TEXT_STYLES = ParagraphStyle.entries.associateBy { it.name.lowercase() }

/**
 * Why raw `show` arguments can't be read, or null. Runs before any JSON parsing, so oversized or absurdly nested
 * input is refused cheaply.
 */
internal fun showArgumentsError(arguments: String): String? {
    if (arguments.length > MAX_SHOW_ARGUMENTS) return "Too large; keep the visual under $MAX_SHOW_ARGUMENTS characters."
    var depth = 0
    var deepest = 0
    var inString = false
    var escaped = false
    arguments.forEach { char ->
        when {
            escaped -> escaped = false
            inString && char == '\\' -> escaped = true
            char == '"' -> inString = !inString
            inString -> Unit
            char == '{' || char == '[' -> deepest = maxOf(deepest, ++depth)
            char == '}' || char == ']' -> depth--
        }
    }
    return if (deepest > MAX_JSON_DEPTH) "Nested too deeply; blocks are a flat list." else null
}

/** Checks a whole `show` request. Problems throw [ToolArgumentException] naming the block, so the model can fix it. */
internal fun parseVisual(json: JsonObject): VisualRequest {
    val reader = BlockReader(json)
    val title = reader.requireText("title")
    val blocks = reader.objects("blocks", MAX_BLOCKS)
    if (blocks.isEmpty()) invalid("blocks must have at least one block.")
    val rows = mutableListOf<MutableList<BlockRequest>>()
    var openRow: Int? = null
    blocks.forEachIndexed { index, block ->
        val type = block.text("type").orEmpty()
        val parse = PARSERS[type] ?: invalid("blocks[$index]: type must be one of ${BLOCK_TYPES.joinToString()}.")
        val request = within("blocks[$index] ($type)") { parse(block) }
        val row = within("blocks[$index] ($type)") { block.number("row", 0.0, MAX_VALUE)?.toInt() }?.takeIf { it > 0 && type in COMPACT_TYPES }
        if (row != null && row == openRow && rows.last().size < MAX_ROW_BLOCKS) rows.last() += request else rows += mutableListOf(request)
        openRow = row
    }
    return VisualRequest(title, rows)
}

private fun invalid(message: String): Nothing = throw ToolArgumentException(message)

private inline fun <T> within(place: String, block: () -> T): T =
    try {
        block()
    } catch (expected: ToolArgumentException) {
        throw ToolArgumentException("$place: ${expected.message}")
    }

/** Reads one JSON object; missing, null and blank values count as absent, since some models send every field. */
internal class BlockReader(private val json: JsonObject) {
    fun text(name: String, max: Int = MAX_LABEL_LENGTH): String? {
        val value = json[name]?.takeIf { it !is JsonNull } ?: return null
        val text = (value as? JsonPrimitive)?.content?.trim() ?: invalid("$name must be text.")
        if (text.length > max) invalid("$name is longer than $max characters.")
        return text.ifEmpty { null }
    }

    fun requireText(name: String, max: Int = MAX_LABEL_LENGTH): String = text(name, max) ?: invalid("$name is required.")

    fun number(name: String, min: Double, max: Double): Double? {
        val value = json[name]?.takeIf { it !is JsonNull } ?: return null
        val number = (value as? JsonPrimitive)?.doubleOrNull
        return number?.takeIf { it.isFinite() && it in min..max } ?: invalid("$name must be a number from ${plain(min)} to ${plain(max)}.")
    }

    fun requireNumber(name: String, min: Double, max: Double): Double = number(name, min, max) ?: invalid("$name is required.")

    fun flag(name: String): Boolean = (json[name] as? JsonPrimitive)?.content == "true"

    fun <T> choice(name: String, options: Map<String, T>): T? = text(name)?.let { key ->
        options[key.lowercase()] ?: invalid("$name must be one of ${options.keys.joinToString()}.")
    }

    fun numbers(name: String, max: Int): List<Float> = array(name, max).map { element ->
        val number = (element as? JsonPrimitive)?.doubleOrNull?.toFloat()
        number?.takeIf { it.isFinite() && it in -MAX_COORDINATE..MAX_COORDINATE } ?: invalid("$name must hold numbers within ±${MAX_COORDINATE.toInt()}.")
    }

    fun objects(name: String, max: Int): List<BlockReader> = array(name, max).map { element ->
        BlockReader(element as? JsonObject ?: invalid("$name must hold objects."))
    }

    fun range(): VisualRange = choice("range", VisualRange.entries.associateBy { it.key }) ?: VisualRange.Quarter

    fun month(): LocalDate? = text("month")?.let { text ->
        try {
            LocalDate.parse(text.take(MONTH_LENGTH) + "-01")
        } catch (ignored: IllegalArgumentException) {
            invalid("month must be YYYY-MM.")
        }
    }

    private fun array(name: String, max: Int): JsonArray {
        val value = json[name]?.takeIf { it !is JsonNull } ?: return JsonArray(emptyList())
        val array = value as? JsonArray ?: invalid("$name must be a list.")
        if (array.size > max) invalid("$name has more than $max items.")
        return array
    }

    private fun plain(value: Double): String = if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()
}

private fun paragraph(block: BlockReader): BlockRequest =
    BlockRequest.Ready(VisualBlock.Paragraph(block.requireText("text", MAX_TEXT_LENGTH), block.choice("style", TEXT_STYLES) ?: ParagraphStyle.Body))

private fun button(block: BlockReader): BlockRequest {
    val action = when (block.choice("action", ACTION_NAMES.associateWith { it })) {
        "send" -> VisualAction.Send(block.requireText("text", MAX_TEXT_LENGTH))
        "open_template" -> VisualAction.OpenTemplate(block.requireText("template_id"))
        "open_routine" -> VisualAction.OpenRoutine(block.requireText("routine_id"))
        "start_template" -> VisualAction.StartTemplate(block.requireText("template_id"))
        else -> invalid("action is required.")
    }
    return BlockRequest.Button(block.requireText("label"), action)
}

private fun chart(block: BlockReader, bars: Boolean): BlockRequest {
    val label = block.requireText("label")
    val metric = block.choice("metric", ChartMetric.entries.associateBy { it.key })
    val points = block.objects("points", MAX_EXAMPLE_POINTS)
    val exerciseId = block.text("exercise_id")
    return when {
        metric != null && points.isNotEmpty() -> invalid("use metric for the user's data or points for an example, not both.")
        metric != null -> {
            if (exerciseId == null && metric.exercise != null && metric != ChartMetric.Volume) invalid("exercise_id is required for ${metric.key}.")
            BlockRequest.Chart(label, metric, exerciseId, block.range(), bars)
        }
        points.isEmpty() -> invalid("metric is required, or points for an example.")
        else -> BlockRequest.Ready(
            VisualBlock.Chart(
                label = label,
                points = points.map { ChartPoint(it.requireText("label"), it.requireNumber("value", 0.0, MAX_VALUE)) },
                unit = block.text("unit").orEmpty(),
                bars = bars,
                example = true,
            ),
        )
    }
}

private fun drawing(block: BlockReader): BlockRequest {
    val shapes = block.objects("shapes", MAX_SHAPES)
    if (shapes.isEmpty()) invalid("shapes is required.")
    return BlockRequest.Ready(
        VisualBlock.Drawing(
            label = block.requireText("label", MAX_DESCRIPTION_LENGTH),
            height = (block.number("height", MIN_DRAWING_HEIGHT, MAX_DRAWING_HEIGHT) ?: DEFAULT_DRAWING_HEIGHT).toFloat(),
            shapes = shapes.mapIndexed { index, shape -> within("shapes[$index]") { shape(shape) } },
        ),
    )
}

private fun shape(reader: BlockReader): DrawnShape {
    val kind = reader.choice("kind", SHAPE_KINDS) ?: invalid("kind is required.")
    val at = reader.numbers("at", MAX_SHAPE_NUMBERS)
    geometryError(kind, at)?.let { invalid(it) }
    return DrawnShape(
        kind = kind,
        at = if (kind == ShapeKind.Path) emptyList() else at,
        path = if (kind == ShapeKind.Path) {
            normalizedSvgPath(reader.requireText("path", MAX_PATH_LENGTH), MAX_COORDINATE) ?: invalid("path is not valid SVG path data.")
        } else {
            null
        },
        text = if (kind == ShapeKind.Text) reader.requireText("text") else null,
        stroke = reader.choice("stroke", COLOR_ROLES),
        fill = reader.choice("fill", COLOR_ROLES),
        lineWidth = reader.number("line_width", 0.0, MAX_LINE_WIDTH)?.toFloat() ?: 2f,
        dashed = reader.flag("dashed"),
        opacity = reader.number("opacity", MIN_OPACITY, 1.0)?.toFloat() ?: 1f,
        textSize = reader.number("size", MIN_TEXT_SIZE, MAX_TEXT_SIZE)?.toFloat() ?: DEFAULT_TEXT_SIZE,
    )
}

private const val DEFAULT_TEXT_SIZE = 12f

private fun geometryError(kind: ShapeKind, at: List<Float>): String? = when (kind) {
    ShapeKind.Line, ShapeKind.Arrow -> "at needs x,y pairs for at least two points.".takeIf { at.size < 2 * PAIR || at.size % PAIR != 0 }
    ShapeKind.Rect -> "at must be x,y,width,height.".takeIf { at.size != RECT_NUMBERS || at[2] <= 0f || at.last() <= 0f }
    ShapeKind.Circle -> "at must be center x,y and radius.".takeIf { at.size != CIRCLE_NUMBERS || at.last() <= 0f }
    ShapeKind.Arc -> "at must be center x,y, radius, start and sweep degrees."
        .takeIf { at.size != ARC_NUMBERS || at[2] <= 0f || at.last() !in -FULL_CIRCLE..FULL_CIRCLE }
    ShapeKind.Text -> "at must be the center x,y.".takeIf { at.size != PAIR }
    ShapeKind.Path -> null
}
