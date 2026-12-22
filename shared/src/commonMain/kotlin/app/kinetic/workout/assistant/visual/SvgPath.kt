package app.kinetic.workout.assistant.visual

import kotlin.math.roundToInt

/** Numbers each SVG path command takes; upper and lower case behave the same. */
@Suppress("MagicNumber")
private val COMMAND_ARITY = mapOf('m' to 2, 'l' to 2, 'h' to 1, 'v' to 1, 'c' to 6, 's' to 4, 'q' to 4, 't' to 2, 'a' to 7, 'z' to 0)
private val PATH_TOKEN = Regex("[A-Za-z]|[-+]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?")
private val PATH_SEPARATORS = Regex("[\\s,]*")
private const val MIN_ARC_RADIUS = 0.1f
private const val ROUNDING = 100f
private const val ARC_LARGE_FLAG = 3
private const val ARC_SWEEP_FLAG = 4

/**
 * Path data rewritten with one space between tokens, or null when it is not a valid path. The renderer's parser
 * throws on malformed data, so only checked commands with complete, bounded numbers reach it.
 */
internal fun normalizedSvgPath(data: String, maxCoordinate: Float): String? {
    val commands = pathCommands(data) ?: return null
    val valid = commands.isNotEmpty() && commands.first().first.lowercaseChar() == 'm' &&
        commands.all { (command, numbers) -> validCommand(command.lowercaseChar(), numbers, maxCoordinate) }
    if (!valid) return null
    return commands.joinToString(" ") { (command, numbers) -> (listOf(command.toString()) + numbers.map(::plainNumber)).joinToString(" ") }
}

private fun pathCommands(data: String): List<Pair<Char, List<Float>>>? {
    val commands = mutableListOf<Pair<Char, MutableList<Float>>>()
    var end = 0
    for (token in PATH_TOKEN.findAll(data)) {
        val letter = token.value.first().takeIf { it.isLetter() }
        val number = if (letter == null) token.value.toFloatOrNull() else null
        val separated = PATH_SEPARATORS.matches(data.substring(end, token.range.first))
        if (!separated || (letter == null && (number == null || commands.isEmpty()))) return null
        if (letter != null) commands += letter to mutableListOf() else number?.let { commands.last().second += it }
        end = token.range.last + 1
    }
    return commands.takeIf { PATH_SEPARATORS.matches(data.substring(end)) }
}

private fun validCommand(command: Char, numbers: List<Float>, maxCoordinate: Float): Boolean {
    val arity = COMMAND_ARITY[command] ?: return false
    val complete = if (arity == 0) numbers.isEmpty() else numbers.isNotEmpty() && numbers.size % arity == 0
    return complete && numbers.all { it.isFinite() && it in -maxCoordinate..maxCoordinate } &&
        (command != 'a' || numbers.chunked(arity).all(::validArc))
}

private fun validArc(arc: List<Float>): Boolean =
    arc[0] >= MIN_ARC_RADIUS && arc[1] >= MIN_ARC_RADIUS && listOf(arc[ARC_LARGE_FLAG], arc[ARC_SWEEP_FLAG]).all { it == 0f || it == 1f }

/** Two decimals, which also keeps exponents out of the text. */
private fun plainNumber(value: Float): String = ((value * ROUNDING).roundToInt() / ROUNDING).toString()
