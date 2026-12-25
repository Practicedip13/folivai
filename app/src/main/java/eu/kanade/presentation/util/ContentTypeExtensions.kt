package eu.kanade.presentation.util

import androidx.compose.runtime.Composable
import dev.icerock.moko.resources.StringResource
import tachiyomi.domain.manga.model.ContentType
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

val ContentType.titleRes: StringResource
    get() = when (this) {
        ContentType.Manga -> MR.strings.content_type_manga
        ContentType.Novel -> MR.strings.content_type_novel
        ContentType.Book -> MR.strings.content_type_book
    }

val ContentType.libraryTitleRes: StringResource
    get() = when (this) {
        ContentType.Manga -> MR.strings.content_type_manga
        ContentType.Novel -> MR.strings.library_type_novels
        ContentType.Book -> MR.strings.library_type_books
    }

/** How far into an unfinished chapter the user is, as a page for manga and a percentage for text. */
@Composable
fun ContentType.readProgressText(read: Boolean, lastPageRead: Int): String? = when {
    read || lastPageRead <= 0 -> null
    isText -> stringResource(
        MR.strings.chapter_progress_percent,
        (lastPageRead * 100 / ContentType.TEXT_PROGRESS_MAX).coerceIn(1, 100),
    )
    else -> stringResource(MR.strings.chapter_progress, lastPageRead + 1)
}
