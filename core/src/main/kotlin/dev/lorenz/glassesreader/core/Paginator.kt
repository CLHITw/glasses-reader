package dev.lorenz.glassesreader.core

/**
 * Splits an answer into pages that fit the small lens display.
 *
 * Width is counted in "columns": CJK and other full-width characters take 2 columns, everything
 * else takes 1. Latin text is wrapped at spaces where possible; CJK text can break anywhere, but a
 * closing punctuation mark is never put at the start of a line.
 */
class Paginator(
    /** Columns per line. Rokid Glasses fit about 14 Chinese characters (28 columns) per line. */
    val columnsPerLine: Int = 28,
    /** Lines per page. */
    val linesPerPage: Int = 4,
) {
    init {
        require(columnsPerLine >= 4) { "columnsPerLine too small" }
        require(linesPerPage >= 1) { "linesPerPage must be >= 1" }
    }

    fun paginate(text: String): List<String> {
        val lines = wrap(text)
        if (lines.isEmpty()) return emptyList()
        return lines.chunked(linesPerPage).map { it.joinToString("\n") }
    }

    /** Wraps text into display lines. Paragraph breaks in the input are kept. */
    fun wrap(text: String): List<String> {
        val out = mutableListOf<String>()
        for (paragraph in text.replace("\r\n", "\n").split('\n')) {
            val p = paragraph.trim()
            if (p.isEmpty()) continue
            wrapParagraph(p, out)
        }
        return out
    }

    private fun wrapParagraph(p: String, out: MutableList<String>) {
        var line = StringBuilder()
        var lineCols = 0
        val tokens = tokenize(p)
        for (token in tokens) {
            val cols = width(token)
            val isSpace = token.isBlank()
            if (isSpace && lineCols == 0) continue // no leading spaces
            if (lineCols + cols <= columnsPerLine) {
                line.append(token); lineCols += cols
                continue
            }
            if (isSpace) { // a space at the break point just ends the line
                flush(line, out); line = StringBuilder(); lineCols = 0
                continue
            }
            if (token.length == 1 && token[0] in NO_LINE_START && lineCols > 0) {
                // Keep closing punctuation on the previous line, even if it overflows by one char.
                line.append(token)
                flush(line, out); line = StringBuilder(); lineCols = 0
                continue
            }
            if (lineCols > 0) { flush(line, out); line = StringBuilder(); lineCols = 0 }
            if (cols <= columnsPerLine) {
                line.append(token); lineCols = cols
            } else {
                // A single word longer than a line: hard-break it.
                for (ch in token) {
                    val w = width(ch)
                    if (lineCols + w > columnsPerLine) { flush(line, out); line = StringBuilder(); lineCols = 0 }
                    line.append(ch); lineCols += w
                }
            }
        }
        flush(line, out)
    }

    private fun flush(line: StringBuilder, out: MutableList<String>) {
        val s = line.toString().trimEnd()
        if (s.isNotEmpty()) out.add(s)
    }

    /** Latin words (with trailing ASCII punctuation) stay together; each CJK char is its own token. */
    private fun tokenize(p: String): List<String> {
        val tokens = mutableListOf<String>()
        val word = StringBuilder()
        fun endWord() { if (word.isNotEmpty()) { tokens.add(word.toString()); word.clear() } }
        for (ch in p) {
            when {
                ch.isWhitespace() -> { endWord(); tokens.add(" ") }
                isWide(ch) || ch in NO_LINE_START -> { endWord(); tokens.add(ch.toString()) }
                else -> word.append(ch)
            }
        }
        endWord()
        return tokens
    }

    companion object {
        private val NO_LINE_START = setOf(
            '，', '。', '、', '；', '：', '？', '！', '）', '」', '』', '》', '”', '’', '…', '·',
        )

        fun width(s: String): Int = s.sumOf { width(it) }
        fun width(ch: Char): Int = if (isWide(ch)) 2 else 1

        fun isWide(ch: Char): Boolean {
            val c = ch.code
            return (c in 0x1100..0x115F) || (c in 0x2E80..0xA4CF) || (c in 0xAC00..0xD7A3) ||
                (c in 0xF900..0xFAFF) || (c in 0xFE30..0xFE4F) || (c in 0xFF00..0xFF60) ||
                (c in 0xFFE0..0xFFE6)
        }
    }
}
