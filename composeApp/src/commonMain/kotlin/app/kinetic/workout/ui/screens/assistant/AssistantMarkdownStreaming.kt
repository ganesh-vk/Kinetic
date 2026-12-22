package app.kinetic.workout.ui.screens.assistant

private const val STRIKE_LENGTH = 2

/** Everything before a block's inline text: quote, list, task and heading markers. */
private val BLOCK_PREFIX = Regex("""^[\s>]*(?:(?:[-*+]|\d{1,9}[.)])\s+(?:\[[ xX]\]\s+)?)*(?:#{1,6}\s+)?""")

/** A last line that so far holds only (part of) a block or emphasis marker. */
private val BARE_MARKER = Regex(
    """^[\s>]*(?:(?:[-*+]|\d{1,9}[.)])\s+)*(?:\[[ xX]?\]?|[-*+]|\d{1,9}[.)]?|#{1,6}|\*{2,3}|_{1,3}|--|~{1,2}|`{1,2}|\|)?\s*$""",
)
private val UNDERLINE = Regex("""^\s{0,3}(?:-+|=+)\s*$""")
private val PARTIAL_DEFINITION = Regex("""^\s{0,3}\[[^\]]+\]:""")
private val PARTIAL_SEPARATOR = Regex("""^[\s>]*[|:\-\s]*$""")
private val PARTIAL_TAG = Regex("""</?[a-zA-Z][a-zA-Z0-9]{0,9}\s*/?$""")
private val STARTS_BLOCK = Regex("""^[\s>]*(?:[-*+]\s|\d{1,9}[.)]\s|#{1,6}\s|\|)""")

/**
 * Makes the still-growing last block of a reply presentable: syntax that has only partly arrived is
 * closed, or hidden until there is something to show. Only the display is affected; a finished
 * reply is always rendered from its own text.
 */
internal fun completeStreamingBlock(block: String): String {
    var fence: CodeFence? = null
    var openedAt = 0
    var offset = 0
    var lastLine = 0
    while (offset < block.length) {
        val line = lineAt(block, offset)
        lastLine = offset
        val open = fence
        if (open == null) {
            fence = openingFence(line)
            openedAt = offset
        } else if (open.isClosedBy(line)) {
            fence = null
        }
        offset += line.length + 1
    }
    if (block.endsWith('\n')) lastLine = block.length
    val open = fence
    return when {
        open == null -> completeText(block, lastLine)
        // The language name is still arriving.
        openedAt == lastLine -> block.substring(0, openedAt + open.indent) + open
        open.isPartlyClosedBy(block.substring(lastLine)) -> block.substring(0, lastLine)
        else -> block
    }
}

private fun completeText(block: String, lastLine: Int): String {
    val last = block.substring(lastLine)
    val above = block.substring(0, lastLine).trimEnd('\n')
    completeTableHeader(above, last)?.let { return it }
    val hidden = BARE_MARKER.matches(last) || PARTIAL_DEFINITION.containsMatchIn(last) ||
        above.isNotEmpty() && lineAbove(above).isNotBlank() && UNDERLINE.matches(last)
    val visible = if (hidden) above else block
    val start = inlineStart(visible)
    return visible.substring(0, start) + completeInline(visible.substring(start))
}

private fun lineAbove(text: String): String = text.substring(text.lastIndexOf('\n') + 1)

/** A table shows once its header row is complete, without waiting for the separator row. */
private fun completeTableHeader(above: String, last: String): String? {
    val header = lineAbove(above)
    val beforeHeader = lineAbove(above.substring(0, above.length - header.length).trimEnd('\n'))
    return when {
        isTableRow(header) && !isTableRow(beforeHeader) ->
            if (PARTIAL_SEPARATOR.matches(last)) "$above\n${tableSeparator(header, last)}" else null
        isTableRow(last) && !isTableRow(header) -> completeText(above, above.lastIndexOf('\n') + 1).takeIf { above.isNotEmpty() }.orEmpty()
        else -> null
    }
}

private fun isTableRow(line: String): Boolean = line.trimStart { it.isWhitespace() || it == '>' }.startsWith('|')

