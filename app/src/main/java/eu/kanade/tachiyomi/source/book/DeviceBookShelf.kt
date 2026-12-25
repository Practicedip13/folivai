package eu.kanade.tachiyomi.source.book

import android.content.Context
import androidx.core.net.toUri
import com.hippo.unifile.UniFile
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR
import java.io.IOException

/** Books in the folder the user picked and the folders in it. A book is found by its path from there. */
@Inject
@SingleIn(AppScope::class)
class DeviceBookShelf(
    private val context: Context,
    private val preferences: BookPreferences,
) : BookShelf {

    override suspend fun list(): List<BookFile> = withContext(Dispatchers.IO) {
        buildList { addBooks(getFolder(), path = "", depth = 0) }
    }

    override suspend fun find(id: String): BookFile = open(id).toBook(id)

    override suspend fun getAvailableFile(book: BookFile): UniFile = open(book.id)

    override suspend fun open(id: String): UniFile = withContext(Dispatchers.IO) {
        id.split('/')
            .fold<String, UniFile?>(getFolder()) { folder, name -> folder?.findFile(name) }
            ?.takeIf { it.isFile }
            ?: throw IOException(context.stringResource(MR.strings.book_file_missing, id))
    }

    private fun getFolder(): UniFile {
        val uri = preferences.deviceFolder.get()
        if (uri.isEmpty()) throw IOException(context.stringResource(MR.strings.book_folder_not_set))
        return UniFile.fromUri(context, uri.toUri())?.takeIf { it.isDirectory }
            ?: throw IOException(context.stringResource(MR.strings.book_folder_missing))
    }

    private fun MutableList<BookFile>.addBooks(folder: UniFile, path: String, depth: Int) {
        folder.listFiles().orEmpty().forEach { file ->
            val name = file.name ?: return@forEach
            when {
                file.isDirectory -> if (depth < MAX_DEPTH && !name.startsWith('.')) {
                    addBooks(file, "$path$name/", depth + 1)
                }
                BookFile.isBook(name) -> add(file.toBook(path + name))
            }
        }
    }

    private fun UniFile.toBook(id: String): BookFile {
        val modified = lastModified()
        val size = length()
        return BookFile(id, id.substringAfterLast('/'), modified, size, version = "$modified-$size")
    }

    private companion object {
        const val MAX_DEPTH = 5
    }
}
