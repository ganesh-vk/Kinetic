package app.kinetic.workout.assistant.tools

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** One entry of an edited list: the old entry at index [from], or a new one when [added] is set. */
internal data class Placed<T>(val from: Int?, val added: T?)

internal val INTEGER_ITEM: JsonObject = buildJsonObject { put("type", "integer") }

/** The `remove`, `order` and `add` arguments of the template and routine edits, read by [arrange]. */
internal fun listEditParams(addProperties: List<Pair<String, JsonObject>>, addRequired: String): List<Pair<String, JsonObject>> = listOf(
    "remove" to arrayParam("Positions to remove.", INTEGER_ITEM),
    "order" to arrayParam("To reorder: every remaining position once, in the new sequence.", INTEGER_ITEM),
    "add" to arrayParam(
        "Entries to insert.",
        parameters(
            addProperties + ("after" to integerParam("Position to insert after; 0 is first. Default: at the end.")),
            required = listOf(addRequired),
        ),
    ),
)

/** Applies removals, then the new order, then additions. All positions refer to the list before this call. */
internal suspend fun <T> ToolArgs.arrange(count: Int, parseAdded: suspend (ToolArgs) -> T): List<Placed<T>> {
    val removed = positions("remove", count)
    val kept = (1..count).filter { it !in removed }
    val order = positions("order", count).ifEmpty { kept }
    if (order.sorted() != kept) fail("order must list every remaining position once: ${kept.joinToString()}.")
    val additions = objects("add").map { entry ->
        val after = entry.int("after") ?: order.lastOrNull() ?: 0
        if (after != 0 && after !in order) entry.fail("after must be 0 or a remaining position: ${kept.joinToString()}.")
        after to Placed(from = null, added = parseAdded(entry))
    }
    return (listOf(0) + order).flatMap { position ->
        val existing = if (position == 0) emptyList() else listOf(Placed<T>(from = position - 1, added = null))
        existing + additions.filter { it.first == position }.map { it.second }
    }
}

private fun ToolArgs.positions(name: String, count: Int): List<Int> = ints(name).also { positions ->
    if (positions.any { it !in 1..count }) fail("$name must use positions 1 to $count.")
    if (positions.distinct().size != positions.size) fail("$name repeats a position.")
}
