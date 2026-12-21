package app.kinetic.workout.ui.screens.assistant

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.TextLinkStyles
import org.intellij.markdown.IElementType
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.findChildOfType
import org.intellij.markdown.ast.getTextInNode
import org.intellij.markdown.ast.impl.ListCompositeNode
import org.intellij.markdown.flavours.gfm.GFMElementTypes
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.flavours.gfm.GFMTokenTypes
import org.intellij.markdown.flavours.gfm.StrikeThroughDelimiterParser
import org.intellij.markdown.parser.MarkdownParser
import org.intellij.markdown.parser.sequentialparsers.EmphasisLikeParser
import org.intellij.markdown.parser.sequentialparsers.SequentialParserManager
import org.intellij.markdown.parser.sequentialparsers.impl.AutolinkParser
import org.intellij.markdown.parser.sequentialparsers.impl.BacktickParser
import org.intellij.markdown.parser.sequentialparsers.impl.EmphStrongDelimiterParser
import org.intellij.markdown.parser.sequentialparsers.impl.ImageParser
import org.intellij.markdown.parser.sequentialparsers.impl.InlineLinkParser
import org.intellij.markdown.parser.sequentialparsers.impl.ReferenceLinkParser

/** Longer text above `---` is a paragraph followed by a rule, not a heading. */
private const val MAX_UNDERLINED_HEADING = 60

private val HEADING_LEVELS = listOf(
    MarkdownElementTypes.ATX_1,
    MarkdownElementTypes.ATX_2,
    MarkdownElementTypes.ATX_3,
    MarkdownElementTypes.ATX_4,
    MarkdownElementTypes.ATX_5,
    MarkdownElementTypes.ATX_6,
).withIndex().associate { (index, type) -> type to index + 1 }

/** Markers whose meaning is already carried by the node that contains them. */
private val STRUCTURAL_TOKENS = setOf(
    MarkdownTokenTypes.EOL,
    MarkdownTokenTypes.WHITE_SPACE,
    MarkdownTokenTypes.BLOCK_QUOTE,
    MarkdownTokenTypes.LIST_BULLET,
    MarkdownTokenTypes.LIST_NUMBER,
    GFMTokenTypes.CHECK_BOX,
)
private val HTML_COMMENT = Regex("""<!--[\s\S]*?(?:-->|$)""")
private val HTML_LIST_ITEM = Regex("""\s*<li\b[^>]*>\s*""", RegexOption.IGNORE_CASE)
private val HTML_HEADING = Regex("""<h[1-6]\b[^>]*>""", RegexOption.IGNORE_CASE)
private val HTML_LAYOUT = Regex(
    """</?(?:p|div|span|section|article|details|summary|center|ul|ol|li|h[1-6]|table|thead|tbody|tr|td|th|pre|blockquote|figure|figcaption|hr)\b[^>]*>""",
    RegexOption.IGNORE_CASE,
)

/** GitHub-flavoured Markdown without `$` maths, which mistakes prices for formulas. */
private object ReplyFlavour : GFMFlavourDescriptor() {
    override val sequentialParserManager = object : SequentialParserManager() {
        override fun getParserSequence() = listOf(
            AutolinkParser(listOf(MarkdownTokenTypes.AUTOLINK, GFMTokenTypes.GFM_AUTOLINK)),
            BacktickParser(),
            ImageParser(),
            InlineLinkParser(),
            ReferenceLinkParser(),
            EmphasisLikeParser(EmphStrongDelimiterParser(), StrikeThroughDelimiterParser()),
        )
    }
}

/** How links look and what tapping one does. */
@Immutable
internal class MarkdownLinks(val styles: TextLinkStyles? = null, val listener: LinkInteractionListener? = null)

/** Turns the source of one top-level block into nodes ready to draw. */
internal class MarkdownBlockParser(private val links: MarkdownLinks = MarkdownLinks()) {
    // Without assertions the parser falls back to plain text instead of throwing on odd input.
    private val parser = MarkdownParser(ReplyFlavour, assertionsEnabled = false)

    /** Parses [source]. Link definitions nothing has [referenced] are shown, so no text goes missing. */
    fun parse(source: String, definitions: Map<String, String> = emptyMap(), referenced: Set<String> = emptySet()): MarkdownBlock {
        val context = ParseContext(links, definitions, referenced)
        val nodes = if (isNestedTooDeeply(source)) null else runCatching { blocks(repairBlock(source), context) }.getOrNull()
        val isEmpty = nodes.isNullOrEmpty() && context.found.isEmpty() && source.replace(HTML_COMMENT, "").replace(HTML_LAYOUT, "").isNotBlank()
        return MarkdownBlock(
            source = source,
            nodes = if (isEmpty) listOf(MarkdownNode.Paragraph(AnnotatedString(source.trim()))) else nodes.orEmpty(),
            definitions = context.found,
            links = context.used,
        )
    }

