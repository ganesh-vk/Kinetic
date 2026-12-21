package app.kinetic.workout.ui.screens.assistant

private const val MIN_FENCE_LENGTH = 3

/** Quote and list markers that may precede a block's own content on its first line. */
private const val CONTAINER_PREFIX = """[\s>]*(?:(?:[-*+]|\d{1,9}[.)])\s+(?:\[[ xX]\]\s+)?)*"""
private const val NESTING_CHARS = " \t>-*+"
private const val MAX_NESTING_PREFIX = 200

private val FENCE = Regex("""^($CONTAINER_PREFIX)(`{3,}(?=[^`]*$)|~{3,})""")

/** A top-level list item marker at the start of an unindented line. */
private val LIST_ITEM_MARKER = Regex("""^(?:[-*+]|\d{1,9}[.)])(?:\s|$)""")
private val TABLE_SEPARATOR = Regex("""^[\s>]*\|?\s*:?-+:?\s*(?:\|\s*:?-+:?\s*)*\|?\s*$""")
private val SEPARATOR_CELL = Regex(""":?-+:?""")

internal class CodeFence(val indent: Int, private val marker: Char, private val length: Int) {
    fun isClosedBy(line: String): Boolean {
        val content = line.trim { it.isWhitespace() || it == '>' }
        return content.length >= length && content.all { it == marker }
    }

    /** True when [line] could still grow into the closing fence. */
    fun isPartlyClosedBy(line: String): Boolean {
        val content = line.trim { it.isWhitespace() || it == '>' }
        return content.length < length && content.all { it == marker }
    }

    override fun toString(): String = marker.toString().repeat(length)
}

/** The code fence opened by [line], including one that starts a list item or quote. */
internal fun openingFence(line: String): CodeFence? {
    if ("```" !in line && "~~~" !in line) return null
    val match = FENCE.find(line) ?: return null
    val marker = match.groupValues[2]
    return CodeFence(indent = match.groupValues[1].length, marker = marker[0], length = maxOf(marker.length, MIN_FENCE_LENGTH))
}

internal fun lineEnd(text: String, offset: Int): Int = text.indexOf('\n', offset).let { if (it < 0) text.length else it }

internal fun lineAt(text: String, offset: Int): String = text.substring(offset, lineEnd(text, offset))

internal fun nextLineStart(text: String, offset: Int): Int = minOf(lineEnd(text, offset) + 1, text.length)

/** End of the run of identical characters starting at [offset]. */
internal fun runEnd(text: String, offset: Int): Int {
    var end = offset + 1
    while (end < text.length && text[end] == text[offset]) end++
    return end
}

/** End of the code span whose backticks start at [offset], or null when nothing closes it. */
internal fun codeSpanEnd(text: String, offset: Int): Int? {
    val opened = runEnd(text, offset)
    var next = text.indexOf('`', opened)
    while (next >= 0) {
        val end = runEnd(text, next)
        if (end - next == opened - offset) return end
        next = text.indexOf('`', end)
    }
    return null
}

/**
 * Ranges of the top-level blocks of [text] from [from], each of which parses the same on its own as
 * inside the whole reply.
 *
 * Blocks break only at blank lines outside code fences, and only when the next line starts a new
 * top-level block: an indented line (list continuation, indented code) or a list item following a
 * block that contains a list stays in the same block, so loose lists keep their numbering. Blank
 * lines between blocks are dropped; a trailing partial block is kept as is.
 */
internal fun markdownBlockRanges(text: String, from: Int = 0): List<IntRange> {
    val ranges = mutableListOf<IntRange>()
    var start = -1
    var end = -1
    var afterBlank = false
    var hasListItem = false
    var fence: CodeFence? = null
    var offset = from
    while (offset < text.length) {
        val line = lineAt(text, offset)
        if (line.isNotBlank()) {
            val isListItem = LIST_ITEM_MARKER.containsMatchIn(line)
            val continues = line.first().isWhitespace() || hasListItem && isListItem
            if (start >= 0 && afterBlank && fence == null && !continues) {
                ranges += start until end
                start = -1
                hasListItem = false
            }
            if (start < 0) start = offset
            if (fence == null) {
                hasListItem = hasListItem || isListItem
                fence = openingFence(line)
            } else if (fence.isClosedBy(line)) {
                fence = null
            }
            end = offset + line.length
            afterBlank = false
        } else {
            afterBlank = true
            if (fence != null) end = offset + line.length
        }
        offset += line.length + 1
    }
    if (start >= 0) ranges += start until end
    return ranges
}

/** Pathological nesting, which would exhaust the stack of a recursive parser. */
internal fun isNestedTooDeeply(block: String): Boolean = block.lineSequence().any { line ->
    val prefix = line.indexOfFirst { it !in NESTING_CHARS }
    prefix > MAX_NESTING_PREFIX
}

/**
 * Fixes near-miss syntax that would otherwise swallow or garble the lines after it: code inside a
 * list item that is indented less than its fence, a table straight after a line of text, and a
 * table whose separator row has the wrong number of cells.
 */
internal fun repairBlock(block: String): String {
    val hasFence = "```" in block || "~~~" in block
    if (!hasFence && '|' !in block) return block
    val out = mutableListOf<String>()
    var fence: CodeFence? = null
    var inTable = false
    block.lineSequence().forEach { line ->
        val open = fence
        if (open != null) {
            val outdented = line.isNotBlank() && !line.startsWith('>') && line.indexOfFirst { !it.isWhitespace() } < open.indent
            out += if (outdented) " ".repeat(open.indent) + line.trimStart() else line
            if (open.isClosedBy(line)) fence = null
        } else {
            fence = openingFence(line)
            val header = out.lastOrNull()
            if (!inTable && header != null && startsTable(header, line)) {
                val textAbove = out.getOrNull(out.lastIndex - 1)?.trim { it.isWhitespace() || it == '>' }.orEmpty()
                if (textAbove.isNotEmpty()) out.add(out.lastIndex, header.takeWhile { it == '>' })
                out += tableSeparator(header, line)
                inTable = true
            } else {
                out += line
                inTable = inTable && '|' in line
            }
        }
    }
    return out.joinToString("\n")
}

private fun startsTable(header: String, separator: String): Boolean = '|' in header && '|' in separator && TABLE_SEPARATOR.matches(separator)

/** [partial], completed or trimmed to have one cell per column of [header]. */
internal fun tableSeparator(header: String, partial: String): String {
    val indent = header.takeWhile { it.isWhitespace() || it == '>' }
    val known = tableCells(partial.trimStart { it.isWhitespace() || it == '>' })
    return tableCells(header.substring(indent.length)).indices.joinToString("|", prefix = "$indent|", postfix = "|") { column ->
        known.getOrNull(column)?.trim()?.takeIf(SEPARATOR_CELL::matches) ?: "---"
    }
}

/** Raw cells of a table line, ignoring the optional outer pipes. */
internal fun tableCells(line: String): List<String> {
    val cells = mutableListOf<String>()
    var start = 0
    for (index in line.indices) {
        if (line[index] == '|' && line.getOrNull(index - 1) != '\\') {
            cells += line.substring(start, index)
            start = index + 1
        }
    }
    cells += line.substring(start)
    if (cells.first().isBlank()) cells.removeAt(0)
    if (cells.lastOrNull()?.isBlank() == true) cells.removeAt(cells.lastIndex)
    return cells
}
