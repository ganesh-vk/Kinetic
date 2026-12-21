package app.kinetic.workout.ui.screens.assistant

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.em
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.findChildOfType
import org.intellij.markdown.ast.getTextInNode
import org.intellij.markdown.flavours.gfm.GFMElementTypes
import org.intellij.markdown.flavours.gfm.GFMTokenTypes
import org.intellij.markdown.html.entities.Entities

/** Marks inline code so its background can be painted behind the text. */
internal const val INLINE_CODE_TAG = "code"

private const val HEX = 16
private const val MAX_BMP = 0xFFFF
private const val MAX_CODE_POINT = 0x10FFFF
private const val SURROGATE_BASE = 0x10000
private const val SURROGATE_SHIFT = 10
private const val SURROGATE_MASK = 0x3FF
private const val EM_DELIMITER = 1
private const val STRONG_DELIMITER = 2

private val ESCAPE_OR_ENTITY = Regex("""\\([!-/:-@\[-`{-~])|&(?:#(\d{1,7})|#[xX]([0-9a-fA-F]{1,6})|([A-Za-z][A-Za-z0-9]{1,31}));""")
private val TAG_NAME = Regex("""^<(/?)([a-zA-Z][a-zA-Z0-9]*)""")
private val SAFE_SCHEMES = listOf("http://", "https://", "mailto:")

private val BOLD = SpanStyle(fontWeight = FontWeight.SemiBold)
private val ITALIC = SpanStyle(fontStyle = FontStyle.Italic)
private val STRUCK = SpanStyle(textDecoration = TextDecoration.LineThrough)
private val CODE = SpanStyle(fontFamily = FontFamily.Monospace, fontSize = 0.9.em)
private val HTML_STYLES = mapOf(
    "b" to BOLD,
    "strong" to BOLD,
    "i" to ITALIC,
    "em" to ITALIC,
    "s" to STRUCK,
    "del" to STRUCK,
    "u" to SpanStyle(textDecoration = TextDecoration.Underline),
    "code" to CODE,
    "sup" to SpanStyle(baselineShift = BaselineShift.Superscript, fontSize = 0.75.em),
    "sub" to SpanStyle(baselineShift = BaselineShift.Subscript, fontSize = 0.75.em),
)

/** Tags that carry no meaning in a chat reply; any other tag, such as `<weight>`, is shown as written. */
private val IGNORED_TAGS = setOf("p", "div", "span", "small", "mark", "kbd", "font", "center", "details", "summary", "a")

/** [destination] as a link that is safe to open, or null for any scheme but web and mail addresses. */
internal fun safeUrl(destination: String): String? {
    val url = destination.trim().removeSurrounding("<", ">").replace(" ", "%20")
    val absolute = if (url.startsWith("www.", ignoreCase = true)) "https://$url" else url
    return absolute.takeIf { SAFE_SCHEMES.any { scheme -> it.length > scheme.length && it.startsWith(scheme, ignoreCase = true) } }
}

/** Resolves backslash escapes and HTML entities. */
internal fun unescapeMarkdown(text: String): String {
    if ('\\' !in text && '&' !in text) return text
    return ESCAPE_OR_ENTITY.replace(text) { match ->
        val (escaped, decimal, hex, name) = match.destructured
        val codePoint = when {
            escaped.isNotEmpty() -> return@replace escaped
            decimal.isNotEmpty() -> decimal.toInt()
            hex.isNotEmpty() -> hex.toInt(HEX)
            name.isNotEmpty() -> Entities.map["&$name;"]
            else -> null
        }
        codePoint?.let(::characters) ?: match.value
    }
}

private fun characters(codePoint: Int): String? = when (codePoint) {
    in 1..MAX_BMP -> codePoint.toChar().toString()
    in SURROGATE_BASE..MAX_CODE_POINT -> {
        val offset = codePoint - SURROGATE_BASE
        charArrayOf(
            Char.MIN_HIGH_SURROGATE + (offset shr SURROGATE_SHIFT),
            Char.MIN_LOW_SURROGATE + (offset and SURROGATE_MASK),
        ).concatToString()
    }
    else -> null
}

/** Styles the inline content of one paragraph, heading or table cell. Anything unrecognised is kept as text. */
internal class MarkdownInlineBuilder(private val content: String, private val context: ParseContext, private val inTable: Boolean = false) {
    private val out = AnnotatedString.Builder()

