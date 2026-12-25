package tachiyomi.domain.highlight.service

import tachiyomi.domain.highlight.model.HighlightWithBook

/** The quotes under a heading for each book, as Markdown, which note apps such as Obsidian and Notion can read. */
fun List<HighlightWithBook>.toMarkdown(): String = groupBy { it.highlight.mangaId }
    .values
    .sortedBy { it.first().title.lowercase() }
    .joinToString("\n") { highlights ->
        buildString {
            appendLine("# ${highlights.first().title}")
            highlights.first().author?.takeIf { it.isNotBlank() }?.let { appendLine("*$it*") }
            highlights
                .sortedWith(
                    compareBy({
                        it.highlight.chapterId
                    }, { it.highlight.progress }, { it.highlight.createdAt }),
                )
                .forEach { (highlight) ->
                    appendLine()
                    highlight.quote.lines().forEach { appendLine("> $it".trimEnd()) }
                    if (highlight.note.isNotBlank()) {
                        appendLine()
                        appendLine(highlight.note)
                    }
                }
        }
    }
