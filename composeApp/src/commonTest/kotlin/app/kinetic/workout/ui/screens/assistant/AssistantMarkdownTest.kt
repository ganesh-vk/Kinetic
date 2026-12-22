package app.kinetic.workout.ui.screens.assistant

import kotlin.test.Test
import kotlin.test.assertEquals

class AssistantMarkdownTest {
    private fun splitMarkdownBlocks(text: String): List<String> = markdownBlockRanges(text).map(text::substring)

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
    fun `nested bullet levels cycle markers`() {
        assertEquals(listOf("•", "◦", "▪", "•"), (0..3).map(::bulletMarker))
    }

    @Test
    fun `nested mixed lists stay in one block`() {
        val list = "1. Push\n   - Bench\n     - Paused\n\n2. Pull\n   - Row"

        assertEquals(listOf("## Week", list, "> Rest well"), splitMarkdownBlocks("## Week\n\n$list\n\n> Rest well"))
    }

    @Test
    fun `only a matching fence ends a code block`() {
        val longFence = "````\n```\n\ninner\n```\n````"
        val tildes = "~~~\n```\n\ncode\n~~~"

        assertEquals(listOf(longFence, "After"), splitMarkdownBlocks("$longFence\n\nAfter"))
        assertEquals(listOf(tildes, "After"), splitMarkdownBlocks("$tildes\n\nAfter"))
        assertEquals(listOf("Use ``` to start", "a block"), splitMarkdownBlocks("Use ``` to start\n\na block"))
    }

    @Test
    fun `fence opened on a list marker line keeps its blank lines`() {
        val list = "- ```\n  a\n\n  b\n  ```"

        assertEquals(listOf(list, "After"), splitMarkdownBlocks("$list\n\nAfter"))
    }

    @Test
    fun `table widths fill the space then wrap then scroll`() {
        assertEquals(listOf(100, 200), tableColumnWidths(listOf(50, 100), listOf(40, 40), available = 300, widest = 240))
        assertEquals(listOf(220, 80), tableColumnWidths(listOf(400, 80), listOf(100, 80), available = 300, widest = 240))
        assertEquals(listOf(240, 150, 100), tableColumnWidths(listOf(400, 150, 100), listOf(120, 150, 100), available = 300, widest = 240))
        assertEquals(301, tableColumnWidths(listOf(33, 33, 34), listOf(33, 33, 34), available = 301, widest = 240).sum())
        assertEquals(emptyList(), tableColumnWidths(emptyList(), emptyList(), available = 300, widest = 240))
    }
}
