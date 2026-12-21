package app.kinetic.workout.assistant.visual

import app.kinetic.workout.assistant.ChatItem
import app.kinetic.workout.assistant.TOOL_ERROR_PREFIX
import app.kinetic.workout.assistant.model.AssistantJson
import app.kinetic.workout.domain.model.MuscleGroup
import app.kinetic.workout.domain.model.preferences.FirstDayOfWeek
import app.kinetic.workout.domain.model.preferences.OneRepMaxFormula
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.stats.PersonalRecordDimension
import app.kinetic.workout.domain.stats.RadarMuscle
import kotlinx.datetime.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Logical width every drawing is laid out on before it is scaled to the screen. */
const val DRAWING_WIDTH = 320f

/**
 * A visual the assistant showed, with its app data already resolved, so a reopened chat looks as it did then.
 * Blocks in one inner list sit side by side when there is room.
 */
@Serializable
data class Visual(val title: String, val rows: List<List<VisualBlock>>)

@Serializable
sealed interface VisualBlock {
    @Serializable
    @SerialName("text")
    data class Paragraph(val text: String, val style: ParagraphStyle = ParagraphStyle.Body) : VisualBlock

    @Serializable
    @SerialName("stat")
    data class Stat(val label: String, val value: String, val delta: String? = null) : VisualBlock

    /** [fraction] is 0 to 1. */
    @Serializable
    @SerialName("progress")
    data class Progress(val label: String, val fraction: Float, val value: String? = null) : VisualBlock

    @Serializable
    @SerialName("button")
    data class Button(val label: String, val action: VisualAction) : VisualBlock

    @Serializable
    @SerialName("one_rep_max")
    data class OneRepMax(val weightKg: Double, val reps: Int, val unit: WeightUnit, val formula: OneRepMaxFormula) : VisualBlock

    @Serializable
    @SerialName("plates")
    data class Plates(val weightKg: Double, val barKg: Double, val platesKg: List<Double>, val unit: WeightUnit) : VisualBlock

    /** [example] marks numbers the model made up to illustrate something, which must be labelled as such. */
    @Serializable
    @SerialName("chart")
    data class Chart(
        val label: String,
        val points: List<ChartPoint>,
        val unit: String = "",
        val bars: Boolean = false,
        val example: Boolean = false,
        /** Start the axis near the lowest value instead of zero, for values that barely move. */
        val zoomed: Boolean = false,
    ) : VisualBlock

    /** Working sets credited to each muscle. */
    @Serializable
    @SerialName("muscles")
    data class Muscles(val label: String, val sets: Map<MuscleGroup, Double>) : VisualBlock

    @Serializable
    @SerialName("balance")
    data class Balance(val label: String, val sets: Map<RadarMuscle, Double>) : VisualBlock

    /** [days] are the days of the month with a workout. */
    @Serializable
    @SerialName("calendar")
    data class Calendar(val year: Int, val month: Int, val days: Set<Int>, val firstDay: FirstDayOfWeek) : VisualBlock

    @Serializable
    @SerialName("records")
    data class Records(val unit: WeightUnit, val records: List<RecordItem>) : VisualBlock

    @Serializable
    @SerialName("template")
    data class Template(val id: String, val name: String, val exercises: List<TemplateLine>) : VisualBlock

    @Serializable
    @SerialName("routine")
    data class Routine(val id: String, val name: String, val templates: List<String>) : VisualBlock

    /** Shapes on a [DRAWING_WIDTH] by [height] canvas. */
    @Serializable
    @SerialName("drawing")
    data class Drawing(val label: String, val height: Float, val shapes: List<DrawnShape>) : VisualBlock
}

@Serializable
enum class ParagraphStyle { Heading, Body, Caption }

/** Everything a visual's button can do. Nothing here changes data except [StartTemplate], on the user's tap. */
@Serializable
sealed interface VisualAction {
    @Serializable
    @SerialName("send")
    data class Send(val text: String) : VisualAction

    @Serializable
    @SerialName("open_template")
    data class OpenTemplate(val id: String) : VisualAction

    @Serializable
    @SerialName("open_routine")
    data class OpenRoutine(val id: String) : VisualAction

    @Serializable
    @SerialName("start_template")
    data class StartTemplate(val id: String) : VisualAction
}

/** [label] fits under the axis; [detail] is the fuller form shown when the point is selected. */
@Serializable
data class ChartPoint(val label: String, val value: Double, val detail: String? = null)

@Serializable
data class RecordItem(
    val exerciseId: String,
    val exerciseName: String,
    val dimension: PersonalRecordDimension,
    val weightKg: Double,
    val reps: Int,
    val date: Instant,
    val oneRepMaxKg: Double? = null,
    val volumeKg: Double,
)

@Serializable
data class TemplateLine(val name: String, val target: String)

@Serializable
enum class ShapeKind { Line, Arrow, Rect, Circle, Arc, Path, Text }

/** Theme roles, so a drawing works on every palette. */
@Serializable
enum class ColorRole { Primary, Secondary, Tertiary, Text, Muted, Surface, Success, Warning, Error }

/**
 * [at] holds the geometry in drawing units: x,y pairs for [ShapeKind.Line] and [ShapeKind.Arrow]; x,y,w,h for a
 * rect; cx,cy,r for a circle; cx,cy,r,start°,sweep° for an arc; the centre x,y for text.
 */
@Serializable
data class DrawnShape(
    val kind: ShapeKind,
    val at: List<Float> = emptyList(),
    /** Normalised SVG path data. */
    val path: String? = null,
    val text: String? = null,
    val stroke: ColorRole? = null,
    val fill: ColorRole? = null,
    val lineWidth: Float = 2f,
    val dashed: Boolean = false,
    val opacity: Float = 1f,
    val textSize: Float = 12f,
)

/** The name of the tool whose results carry a [Visual]. */
const val SHOW_TOOL = "show"

/**
 * A shown visual is stored in its tool result after the short JSON the model gets. That JSON never holds a raw
 * line break, so the first one separates the two.
 */
private const val SNAPSHOT_SEPARATOR = '\n'

internal fun showOutput(modelResult: String, visual: Visual): String =
    modelResult + SNAPSHOT_SEPARATOR + AssistantJson.encodeToString(Visual.serializer(), visual)

/** The part of a tool result the model sees; snapshots stay on the device. */
fun ChatItem.ToolResult.modelOutput(): String =
    if (name == SHOW_TOOL) output.substringBefore(SNAPSHOT_SEPARATOR) else output

/** The visual in a `show` result, or null when it failed or cannot be read. */
fun shownVisual(output: String): Visual? {
    if (output.startsWith(TOOL_ERROR_PREFIX)) return null
    val snapshot = output.substringAfter(SNAPSHOT_SEPARATOR, "").ifEmpty { return null }
    return try {
        AssistantJson.decodeFromString(Visual.serializer(), snapshot)
    } catch (ignored: IllegalArgumentException) {
        // Includes SerializationException: a snapshot from another app version falls back to the tools row.
        null
    }
}