    /** Source range of plain text not yet written, joined so an escape or entity is never split. */
    private var plainStart = 0
    private var plainEnd = 0
    private var atLineStart = true
    private var inLink = false

    fun build(nodes: List<ASTNode>): AnnotatedString {
        appendAll(nodes)
        flush()
        val result = out.toAnnotatedString()
        return result.subSequence(0, result.text.trimEnd().length)
    }

    private fun appendAll(nodes: List<ASTNode>) {
        val openTags = mutableListOf<String>()
        var index = 0
        while (index < nodes.size) {
            val node = nodes[index]
            val boldEnd = looseBoldEnd(nodes, index)
            if (boldEnd != null) {
                styled(BOLD) { appendAll(nodes.subList(index + STRONG_DELIMITER, boldEnd)) }
                index = boldEnd + STRONG_DELIMITER
                continue
            }
            if (node.type == MarkdownTokenTypes.HTML_TAG) htmlTag(node, openTags) else append(node)
            index++
        }
        flush()
        repeat(openTags.size) { out.pop() }
    }

    private fun append(node: ASTNode) {
        when (node.type) {
            MarkdownElementTypes.EMPH -> delimited(node, ITALIC, EM_DELIMITER)
            MarkdownElementTypes.STRONG -> delimited(node, BOLD, STRONG_DELIMITER)
            GFMElementTypes.STRIKETHROUGH -> delimited(node, STRUCK, STRONG_DELIMITER)
            MarkdownElementTypes.CODE_SPAN -> codeSpan(node)
            MarkdownElementTypes.INLINE_LINK -> inlineLink(node)
            MarkdownElementTypes.IMAGE -> image(node)
            MarkdownElementTypes.FULL_REFERENCE_LINK, MarkdownElementTypes.SHORT_REFERENCE_LINK -> referenceLink(node)
            MarkdownElementTypes.AUTOLINK, GFMTokenTypes.GFM_AUTOLINK -> autolink(node, prefix = "")
            MarkdownTokenTypes.EMAIL_AUTOLINK -> autolink(node, prefix = "mailto:")
            MarkdownTokenTypes.HARD_LINE_BREAK -> Unit
            MarkdownTokenTypes.EOL -> if (!atLineStart) lineBreak()
            MarkdownTokenTypes.WHITE_SPACE, MarkdownTokenTypes.BLOCK_QUOTE -> if (!atLineStart) plain(node)
            else -> if (node.children.isEmpty()) plain(node) else appendAll(node.children)
        }
    }

    private fun source(node: ASTNode): String = node.getTextInNode(content).toString()

    private fun plain(node: ASTNode) {
        if (node.startOffset != plainEnd) {
            flush()
            plainStart = node.startOffset
        }
        plainEnd = node.endOffset
        atLineStart = false
    }

    private fun flush() {
        if (plainEnd > plainStart) out.append(unescapeMarkdown(content.substring(plainStart, plainEnd)))
        plainStart = plainEnd
    }

    /** Models break lines on purpose, so every line break is kept. */
    private fun lineBreak() {
        flush()
        if (out.length > 0) out.append('\n')
        atLineStart = true
    }

    private inline fun styled(style: SpanStyle, body: () -> Unit) {
        flush()
        out.pushStyle(style)
        body()
        flush()
        out.pop()
    }

    private fun delimited(node: ASTNode, style: SpanStyle, delimiter: Int) {
        if (isArithmetic(node, delimiter)) {
            appendAll(node.children)
            return
        }
        styled(style) { appendAll(node.children.subList(delimiter, node.children.size - delimiter)) }
    }

    /** `3*8*80` is a set prescription, not emphasis. */
    private fun isArithmetic(node: ASTNode, delimiter: Int): Boolean =
        content[node.startOffset] == '*' &&
            content.getOrNull(node.startOffset - 1)?.isDigit() == true &&
            content.getOrNull(node.startOffset + delimiter)?.isDigit() == true

    /**
     * End of a `**Rest:**90s` span opening at [index]. CommonMark rejects the closing marker because no
     * space follows the punctuation, which models get wrong often enough to show stray asterisks.
     */
    private fun looseBoldEnd(nodes: List<ASTNode>, index: Int): Int? {
        val first = index + STRONG_DELIMITER
        if (!isBoldMarker(nodes, index) || isSpace(nodes.getOrNull(first)) || isBoldMarker(nodes, first)) return null
        if (content.getOrNull(nodes[index].startOffset - 1)?.isLetterOrDigit() == true) return null
        for (end in first + 1 until nodes.size) {
            if (nodes[end].type == MarkdownTokenTypes.EOL) break
            if (isBoldMarker(nodes, end) && !isSpace(nodes[end - 1])) return end
        }
        return null
    }

