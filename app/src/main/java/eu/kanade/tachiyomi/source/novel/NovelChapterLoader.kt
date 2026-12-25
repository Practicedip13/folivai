package eu.kanade.tachiyomi.source.novel

import android.content.Context
import android.util.Base64
import dev.zacsweers.metro.Inject
import eu.kanade.domain.chapter.model.toSChapter
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.ui.textreader.TextReaderHtml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import logcat.LogPriority
import mihon.data.cache.ChapterCache
import org.jsoup.Jsoup
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.ImageUtil
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.i18n.MR
import java.io.IOException

/** The text of a chapter and where its images come from. */
class ChapterText(val html: String, val url: String, private val source: HttpSource?) {

    /** Waits for the site, so only for threads that may. */
    fun readImage(imageUrl: String): ByteArray? {
        if (source == null) return null
        return try {
            source.client.newCall(GET(imageUrl, source.headers)).execute().use { response ->
                if (response.isSuccessful) response.body.bytes() else null
            }
        } catch (e: IOException) {
            logcat(LogPriority.WARN, e)
            null
        } catch (e: IllegalArgumentException) {
            logcat(LogPriority.WARN, e) { "Not an address: $imageUrl" }
            null
        }
    }

    /** The same text with its images inside, to be read without a connection. */
    fun withImages(): String {
        val document = Jsoup.parse(html, url)
        document.select("img").forEach { image ->
            image.attr("src", TextReaderHtml.sourceOf(image))
            if (image.attr("src").startsWith("data:")) return@forEach
            val bytes = readImage(image.absUrl("src")) ?: return@forEach
            val type = ImageUtil.findImageType(bytes.inputStream()) ?: return@forEach
            TextReaderHtml.removeLazySources(image)
            image.attr("src", "data:${type.mime};base64,${Base64.encodeToString(bytes, Base64.NO_WRAP)}")
        }
        return document.outerHtml()
    }
}

@Inject
class NovelChapterLoader(
    private val context: Context,
    private val sourceManager: SourceManager,
    private val downloadManager: DownloadManager,
    private val chapterCache: ChapterCache,
) {

    suspend fun load(manga: Manga, chapter: Chapter): ChapterText {
        val source = sourceManager.getOrStub(manga.source)
        val textSource = source as? TextSource
        val url = textSource?.getChapterUrl(chapter.toSChapter()).orEmpty()
        val savedHtml = downloadManager.getChapterText(source, manga, chapter) ?: chapterCache.getText(chapter)
        if (savedHtml != null) return ChapterText(savedHtml, url, textSource)

        if (textSource == null) error(context.stringResource(MR.strings.source_not_installed, source.toString()))
        val html = withContext(Dispatchers.IO) { textSource.getChapterHtml(chapter.toSChapter()) }
        if (html.isBlank()) error(context.stringResource(MR.strings.text_reader_empty))
        chapterCache.putText(chapter, html)
        return ChapterText(html, url, textSource)
    }
}
