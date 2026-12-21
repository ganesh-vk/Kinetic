package app.kinetic.workout.ui.screens.assistant

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class AssistantMarkdownDocumentTest {
    private fun render(text: String): List<MarkdownNode> =
        MarkdownDocument(MarkdownBlockParser()).update(text, streaming = false).flatMap { it.nodes }

    private inline fun <reified T : MarkdownNode> single(text: String): T = assertIs<T>(render(text).single())

    private fun paragraph(text: String): AnnotatedString = single<MarkdownNode.Paragraph>(text).text

    private fun AnnotatedString.bold(): List<String> =
        spanStyles.filter { it.item.fontWeight == FontWeight.SemiBold }.map { text.substring(it.start, it.end) }

    private fun AnnotatedString.italic(): List<String> =
        spanStyles.filter { it.item.fontStyle == FontStyle.Italic }.map { text.substring(it.start, it.end) }

    private fun AnnotatedString.code(): List<String> =
        getStringAnnotations(INLINE_CODE_TAG, 0, length).map { text.substring(it.start, it.end) }

    private fun AnnotatedString.links(): List<Pair<String, String>> =
        getLinkAnnotations(0, length).map { text.substring(it.start, it.end) to (it.item as LinkAnnotation.Url).url }

    private fun textOf(nodes: List<MarkdownNode>): String = nodes.joinToString("\n") { node ->
        when (node) {
            is MarkdownNode.Paragraph -> node.text.text
            is MarkdownNode.Heading -> node.text.text
            is MarkdownNode.Code -> node.text
            is MarkdownNode.Quote -> textOf(node.children)
            is MarkdownNode.Items -> node.items.joinToString("\n") { "${it.number.orEmpty()} ${textOf(it.children)}" }
            is MarkdownNode.Table -> (listOf(node.header) + node.rows).joinToString("\n") { row -> row.joinToString("|") { it.text } }
            MarkdownNode.Rule -> ""
        }
    }

    @Test
    fun `literal symbols survive`() {
        listOf(
            "~8 reps, 3~5 sets, 8~10 reps",
            "It costs \$20 or \$30, not \$40",
            "5 * 3 and 3*8 and 3*8*80 kg",
            "snake_case_name and R&D",
            "Aim for <weight> x <reps>",
            "x < 5 > y [optional] (a) \"b\" 'c' ! :",
            "2**3 and 4**5",
            "Unclosed **bold and `code",
        ).forEach { assertEquals(it, paragraph(it).text) }
    }

    @Test
    fun `emphasis code and entities are styled without extra characters`() {
        val text = paragraph("**Bold** *it* ~~old~~ `RPE 8` 5&nbsp;kg &amp; \\*x\\* &#128170; `a &amp; b`")

        assertEquals("Bold it old RPE 8 5\u00A0kg & *x* 💪 a &amp; b", text.text)
        assertEquals(listOf("Bold"), text.bold())
        assertEquals(listOf("it"), text.italic())
        assertEquals(listOf("RPE 8", "a &amp; b"), text.code())
    }

    @Test
    fun `bold lead-ins work without a following space`() {
        val text = paragraph("**Rest:**90s and **Reps:**8")

        assertEquals("Rest:90s and Reps:8", text.text)
        assertEquals(listOf("Rest:", "Reps:"), text.bold())
    }

    @Test
    fun `line breaks are kept`() {
        assertEquals("Sets: 3\nReps: 8\nRest\nnow", paragraph("Sets: 3\nReps: 8  \nRest<br>now").text)
    }

    @Test
    fun `only safe links are tappable and images become links`() {
        val text = paragraph(
            "[a](https://a.com) [m](mailto:x@y.z) [bad](javascript:alert) [file](file:///x) ![alt](https://a.com/i.png) ![](https://b.com/i.png) www.c.com",
        )

        assertEquals("a m bad file alt https://b.com/i.png www.c.com", text.text)
        assertEquals(
            listOf(
                "a" to "https://a.com",
                "m" to "mailto:x@y.z",
                "alt" to "https://a.com/i.png",
                "https://b.com/i.png" to "https://b.com/i.png",
                "www.c.com" to "https://www.c.com",
            ),
            text.links(),
        )
        assertNull(safeUrl("intent://x"))
        assertNull(safeUrl("https://"))
        assertEquals("HTTPS://A.com", safeUrl("<HTTPS://A.com>"))
    }

    @Test
    fun `references resolve across blocks and unused definitions stay visible`() {
        val nodes = render("See [the review][R1] and [r1] or [none].\n\n[r1]: https://a.com 'T'\n[2]: https://b.com")

        val text = assertIs<MarkdownNode.Paragraph>(nodes.first()).text
        assertEquals("See the review and r1 or [none].", text.text)
        assertEquals(listOf("the review" to "https://a.com", "r1" to "https://a.com"), text.links())
        assertEquals("[2]: https://b.com", assertIs<MarkdownNode.Paragraph>(nodes[1]).text.text)
        assertEquals(2, nodes.size)
    }

    @Test
    fun `lists keep numbers tasks nesting and looseness`() {
        val ordered = single<MarkdownNode.Items>("9. nine\n10. ten\n    - [x] done\n    - [ ] open")
        assertEquals(listOf<String?>("9.", "10."), ordered.items.map { it.number })
        val tasks = assertIs<MarkdownNode.Items>(ordered.items[1].children[1])
        assertEquals(listOf<Boolean?>(true, false), tasks.items.map { it.checked })
        assertEquals(listOf<String?>(null, null), tasks.items.map { it.number })
        assertEquals(false, ordered.loose)
        assertEquals(true, single<MarkdownNode.Items>("- a\n\n- b").loose)
    }

    @Test
    fun `headings and rules`() {
        assertEquals(MarkdownNode.Heading(2, AnnotatedString("Title")), single("## Title ##"))
        assertEquals("#", paragraph("#").text)
        val long = "A sentence that is clearly far too long to have been meant as a section heading."
        assertEquals(listOf(MarkdownNode.Paragraph(AnnotatedString(long)), MarkdownNode.Rule), render("$long\n---"))
    }

    @Test
    fun `code blocks keep their text exactly`() {
        assertEquals(MarkdownNode.Code("a\n\n  b ```", "text"), single("````text\na\n\n  b ```\n````"))
        assertEquals(MarkdownNode.Code("x **y** \$1", null), single("~~~\nx **y** \$1\n~~~"))
        assertEquals(MarkdownNode.Code("open\n\nend", "py"), single("```py\nopen\n\nend"))
    }

    @Test
    fun `code in a list survives a badly indented fence`() {
        val nodes = render("1. Do\n   ```\nls\n```\n2. Next")

        val items = assertIs<MarkdownNode.Items>(nodes.single()).items
        assertEquals(MarkdownNode.Code("ls", null), items[0].children[1])
        assertEquals("Next", textOf(items[1].children))
    }

    @Test
    fun `tables align columns and never drop cells`() {
        val table = single<MarkdownNode.Table>(
            "| Lift | Sets | Load | Note |\n|:--|:-:|---|---|\n| Row | 3 | ~80 kg | a \\| b `c\\|d` |\n| Dip | 2 | BW | x<br>y | extra |",
        )

        assertEquals(
            listOf(ColumnAlignment.Start, ColumnAlignment.Center, ColumnAlignment.End, ColumnAlignment.Start, ColumnAlignment.Start),
            table.alignments,
        )
        assertEquals(listOf("Row", "3", "~80 kg", "a | b c|d"), table.rows[0].map { it.text })
        assertEquals(listOf("Dip", "2", "BW", "x\ny", "extra"), table.rows[1].map { it.text })
    }

    @Test
    fun `tables survive a wrong separator and text right above`() {
        val nodes = render("Plan:\n| A | B | C |\n|---|---|\n| 1 | 2 | 3 |")

        assertEquals("Plan:", assertIs<MarkdownNode.Paragraph>(nodes[0]).text.text)
        assertEquals(3, assertIs<MarkdownNode.Table>(nodes[1]).header.size)
    }

    @Test
    fun `numeric columns are recognised only when every value is numeric`() {
        fun numeric(vararg values: String) = isNumericColumn(values.map { listOf(AnnotatedString(it)) }, 0)

        assertTrue(numeric("3", "8–10", "3×8", "47.5 kg", "~80%", "\$20", "—", "BW", "8–"))
        assertEquals(false, numeric("3", "to failure"))
        assertEquals(false, numeric("—", ""))
    }

    @Test
    fun `table rows are described with their headers`() {
        val header = listOf("Lift", "Sets", "").map(::AnnotatedString)

        assertEquals("Lift: Squat, note", describeRow(header, listOf("Squat", "", "note").map(::AnnotatedString)))
    }

    @Test
    fun `html is unwrapped rather than lost`() {
        assertEquals("More\nHidden text", textOf(render("<details><summary>More</summary>\n\nHidden **text**\n\n</details>")))
        assertEquals("H2O and m2", paragraph("H<sub>2</sub>O and m<sup>2</sup>").text)
        assertEquals("a\n b", textOf(render("<div>a</div>\n<ul><li>b</li></ul>")))
        assertEquals("<weight> x 5", paragraph("<weight> x 5").text)
        assertEquals(emptyList(), render("<!-- note -->"))
    }

    @Test
    fun `quotes keep nested order`() {
        val quote = single<MarkdownNode.Quote>("> a\n>\n> > b\n>\n> c")

        assertEquals("a\nb\nc", textOf(listOf(quote)))
    }

    @Test
    fun `odd and huge input never throws or disappears`() {
        val inputs = listOf(
            "> ".repeat(2_000) + "deep",
            (0..150).joinToString("\n") { "  ".repeat(it) + "- level" },
            "*a ".repeat(3_000), "[".repeat(500), "a **".repeat(2_000), "word ".repeat(20_000), "x".repeat(20_000),
            "|".repeat(500), "| a |\n|---|\n" + "| b |\n".repeat(500), "```", "~~~~", "$$", "\\", "\\(", "&#0;", "&#x110000;", "\u0000", "- ", "1.",
            "<", "</", "<!--", "[]()", "![]()", "[a]: b", "~~", "a\r\nb\rc",
        )
        inputs.forEach { input ->
            val shown = textOf(render(input)).isNotBlank()
            assertTrue(shown || input == "```" || input == "~~~~" || input == "<!--" || input == "- " || input == "1.", "lost: ${input.take(20)}")
            MarkdownDocument(MarkdownBlockParser()).update(input, streaming = true)
        }
        assertEquals(emptyList(), render(""))
        assertEquals(emptyList(), render(" \n\n "))
    }

    @Test
    fun `sample streamed one character at a time ends equal and keeps finished blocks`() {
        val sample = ASSISTANT_MARKDOWN_SAMPLE
        val document = MarkdownDocument(MarkdownBlockParser())
        var previous = emptyList<MarkdownBlock>()
        for (length in 1..sample.length) {
            val current = document.update(sample.substring(0, length), streaming = true)
            // Everything but the last two blocks is final, unless a link definition has just arrived.
            if (previous.flatMap { it.definitions.keys } == current.flatMap { it.definitions.keys }) {
                previous.dropLast(2).forEachIndexed { index, block -> assertSame(block, current[index], "block $index at $length") }
            }
            previous = current
        }

        val finished = document.update(sample, streaming = false)
        val fresh = MarkdownDocument(MarkdownBlockParser()).update(sample, streaming = false)
        assertEquals(fresh.map { it.nodes }, finished.map { it.nodes })
        previous.dropLast(1).forEachIndexed { index, block -> assertSame(block, finished[index]) }
    }

    @Test
    fun `streaming never flashes raw markers`() {
        val text = "Do **three sets** of *slow* `reps` with [a guide](https://a.com/x) and ~~no~~ rest.\n\n- **Row:** 3\n- Dip\n\n## Next\n\n| A | B |\n|---|---|\n| **1** | 2 |"
        val document = MarkdownDocument(MarkdownBlockParser())
        for (length in 1..text.length) {
            val shown = textOf(document.update(text.substring(0, length), streaming = true).flatMap { it.nodes })
            assertTrue(shown.none { it in "*`[]#~" } && "http" !in shown && "--" !in shown, "at $length: $shown")
        }
    }

    @Test
    fun `replaced text is parsed again`() {
        val document = MarkdownDocument(MarkdownBlockParser())
        val first = document.update("One\n\nTwo\n\nThree", streaming = false)
        val second = document.update("Uno\n\nTwo\n\nThree", streaming = false)

        assertNotSame(first[0], second[0])
        assertEquals(listOf("Uno", "Two", "Three"), second.map { textOf(it.nodes) })
        assertContains(textOf(document.update("Short", streaming = false).flatMap { it.nodes }), "Short")
    }
}