    private fun isBoldMarker(nodes: List<ASTNode>, index: Int): Boolean = isAsterisk(nodes.getOrNull(index)) && isAsterisk(nodes.getOrNull(index + 1))

    private fun isAsterisk(node: ASTNode?): Boolean = node?.type == MarkdownTokenTypes.EMPH && content[node.startOffset] == '*'

    private fun isSpace(node: ASTNode?): Boolean = node == null || node.type == MarkdownTokenTypes.WHITE_SPACE || node.type == MarkdownTokenTypes.EOL

    private fun codeSpan(node: ASTNode) {
        val text = content.substring(node.children.first().endOffset, node.children.last().startOffset).replace('\n', ' ')
        val padded = text.length > 1 && text.startsWith(' ') && text.endsWith(' ') && text.isNotBlank()
        val code = if (padded) text.substring(1, text.length - 1) else text
        styled(CODE) {
            out.pushStringAnnotation(INLINE_CODE_TAG, "")
            out.append(if (inTable) code.replace("\\|", "|") else code)
            out.pop()
        }
        atLineStart = false
    }

    /** Appends [body] as a link to [url], or as plain text inside another link or when the address is not safe. */
    private inline fun link(url: String?, body: () -> Unit) {
        flush()
        if (url == null || inLink) {
            body()
            flush()
            return
        }
        out.pushLink(LinkAnnotation.Url(url, context.links.styles, context.links.listener))
        inLink = true
        body()
        flush()
        inLink = false
        out.pop()
        atLineStart = false
    }

    private fun destination(link: ASTNode): String {
        val target = link.children.firstOrNull { it.type == MarkdownElementTypes.LINK_DESTINATION || it.type == MarkdownElementTypes.AUTOLINK }
        return target?.let { unescapeMarkdown(source(it)) }.orEmpty()
    }

    private fun inlineLink(node: ASTNode, fallback: String = "") {
        val target = destination(node)
        val label = node.findChildOfType(MarkdownElementTypes.LINK_TEXT)?.children.orEmpty().drop(1).dropLast(1)
        link(safeUrl(target)) {
            if (label.isEmpty()) out.append(target.ifEmpty { fallback }) else appendAll(label)
        }
        atLineStart = false
    }

    /** Remote images are never loaded; the description links to them instead. */
    private fun image(node: ASTNode) {
        when (val target = node.children.lastOrNull()) {
            null -> plain(node)
            else -> if (target.type == MarkdownElementTypes.INLINE_LINK) inlineLink(target, fallback = "Image") else append(target)
        }
    }

    private fun referenceLink(node: ASTNode) {
        val labelNode = node.findChildOfType(MarkdownElementTypes.LINK_LABEL)
        val url = labelNode?.let { context.resolve(source(it)) }
        if (url == null) {
            appendAll(node.children)
            return
        }
        val text = node.findChildOfType(MarkdownElementTypes.LINK_TEXT) ?: labelNode
        link(safeUrl(unescapeMarkdown(url))) { appendAll(text.children.drop(1).dropLast(1)) }
    }

    private fun autolink(node: ASTNode, prefix: String) {
        val address = source(node).removeSurrounding("<", ">")
        link(safeUrl(prefix + unescapeMarkdown(address))) { out.append(unescapeMarkdown(address)) }
        atLineStart = false
    }

    private fun htmlTag(node: ASTNode, openTags: MutableList<String>) {
        val match = TAG_NAME.find(source(node))
        val name = match?.groupValues?.get(2)?.lowercase()
        val closing = match?.groupValues?.get(1) == "/"
        val style = HTML_STYLES[name]
        when {
            // Comments and declarations are not meant to be read.
            name == null || name in IGNORED_TAGS -> flush()
            name == "br" -> lineBreak()
            style == null -> plain(node)
            closing -> if (openTags.lastOrNull() == name) {
                flush()
                out.pop()
                openTags.removeAt(openTags.lastIndex)
            }
            else -> {
                flush()
                out.pushStyle(style)
                openTags += name
            }
        }
    }
}