    private fun blocks(content: String, context: ParseContext): List<MarkdownNode> {
        val tree = parser.buildMarkdownTreeFromString(content)
        return BlockBuilder(content, context).build(tree)
    }

    private inner class BlockBuilder(private val content: String, private val context: ParseContext) {
        fun build(tree: ASTNode): List<MarkdownNode> {
            collectReferences(tree)
            return children(tree)
        }

        /** Definitions apply to the text before them too, so they are gathered first. */
        private fun collectReferences(node: ASTNode) {
            when (node.type) {
                MarkdownElementTypes.LINK_DEFINITION -> {
                    val url = node.findChildOfType(MarkdownElementTypes.LINK_DESTINATION)?.text().orEmpty()
                    context.found.getOrPut(label(node)) { url }
                }
                MarkdownElementTypes.FULL_REFERENCE_LINK, MarkdownElementTypes.SHORT_REFERENCE_LINK -> context.used[label(node)] = null
                else -> Unit
            }
            node.children.forEach(::collectReferences)
        }

        private fun label(node: ASTNode) = normaliseLabel(node.findChildOfType(MarkdownElementTypes.LINK_LABEL)?.text().orEmpty())

        private fun children(parent: ASTNode): List<MarkdownNode> = parent.children.flatMap(::node)

        private fun node(node: ASTNode): List<MarkdownNode> = when (node.type) {
            in STRUCTURAL_TOKENS -> emptyList()
            in HEADING_LEVELS -> heading(HEADING_LEVELS.getValue(node.type), node.findChildOfType(MarkdownTokenTypes.ATX_CONTENT))
            MarkdownElementTypes.PARAGRAPH -> paragraph(inline(node))
            MarkdownElementTypes.SETEXT_1 -> heading(1, node.findChildOfType(MarkdownTokenTypes.SETEXT_CONTENT))
            MarkdownElementTypes.SETEXT_2 -> underlined(node)
            MarkdownElementTypes.ORDERED_LIST, MarkdownElementTypes.UNORDERED_LIST -> listOf(items(node))
            MarkdownElementTypes.BLOCK_QUOTE -> children(node).let { if (it.isEmpty()) it else listOf(MarkdownNode.Quote(it)) }
            MarkdownElementTypes.CODE_FENCE -> listOf(fencedCode(node))
            MarkdownElementTypes.CODE_BLOCK -> listOf(MarkdownNode.Code(node.text().trimIndent(), language = null))
            MarkdownElementTypes.HTML_BLOCK -> html(node)
            MarkdownElementTypes.LINK_DEFINITION -> definition(node)
            MarkdownTokenTypes.HORIZONTAL_RULE -> listOf(MarkdownNode.Rule)
            GFMElementTypes.TABLE -> listOf(table(node))
            else -> paragraph(AnnotatedString(node.text().trim()))
        }

        private fun ASTNode.text(): String = getTextInNode(content).toString()

        private fun inline(node: ASTNode, inTable: Boolean = false): AnnotatedString =
            MarkdownInlineBuilder(content, context, inTable).build(node.children)

        private fun paragraph(text: AnnotatedString): List<MarkdownNode> =
            if (text.isBlank()) emptyList() else listOf(MarkdownNode.Paragraph(text))

        private fun heading(level: Int, title: ASTNode?): List<MarkdownNode> {
            val text = title?.let { inline(it) } ?: return emptyList()
            return if (text.isBlank()) emptyList() else listOf(MarkdownNode.Heading(level, text))
        }

        private fun underlined(node: ASTNode): List<MarkdownNode> {
            val text = node.findChildOfType(MarkdownTokenTypes.SETEXT_CONTENT)?.let { inline(it) } ?: return emptyList()
            val isTitle = text.length <= MAX_UNDERLINED_HEADING && '\n' !in text.text
            return if (isTitle) listOf(MarkdownNode.Heading(2, text)) else paragraph(text) + MarkdownNode.Rule
        }

        private fun items(list: ASTNode): MarkdownNode {
            val ordered = list.type == MarkdownElementTypes.ORDERED_LIST
            val nodes = list.children.filter { it.type == MarkdownElementTypes.LIST_ITEM }
            val firstMarker = nodes.firstOrNull()?.findChildOfType(MarkdownTokenTypes.LIST_NUMBER)?.text()?.trim().orEmpty()
            val firstNumber = firstMarker.dropLast(1).toIntOrNull() ?: 1
            val delimiter = firstMarker.lastOrNull() ?: '.'
            return MarkdownNode.Items(
                items = nodes.mapIndexed { index, item ->
                    MarkdownNode.Item(
                        number = if (ordered) "${firstNumber + index}$delimiter" else null,
                        checked = item.findChildOfType(GFMTokenTypes.CHECK_BOX)?.text()?.contains('x', ignoreCase = true),
                        children = children(item),
                    )
                },
                ordered = ordered,
                loose = (list as? ListCompositeNode)?.loose == true,
            )
        }

        private fun fencedCode(node: ASTNode): MarkdownNode {
            val firstLine = node.children.indexOfFirst { it.type == MarkdownTokenTypes.EOL } + 1
            val text = if (firstLine == 0) "" else codeLines(node.children.drop(firstLine))
            val language = node.findChildOfType(MarkdownTokenTypes.FENCE_LANG)?.text()?.trim()?.substringBefore(' ')
            return MarkdownNode.Code(text, language?.takeIf { it.isNotEmpty() })
        }

        private fun codeLines(tokens: List<ASTNode>): String = tokens.joinToString("") { token ->
            when (token.type) {
                MarkdownTokenTypes.CODE_FENCE_CONTENT -> token.text()
                MarkdownTokenTypes.EOL -> "\n"
                else -> ""
            }
        }.removeSuffix("\n")

        private fun html(node: ASTNode): List<MarkdownNode> {
            val source = linesOf(node, MarkdownTokenTypes.HTML_BLOCK_CONTENT)
            val text = source
                .replace(HTML_COMMENT, "")
                .replace(HTML_LIST_ITEM, "\n- ")
                .replace(HTML_HEADING, "\n### ")
                .replace(HTML_LAYOUT, "")
                .lines().joinToString("\n") { it.trim() }
            // Only the layout tags are dropped; what they wrap is Markdown again.
            return if (text.length < source.length) {
                blocks(text, context)
            } else {
                val tree = parser.parseInline(MarkdownElementTypes.PARAGRAPH, source, 0, source.length)
                paragraph(MarkdownInlineBuilder(source, context).build(tree.children))
            }
        }

        private fun linesOf(node: ASTNode, type: IElementType): String =
            node.children.filter { it.type == type }.joinToString("\n") { it.text() }

        private fun definition(node: ASTNode): List<MarkdownNode> {
            val label = label(node)
            if (label in context.referenced || label in context.used) return emptyList()
            val source = node.text().replaceFirst("]:", "\\]:").replaceFirst("[", "\\[")
            val tree = parser.parseInline(MarkdownElementTypes.PARAGRAPH, source, 0, source.length)
            return paragraph(MarkdownInlineBuilder(source, context).build(tree.children))
        }

        private fun table(node: ASTNode): MarkdownNode {
            val separator = node.children.firstOrNull { it.type == GFMTokenTypes.TABLE_SEPARATOR }?.text().orEmpty()
            val alignments = tableCells(separator.trim()).map { cell ->
                val marker = cell.trim()
                when {
                    marker.length > 1 && marker.startsWith(':') && marker.endsWith(':') -> ColumnAlignment.Center
                    marker.endsWith(':') -> ColumnAlignment.End
                    marker.startsWith(':') -> ColumnAlignment.Start
                    else -> null
                }
            }
            val header = node.findChildOfType(GFMElementTypes.HEADER)?.let(::cells).orEmpty()
            val rows = node.children.filter { it.type == GFMElementTypes.ROW }.map(::cells)
            val columns = maxOf(header.size, rows.maxOfOrNull { it.size } ?: 0)
            return MarkdownNode.Table(
                alignments = List(columns) { column ->
                    alignments.getOrNull(column) ?: if (column > 0 && isNumericColumn(rows, column)) ColumnAlignment.End else ColumnAlignment.Start
                },
                header = header,
                rows = rows,
            )
        }

        /** Cells of a row, including any beyond the header's columns, which the parser sets aside. */
        private fun cells(row: ASTNode): List<AnnotatedString> = row.children.flatMap { child ->
            when {
                child.type == GFMTokenTypes.CELL -> listOf(inline(child, inTable = true))
                child.type == GFMTokenTypes.TABLE_SEPARATOR && child.text().any { it != '|' && !it.isWhitespace() } ->
                    tableCells(child.text().trim()).map { cell ->
                        val tree = parser.parseInline(GFMTokenTypes.CELL, cell, 0, cell.length)
                        MarkdownInlineBuilder(cell, context, inTable = true).build(tree.children)
                    }
                else -> emptyList()
            }
        }
    }
}

/** Link references of the block being parsed. */
internal class ParseContext(val links: MarkdownLinks, private val definitions: Map<String, String>, val referenced: Set<String>) {
    /** Definitions found in this block, by label. */
    val found = mutableMapOf<String, String>()

    /** Labels this block refers to and what they resolved to. */
    val used = mutableMapOf<String, String?>()

    fun resolve(label: String): String? {
        val key = normaliseLabel(label)
        return (definitions[key] ?: found[key]).also { used[key] = it }
    }
}
