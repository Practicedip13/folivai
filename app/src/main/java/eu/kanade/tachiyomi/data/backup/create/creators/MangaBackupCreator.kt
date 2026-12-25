package eu.kanade.tachiyomi.data.backup.create.creators

import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.data.backup.create.BackupOptions
import eu.kanade.tachiyomi.data.backup.models.BackupExternalLink
import eu.kanade.tachiyomi.data.backup.models.BackupExtraInfo
import eu.kanade.tachiyomi.data.backup.models.BackupHistory
import eu.kanade.tachiyomi.data.backup.models.BackupManga
import eu.kanade.tachiyomi.data.backup.models.BackupReadingSession
import eu.kanade.tachiyomi.data.backup.models.toBackupChapter
import eu.kanade.tachiyomi.data.backup.models.toBackupHighlight
import eu.kanade.tachiyomi.data.backup.models.toBackupTracking
import eu.kanade.tachiyomi.ui.reader.setting.ReadingMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import mihon.core.common.extensions.toByteArray
import mihon.core.common.extensions.toEpochMillisOrZero
import tachiyomi.domain.category.repository.CategoryRepository
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.highlight.repository.HighlightRepository
import tachiyomi.domain.history.repository.HistoryRepository
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.repository.MangaRepository
import tachiyomi.domain.reading.repository.ReadingRepository
import tachiyomi.domain.source.model.BookSourceIds
import tachiyomi.domain.track.repository.TrackRepository

@Inject
class MangaBackupCreator(
    private val mangaRepository: MangaRepository,
    private val chapterRepository: ChapterRepository,
    private val categoryRepository: CategoryRepository,
    private val historyRepository: HistoryRepository,
    private val trackRepository: TrackRepository,
    private val highlightRepository: HighlightRepository,
    private val readingRepository: ReadingRepository,
) {

    /**
     * Builds the entries a chunk at a time, so only one chunk's chapters are held at once.
     */
    operator fun invoke(mangas: List<Manga>, options: BackupOptions): Flow<BackupManga> = flow {
        mangas.chunked(CHUNK_SIZE).forEach { chunk ->
            backupMangas(chunk, options).forEach { emit(it) }
        }
    }

    private suspend fun backupMangas(mangas: List<Manga>, options: BackupOptions): List<BackupManga> {
        val mangaIds = mangas.map { it.id }

        val excludedScanlatorsByMangaId = mangaRepository.getExcludedScanlatorsByMangaIds(mangaIds)
        // History and highlights are backed up by chapter URL, so they need the chapters too
        val chaptersByMangaId = if (options.chapters || options.history) {
            chapterRepository.getChaptersByMangaIds(mangaIds)
        } else {
            emptyMap()
        }
        val categoriesByMangaId = if (options.categories) {
            categoryRepository.getCategoriesByMangaIds(mangaIds)
        } else {
            emptyMap()
        }
        val tracksByMangaId = if (options.tracking) trackRepository.getTracksByMangaIds(mangaIds) else emptyMap()
        val historyByMangaId = if (options.history) historyRepository.getHistoryByMangaIds(mangaIds) else emptyMap()
        val sessionsByMangaId = if (options.history) readingRepository.getSessionsByMangaIds(mangaIds) else emptyMap()
        val highlightsByMangaId = if (options.chapters) highlightRepository.getByMangaIds(mangaIds) else emptyMap()

        return mangas.map { manga ->
            val mangaObject = manga.toBackupManga()
            val chapters = chaptersByMangaId[manga.id].orEmpty()
            val chapterUrlsById = chapters.associate { it.id to it.url }

            mangaObject.excludedScanlators = excludedScanlatorsByMangaId[manga.id].orEmpty()
            mangaObject.halfStars = readingRepository.getRating(manga.id).first()

            if (options.chapters) {
                mangaObject.chapters = chapters.map { it.toBackupChapter() }
                mangaObject.highlights = highlightsByMangaId[manga.id].orEmpty().mapNotNull { highlight ->
                    chapterUrlsById[highlight.chapterId]?.let(highlight::toBackupHighlight)
                }
                if (manga.source == BookSourceIds.PAPER) {
                    mangaObject.pageCount = readingRepository.getPageCount(manga.id)
                }
            }

            if (options.categories) {
                mangaObject.categories = categoriesByMangaId[manga.id].orEmpty().map { it.order }
            }

            if (options.tracking) {
                mangaObject.tracking = tracksByMangaId[manga.id].orEmpty().map { it.toBackupTracking() }
            }

            if (options.history) {
                mangaObject.readingSessions = sessionsByMangaId[manga.id].orEmpty().map { (readAt, duration) ->
                    BackupReadingSession(readAt.toEpochMilliseconds(), duration.inWholeMilliseconds)
                }
                mangaObject.history = historyByMangaId[manga.id].orEmpty().mapNotNull { history ->
                    // A chapter removed since its history was read takes that history with it
                    val url = chapterUrlsById[history.chapterId] ?: return@mapNotNull null
                    BackupHistory(url, history.readAt.toEpochMillisOrZero(), history.readDuration)
                }
            }

            mangaObject
        }
    }

    private companion object {
        const val CHUNK_SIZE = 100
    }
}

private fun Manga.toBackupManga() =
    BackupManga(
        url = this.url,
        title = this.title,
        artist = this.artist,
        author = this.author,
        description = this.description,
        genre = this.genre.orEmpty(),
        status = this.status.code,
        thumbnailUrl = this.thumbnailUrl,
        favorite = this.favorite,
        source = this.source,
        dateAdded = this.favoriteAt.toEpochMillisOrZero(),
        viewer = (this.viewerFlags.toInt() and ReadingMode.MASK),
        viewer_flags = this.viewerFlags.toInt(),
        chapterFlags = this.chapterFlags.toInt(),
        updateStrategy = this.updateStrategy,
        notes = this.notes,
        initialized = this.initialized,
        memo = this.memo.toByteArray(),
        nextUpdate = this.nextUpdate.toEpochMillisOrZero(),
        altTitles = this.altTitles,
        banner = this.banner,
        language = this.language,
        contentRating = this.contentRating?.code,
        score = rating?.score,
        votes = rating?.votes,
        originalLanguage = originalLanguage,
        externalLinks = externalLinks.map { BackupExternalLink(it.label, it.url, it.language) },
        extraInfo = extraInfo.map { BackupExtraInfo(it.label, it.value) },
        trackers = trackers.mapKeys { it.key.key },
        views = stats.views,
        likes = stats.likes,
        followers = stats.followers,
        readingMode = this.preferredReadingMode?.code,
        contentType = this.contentType.code,
    )
