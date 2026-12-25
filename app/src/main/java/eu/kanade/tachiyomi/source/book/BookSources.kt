package eu.kanade.tachiyomi.source.book

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.book.dropbox.DropboxBookShelf
import eu.kanade.tachiyomi.source.book.paper.OpenLibrary
import eu.kanade.tachiyomi.source.book.paper.PaperBookSource
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.domain.source.model.BookSourceIds
import tachiyomi.i18n.MR

@Inject
@SingleIn(AppScope::class)
class BookSources(
    context: Context,
    deviceShelf: DeviceBookShelf,
    dropboxShelf: DropboxBookShelf,
    infoStore: BookInfoStore,
    openLibrary: OpenLibrary,
) {
    val all: List<Source> = listOf(
        BookSource(
            BookSourceIds.DEVICE,
            context.stringResource(MR.strings.book_source_device),
            deviceShelf,
            infoStore,
        ),
        BookSource(
            BookSourceIds.DROPBOX,
            context.stringResource(MR.strings.book_source_dropbox),
            dropboxShelf,
            infoStore,
        ),
        PaperBookSource(context, openLibrary),
    )
}
