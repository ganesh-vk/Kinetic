package app.kinetic.workout.ui.screens.assistant

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.intellij.markdown.flavours.gfm.GFMElementTypes
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.MarkdownParser

class AssistantMarkdownTest {
    @Test
    fun `closed or absent code fences are left unchanged`() {
        val closed = "Try:\n```kotlin\nval x = 1\n```\nDone."

        assertEquals(closed, closeOpenCodeFence(closed))
        assertEquals("Plain **text**", closeOpenCodeFence("Plain **text**"))
        assertEquals("", closeOpenCodeFence(""))
    }

    @Test
    fun `streaming open fence is closed so its last line stays in the block`() {
        assertEquals("```kotlin\nval x = 1\n```", closeOpenCodeFence("```kotlin\nval x = 1"))
        assertEquals("```\n```", closeOpenCodeFence("```"))
    }

    @Test
    fun `indented fences inside list items are counted`() {
        val partial = "- Step\n  ```\n  ls"

        assertEquals("$partial\n```", closeOpenCodeFence(partial))
    }

    @Test
    fun `inline triple backticks mid line do not count as fences`() {
        val text = "Use ``` to start a block."

        assertEquals(text, closeOpenCodeFence(text))
    }

    @Test
    fun `blocks split at blank lines between top level blocks`() {
        val text = "# Title\nIntro line\n\n\nSecond paragraph\n\n---"

        assertEquals(listOf("# Title\nIntro line", "Second paragraph", "---"), splitMarkdownBlocks(text))
    }

    @Test
    fun `blank lines inside code fences do not split`() {
        val fence = "```kotlin\nval a = 1\n\n\nval b = 2\n```"

        assertEquals(listOf("Before", fence, "After"), splitMarkdownBlocks("Before\n\n$fence\n\nAfter"))
    }

    @Test
    fun `open streaming fence keeps its blank lines in the trailing block`() {
        assertEquals(listOf("Intro", "```\nline\n\nmore"), splitMarkdownBlocks("Intro\n\n```\nline\n\nmore"))
    }

    @Test
    fun `tables stay in one block`() {
        val table = "| Day | Plan |\n|---|---|\n| Mon | **Push** |\n| Tue | `Pull` |"

        assertEquals(listOf("Plan:", table, "Done."), splitMarkdownBlocks("Plan:\n\n$table\n\nDone."))
    }

    @Test
    fun `loose ordered list stays in one block so numbering survives`() {
        val list = "1. Warm up\n\n2. Squat\n\n3. Cool down"

        assertEquals(listOf("Steps:", list), splitMarkdownBlocks("Steps:\n\n$list"))
    }

    @Test
    fun `list continuation and nested content stay with their item`() {
        val list = "- Squat\n  lazy detail\n\n  Second paragraph of item\n\n      indented code\n- Bench\n\n  ```\n  5x5\n\n  ```"

        assertEquals(listOf(list, "After"), splitMarkdownBlocks("$list\n\nAfter"))
    }

    @Test
    fun `paragraph after a list starts a new block`() {
        assertEquals(listOf("* a\n* b", "Text", "2. next"), splitMarkdownBlocks("* a\n* b\n\nText\n\n2. next"))
    }

    @Test
    fun `list after a paragraph block is split but emphasis is not a list marker`() {
        assertEquals(listOf("Intro", "- a", "*emphasis*"), splitMarkdownBlocks("Intro\n\n- a\n\n*emphasis*"))
    }

    @Test
    fun `trailing partial block and surrounding blank lines`() {
        assertEquals(listOf("Done", "Par"), splitMarkdownBlocks("\n\nDone\n\nPar"))
        assertEquals(listOf("Done"), splitMarkdownBlocks("Done\n\n"))
        assertEquals(emptyList(), splitMarkdownBlocks(""))
    }

    @Test
    fun `completed blocks keep identical text while the reply streams`() {
        val earlier = splitMarkdownBlocks("First\n\nSec")
        val later = splitMarkdownBlocks("First\n\nSecond line\nmore")

        assertEquals(earlier.first(), later.first())
        assertEquals(2, later.size)
    }

    @Test
    fun `table rows expose header first and one cell node per column`() {
        val text = "| A | B |\n|---|---|\n| 1 | **2** |\n| 3 | 4 |"
        val tree = MarkdownParser(GFMFlavourDescriptor()).buildMarkdownTreeFromString(text)
        val table = tree.children.first { it.type == GFMElementTypes.TABLE }

        val rows = tableRows(table)

        assertEquals(3, rows.size)
        assertEquals(listOf(2, 2, 2), rows.map { it.size })
        assertEquals("A", text.substring(rows[0][0].startOffset, rows[0][0].endOffset).trim())
        assertEquals("**2**", text.substring(rows[1][1].startOffset, rows[1][1].endOffset).trim())
    }

    @Test
    fun `nested bullet levels cycle markers`() {
        assertEquals(listOf("•", "◦", "▪", "•"), (0..3).map(::bulletMarker))
    }

    @Test
    fun `heading blocks are recognised for extra spacing`() {
        assertTrue(startsWithHeading("## Plan\n- Squat"))
        assertTrue(startsWithHeading("#"))
        assertFalse(startsWithHeading("#hashtag"))
        assertFalse(startsWithHeading("Text\n# Later"))
        assertFalse(startsWithHeading("    # indented code"))
    }

    @Test
    fun `nested mixed lists stay in one block`() {
        val list = "1. Push\n   - Bench\n     - Paused\n\n2. Pull\n   - Row"

        assertEquals(listOf("## Week", list, "> Rest well"), splitMarkdownBlocks("## Week\n\n$list\n\n> Rest well"))
    }
}
