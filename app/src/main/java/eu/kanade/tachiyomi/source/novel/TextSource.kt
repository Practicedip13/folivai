package eu.kanade.tachiyomi.source.novel

import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.online.HttpSource

/** A source whose chapters are text instead of pages. */
abstract class TextSource : HttpSource() {

    /** The chapter as HTML, which can be anything the site has. */
    abstract suspend fun getChapterHtml(chapter: SChapter): String
}