/** Where the last paragraph, list item, heading or table cell of [text] starts. */
private fun inlineStart(text: String): Int {
    var start = text.lastIndexOf('\n') + 1
    val last = text.substring(start)
    if (isTableRow(last)) {
        val pipe = last.indices.last { last[it] == '|' && last.getOrNull(it - 1) != '\\' }
        return start + pipe + 1
    }
    while (start > 0 && !STARTS_BLOCK.containsMatchIn(lineAt(text, start))) {
        val previous = text.lastIndexOf('\n', start - 2) + 1
        val line = lineAt(text, previous)
        if (line.isBlank() || line.trimStart().startsWith('#')) break
        start = previous
    }
    return start + (BLOCK_PREFIX.find(lineAt(text, start))?.value?.length ?: 0)
}

/** Closes or hides the unfinished emphasis, code, link or tag at the end of [text]. */
internal fun completeInline(text: String): String = InlineCompleter(text.trimEnd().replace(PARTIAL_TAG, "")).run()

private class InlineCompleter(private var text: String) {
    private class Opener(val marker: Char, val start: Int, var length: Int)

    private val openers = mutableListOf<Opener>()
    private var position = 0

    fun run(): String {
        while (position < text.length) {
            when (text[position]) {
                '\\' -> if (position == text.lastIndex) cut(position) else position += 2
                '`' -> code()
                '[' -> link()
                '*', '_', '~' -> emphasis()
                else -> position++
            }
        }
        return close()
    }

    private fun cut(end: Int) {
        text = text.substring(0, end)
        position = end
    }

    private fun code() {
        val end = codeSpanEnd(text, position)
        if (end != null) {
            position = end
            return
        }
        val opened = runEnd(text, position)
        val content = text.substring(opened).trimEnd('`').trimEnd()
        if (content.isEmpty()) {
            cut(position)
        } else {
            text = text.substring(0, opened) + content + text.substring(position, opened)
            position = text.length
        }
    }

    /** Shows the text of a link whose address has not fully arrived. */
    private fun link() {
        val textEnd = closing(position, '[', ']')
        val next = textEnd?.let { text.getOrNull(it + 1) }
        val targetEnd = when (next) {
            '(' -> closing(textEnd + 1, '(', ')')
            '[' -> closing(textEnd + 1, '[', ']')
            else -> null
        }
        when {
            targetEnd != null -> position = targetEnd + 1
            textEnd != null && next != null && next != '(' && next != '[' -> position++
            else -> {
                val label = text.substring(position + 1, textEnd ?: text.length)
                val start = if (text.getOrNull(position - 1) == '!') position - 1 else position
                text = (text.substring(0, start) + label).trimEnd()
                position = minOf(start, text.length)
            }
        }
    }

    private fun closing(start: Int, open: Char, close: Char): Int? {
        var depth = 0
        var index = start
        while (index < text.length) {
            when (text[index]) {
                '\\' -> index++
                open -> depth++
                close -> if (--depth == 0) return index
            }
            index++
        }
        return null
    }

    private fun emphasis() {
        val marker = text[position]
        val end = runEnd(text, position)
        val before = text.getOrNull(position - 1)
        val after = text.getOrNull(end)
        val length = end - position
        val isDelimiter = marker != '~' || length == STRIKE_LENGTH
        val closes = before != null && !before.isWhitespace()
        when {
            // A marker at the very end is either closing something or about to open it.
            after == null -> {
                cut(position)
                return
            }
            isDelimiter && closes && closeOpeners(marker, length) -> Unit
            isDelimiter && !after.isWhitespace() && before?.isLetterOrDigit() != true -> openers += Opener(marker, position, length)
        }
        position = end
    }

    private fun closeOpeners(marker: Char, length: Int): Boolean {
        var remaining = length
        while (remaining > 0) {
            val index = openers.indexOfLast { it.marker == marker }
            if (index < 0) break
            val opener = openers[index]
            openers.subList(index + 1, openers.size).clear()
            val closed = minOf(opener.length, remaining)
            opener.length -= closed
            remaining -= closed
            if (opener.length == 0) openers.removeAt(index)
        }
        return remaining < length
    }

    private fun close(): String {
        var visible = text.trimEnd()
        while (openers.isNotEmpty() && openers.last().let { it.start + it.length >= visible.length }) {
            visible = visible.substring(0, minOf(openers.removeAt(openers.lastIndex).start, visible.length)).trimEnd()
        }
        return visible + openers.asReversed().joinToString("") { it.marker.toString().repeat(it.length) }
    }
}
