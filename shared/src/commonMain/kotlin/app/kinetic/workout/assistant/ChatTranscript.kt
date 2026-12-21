package app.kinetic.workout.assistant

/** Starts every failed tool output; see `toolError`. */
const val TOOL_ERROR_PREFIX = "{\"error\""

internal const val STOPPED_CALL_OUTPUT = "$TOOL_ERROR_PREFIX:\"Stopped before this finished.\"}"

/**
 * The transcript with exactly one result right after each tool call, as providers require. Calls cut off by a
 * stop get an error result, and results without a call are dropped.
 */
fun List<ChatItem>.withAnsweredCalls(): List<ChatItem> = buildList {
    var index = 0
    while (index < this@withAnsweredCalls.size) {
        val item = this@withAnsweredCalls[index++]
        if (item is ChatItem.ToolResult) continue
        add(item)
        if (item is ChatItem.Assistant && item.toolCalls.isNotEmpty()) {
            val results = this@withAnsweredCalls.resultsAfter(index - 1)
            item.toolCalls.forEach { call ->
                add(results.firstOrNull { it.callId == call.id } ?: ChatItem.ToolResult(call.id, call.name, STOPPED_CALL_OUTPUT))
            }
        }
    }
}

/** Results following the item at [index]. Some providers reuse call ids between rounds, so ids only match locally. */
fun List<ChatItem>.resultsAfter(index: Int): List<ChatItem.ToolResult> =
    subList(index + 1, size).takeWhile { it is ChatItem.ToolResult }.filterIsInstance<ChatItem.ToolResult>()
