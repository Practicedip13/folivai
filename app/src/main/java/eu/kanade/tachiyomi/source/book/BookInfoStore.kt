package eu.kanade.tachiyomi.source.book

import android.content.Context
import com.hippo.unifile.UniFile
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.util.storage.DiskUtil
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import logcat.LogPriority
import mihon.core.archive.EpubText
import mihon.core.archive.epubReader
import mihon.core.archive.pdfReader
import tachiyomi.core.common.util.system.ImageUtil
import tachiyomi.core.common.util.system.logcat
import tachiyomi.source.local.io.Format
import java.io.File

/** What a book says about itself, with its cover as a file. */
@Serializable
data class BookInfo(
    val title: String? = null,
    val author: String? = null,
    val description: String? = null,
    val cover: String? = null,
)

/** Keeps what was read from each book, so listing them again doesn't open every file. */
@Inject
@SingleIn(AppScope::class)
class BookInfoStore(
    private val context: Context,
    private val json: Json,
) {

    private val directory by lazy { File(context.filesDir, "books/info").apply { val _ = mkdirs() } }

    fun get(sourceId: Long, book: BookFile): BookInfo? = try {
        infoFile(sourceId, book).takeIf { it.exists() }
            ?.let { json.decodeFromString<BookInfo>(it.readText()) }
            ?.takeIf { it.cover == null || File(it.cover).exists() }
    } catch (e: Exception) {
        logcat(LogPriority.WARN, e) { "Unreadable book info" }
        null
    }

    fun read(sourceId: Long, book: BookFile, file: UniFile): BookInfo {
        // Those of older versions of the file
        directory.listFiles { it: File -> it.name.startsWith(prefix(sourceId, book)) }?.forEach { val _ = it.delete() }

        val info = try {
            when (Format.valueOf(file)) {
                is Format.Epub -> readEpub(sourceId, book, file)
                is Format.Pdf -> file.pdfReader(context).use {
                    BookInfo(cover = saveCover(sourceId, book, it.renderPage(0, COVER_WIDTH)))
                }
                else -> BookInfo()
            }
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Failed to read metadata for ${book.name}" }
            BookInfo()
        }
        infoFile(sourceId, book).writeText(json.encodeToString(info))
        return info
    }

    private fun readEpub(sourceId: Long, book: BookFile, file: UniFile): BookInfo = file.epubReader(
        context,
    ).use { epub ->
        val text = EpubText(epub)
        val cover = text.coverPath
            ?.takeIf { path -> ImageUtil.isImage(path) { epub.getInputStream(path) ?: byteArrayOf().inputStream() } }
            ?.let { path -> epub.getInputStream(path)?.use { it.readBytes() } }
        BookInfo(
            title = text.metadata.title,
            author = text.metadata.author,
            description = text.metadata.description,
            cover = cover?.let { saveCover(sourceId, book, it) },
        )
    }

    private fun saveCover(sourceId: Long, book: BookFile, image: ByteArray): String {
        // The version is in the name, so an image that was loaded before isn't shown for a new one
        val file = File(directory, "${name(sourceId, book)}.jpg")
        file.writeBytes(image)
        return file.absolutePath
    }

    private fun infoFile(sourceId: Long, book: BookFile) = File(directory, "${name(sourceId, book)}.json")

    private fun prefix(sourceId: Long, book: BookFile) = DiskUtil.hashKeyForDisk("$sourceId/${book.id}")

    private fun name(sourceId: Long, book: BookFile) =
        "${prefix(sourceId, book)}-${DiskUtil.hashKeyForDisk(book.version)}"

    private companion object {
        const val COVER_WIDTH = 600
    }
}
