package eu.kanade.tachiyomi.source.book.dropbox

import android.content.Context
import com.hippo.unifile.UniFile
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.source.book.BookFile
import eu.kanade.tachiyomi.source.book.BookPreferences
import eu.kanade.tachiyomi.source.book.BookShelf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import logcat.LogPriority
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.logcat
import tachiyomi.i18n.MR
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * Books in the user's Dropbox. Unless the user wants to keep them all, only the last one that was opened stays on the
 * device, so that going on with it doesn't fetch it again.
 */
@Inject
@SingleIn(AppScope::class)
class DropboxBookShelf(
    private val context: Context,
    private val api: DropboxApi,
    private val preferences: BookPreferences,
) : BookShelf {

    private val keptDirectory get() = File(context.filesDir, "books/dropbox")

    private val directory: File
        get() {
            val current = if (preferences.dropboxKeepBooks.get()) keptDirectory else File(context.cacheDir, "dropbox")
            return current.apply { val _ = mkdirs() }
        }

    private val listingLock = Mutex()
    private var listing = DropboxListing()
    private var listedFolder: String? = null
    private var cursor: String? = null

    private val downloadLocks = ConcurrentHashMap<String, Mutex>()

    suspend fun login(result: Map<String, String?>) {
        api.session.finish(result)
        try {
            preferences.dropboxAccountName.set(api.getAccountName())
        } catch (e: Throwable) {
            api.session.clear()
            throw e
        }
    }

    /** Also deletes the books on the device, which belong to the account. */
    suspend fun logout() {
        api.session.clear()
        preferences.dropboxAccountName.delete()
        listingLock.withLock { reset() }
        deleteKeptBooks()
        withContext(Dispatchers.IO) { directory.listFiles().orEmpty().forEach { val _ = it.delete() } }
    }

    suspend fun getKeptSize(): Long = withContext(Dispatchers.IO) {
        keptDirectory.listFiles().orEmpty().sumOf { it.length() }
    }

    suspend fun deleteKeptBooks() = withContext(Dispatchers.IO) {
        keptDirectory.listFiles().orEmpty().forEach { val _ = it.delete() }
    }

    override suspend fun list(): List<BookFile> = withContext(Dispatchers.IO) {
        if (!isLoggedIn()) throw IOException(context.stringResource(MR.strings.dropbox_not_logged_in))
        listingLock.withLock {
            val folder = preferences.dropboxFolder.get().trim().trim('/').let { if (it.isEmpty()) "" else "/$it" }
            if (folder != listedFolder) reset()
            try {
                update(folder)
            } catch (e: DropboxException) {
                if (e.code != CONFLICT) throw e
                // Dropbox can't tell what changed since, so everything is listed again
                val isContinued = cursor != null
                reset()
                if (!isContinued) {
                    throw IOException(
                        context.stringResource(MR.strings.dropbox_folder_missing, folder),
                        e,
                    )
                }
                update(folder)
            }
            listing.books
        }
    }

    private suspend fun update(folder: String) {
        var result = cursor?.let { api.continueListing(it) } ?: api.listFolder(folder)
        listedFolder = folder
        while (true) {
            listing.apply(result.entries)
            cursor = result.cursor
            if (!result.hasMore) return
            result = api.continueListing(result.cursor)
        }
    }

    private fun reset() {
        listing = DropboxListing()
        listedFolder = null
        cursor = null
    }

    override suspend fun find(id: String): BookFile = list().find { it.id == id }
        ?: throw IOException(context.stringResource(MR.strings.book_file_missing, id))

    override suspend fun getAvailableFile(book: BookFile): UniFile? = withContext(Dispatchers.IO) {
        fileOf(book.id, book.version).takeIf { it.exists() }?.let(UniFile::fromFile)
    }

    override suspend fun open(id: String): UniFile = withContext(Dispatchers.IO) {
        downloadLocks.getOrPut(id) { Mutex() }.withLock {
            val saved = getSaved(id)
            // Opening a book has to work offline, so it isn't looked up again, only compared to the last listing
            val newest = listingLock.withLock { listing.books.find { it.id == id }?.version }
            val file = saved.find { newest == null || it == fileOf(id, newest) } ?: try {
                download(id)
            } catch (e: IOException) {
                val older = saved.firstOrNull() ?: throw e
                logcat(LogPriority.WARN, e) { "Opening an older version of a book" }
                older
            }
            UniFile.fromFile(file) ?: throw IOException("Could not open ${file.name}")
        }
    }

    override suspend fun <T> inspect(id: String, block: (UniFile) -> T): T {
        if (preferences.dropboxKeepBooks.get()) return block(open(id))
        return withContext(Dispatchers.IO) {
            val inspected = File(context.cacheDir, "dropbox-inspected").apply { val _ = mkdirs() }
            val file = File(inspected, "${nameOf(id)}.${id.substringAfterLast('.')}")
            try {
                val _ = api.download(id.substringBeforeLast('.'), file)
                block(UniFile.fromFile(file) ?: throw IOException("Could not open ${file.name}"))
            } finally {
                val _ = file.delete()
            }
        }
    }

    private suspend fun download(id: String): File {
        if (!isLoggedIn()) throw IOException(context.stringResource(MR.strings.dropbox_not_logged_in))
        val directory = directory
        val temporary = File(directory, "${nameOf(id)}$TEMPORARY_SUFFIX")
        try {
            val version = api.download(id.substringBeforeLast('.'), temporary)
            val outdated = if (directory == keptDirectory) getSaved(id) else getSaved()
            val target = fileOf(id, version)
            if (!temporary.renameTo(target)) throw IOException("Could not save ${target.name}")
            outdated.filter { it != target }.forEach { val _ = it.delete() }
            return target
        } finally {
            val _ = temporary.delete()
        }
    }

    private fun isLoggedIn() = preferences.dropboxTokens.get().isNotEmpty()

    private fun getSaved(): List<File> =
        directory.listFiles().orEmpty().filterNot { it.name.endsWith(TEMPORARY_SUFFIX) }

    private fun getSaved(id: String): List<File> = getSaved().filter { it.name.startsWith("${nameOf(id)}.") }

    private fun fileOf(id: String, version: String) =
        File(directory, "${nameOf(id)}.$version.${id.substringAfterLast('.')}")

    private fun nameOf(id: String) = id.substringBeforeLast('.').replace(UNSAFE_CHARACTERS, "_")

    private companion object {
        const val CONFLICT = 409
        const val TEMPORARY_SUFFIX = ".tmp"
        val UNSAFE_CHARACTERS = Regex("[^A-Za-z0-9_-]")
    }
}
