package dev.lorenz.glassesreader.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PaginatorTest {
    private val p = Paginator(columnsPerLine = 10, linesPerPage = 2)

    @Test fun chineseWrapsByWidth() {
        val lines = p.wrap("一二三四五六七八九十")
        assertEquals(listOf("一二三四五", "六七八九十"), lines)
    }

    @Test fun latinWrapsAtSpaces() {
        val lines = p.wrap("the quick brown fox jumps")
        assertEquals(listOf("the quick", "brown fox", "jumps"), lines)
    }

    @Test fun longWordIsHardBroken() {
        val lines = p.wrap("Donaudampfschiff")
        assertEquals(listOf("Donaudampf", "schiff"), lines)
    }

    @Test fun closingPunctuationNeverStartsALine() {
        val lines = p.wrap("一二三四五，六七")
        assertTrue(lines.none { it.startsWith("，") }, lines.toString())
        assertEquals("一二三四五，", lines[0])
    }

    @Test fun pagesGroupLines() {
        val pages = p.paginate("一二三四五六七八九十一二三四五六")
        assertEquals(2, pages.size)
        assertEquals("一二三四五\n六七八九十", pages[0])
        assertEquals("一二三四五\n六", pages[1])
    }

    @Test fun mixedTextFits() {
        val wide = Paginator(columnsPerLine = 28, linesPerPage = 4)
        val text = "“Entropy”指系统的无序程度。这里作者用它比喻信息的不确定性：越难预测，信息量越大。"
        for (line in wide.wrap(text)) {
            assertTrue(Paginator.width(line) <= 28 + 2, "too wide: $line")
        }
    }

    @Test fun emptyInputGivesNoPages() {
        assertEquals(emptyList(), p.paginate("  \n "))
    }
}
