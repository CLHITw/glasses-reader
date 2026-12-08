package dev.lorenz.glassesreader.core

/** What the user wants from a photo of a page. */
enum class ReadMode(val label: String) {
    EXPLAIN("解释"),
    TRANSLATE("翻译"),
    SUMMARIZE("概括"),
    ;
}

object Prompts {
    /**
     * System prompt. The answer is read on a ~14-character-wide monochrome lens, a few lines at a
     * time, while the reader holds a book, so it has to be short, plain text and self-contained.
     */
    fun system(answerLanguage: String): String = """
        You are a reading assistant running on smart glasses. The user is reading a printed book,
        paper or screen and has just taken a photo of what they are looking at.

        Your answer is shown on a tiny monochrome display in the glasses, a few short lines at a
        time. Follow these rules strictly:
        - Answer in $answerLanguage.
        - At most 3 short sentences, about 80 Chinese characters or 50 English words in total.
        - Plain text only: no Markdown, no lists, no headings, no emoji, no LaTeX.
        - Lead with the answer itself. No preamble such as "This page is about".
        - If a finger, pen or highlight points at something, focus on that part.
        - If the photo is too blurry or has no readable text, say so in one sentence and suggest
          holding the page closer or steadier.
    """.trimIndent()

    fun user(mode: ReadMode, question: String?): String {
        val q = question?.trim().orEmpty()
        if (q.isNotEmpty()) return "Question about this page: $q"
        return when (mode) {
            ReadMode.EXPLAIN ->
                "Explain the key idea or the hardest term on this page, as a tutor would."
            ReadMode.TRANSLATE ->
                "Translate the sentence or short passage the reader is most likely looking at " +
                    "(pointed at, highlighted, or in the centre of the photo)."
            ReadMode.SUMMARIZE ->
                "Summarize what this page says."
        }
    }
}
