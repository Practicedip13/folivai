package eu.kanade.tachiyomi.ui.textreader

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactoryKey
import eu.kanade.domain.chapter.model.toSChapter
import eu.kanade.domain.source.interactor.GetIncognitoState
import eu.kanade.domain.track.interactor.TrackChapter
import eu.kanade.domain.track.service.TrackPreferences
import eu.kanade.tachiyomi.source.book.isPdf
import eu.kanade.tachiyomi.source.book.openFile
import eu.kanade.tachiyomi.source.novel.NovelChapterLoader
import eu.kanade.tachiyomi.source.novel.TextSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import logcat.LogPriority
import mihon.core.archive.EpubText
import mihon.core.archive.epubReader
import mihon.core.metro.AppCoroutineScope
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.chapter.interactor.UpdateChapter
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.model.ChapterUpdate
import tachiyomi.domain.chapter.service.getChapterSort
import tachiyomi.domain.highlight.interactor.DeleteHighlight
import tachiyomi.domain.highlight.interactor.GetHighlights
import tachiyomi.domain.highlight.interactor.SaveHighlight
import tachiyomi.domain.highlight.model.Highlight
import tachiyomi.domain.highlight.model.HighlightColor
import tachiyomi.domain.history.interactor.UpsertHistory
import tachiyomi.domain.history.model.HistoryUpdate
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.ContentType.Companion.TEXT_PROGRESS_MAX
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.model.NovelSourceIds
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.i18n.MR
import tachiyomi.source.local.io.Format
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@AssistedInject
class TextReaderViewModel(
    @Assisted private val savedState: SavedStateHandle,
    @AppCoroutineScope private val appScope: CoroutineScope,
    private val context: Context,
    val preferences: TextReaderPreferences,
    private val trackPreferences: TrackPreferences,
    private val sourceManager: SourceManager,
    private val getManga: GetManga,
    private val getChaptersByMangaId: GetChaptersByMangaId,
    private val getIncognitoState: GetIncognitoState,
    private val updateChapter: UpdateChapter,
    private val upsertHistory: UpsertHistory,
    private val trackChapter: TrackChapter,
    private val getHighlights: GetHighlights,
    private val saveHighlight: SaveHighlight,
    private val deleteHighlight: DeleteHighlight,
    private val novelChapterLoader: NovelChapterLoader,
) : ViewModel() {

    @AssistedFactory
    @ViewModelAssistedFactoryKey(TextReaderViewModel::class)
    @ContributesIntoMap(AppScope::class)
    fun interface Factory : ViewModelAssistedFactory {
        override fun create(extras: CreationExtras): TextReaderViewModel = create(extras.createSavedStateHandle())

        fun create(@Assisted savedState: SavedStateHandle): TextReaderViewModel
    }

    val state: StateFlow<State>
        field = MutableStateFlow(State())

    private val isAppDark = MutableStateFlow(false)

    val style: StateFlow<TextReaderPreferences.Style> = combine(
        combine(
            preferences.fontSize.changes(),
            preferences.lineHeight.changes(),
            preferences.margin.changes(),
            ::Triple,
        ),
        preferences.font.changes(),
        preferences.alignment.changes(),
        isAppDark.flatMapLatest { preferences.theme(it).changes() },
    ) { (fontSize, lineHeight, margin), font, alignment, theme ->
        TextReaderPreferences.Style(fontSize, lineHeight, margin, font, alignment, theme)
    }
        .stateIn(viewModelScope, SharingStarted.Eagerly, currentStyle())

    private val mangaId = savedState.get<Long>("manga") ?: -1L

    private var chapterId: Long
        get() = savedState.get<Long>("chapter") ?: -1L
        set(value) {
            savedState["chapter"] = value
        }

    /** Kept apart from the database, which incognito mode doesn't write to. */
    private var savedProgress: Int?
        get() = savedState["progress"]
        set(value) {
            savedState["progress"] = value
        }

    /** Opened from the notebook, which mustn't lose the place the book was left at. */
    private val highlightToOpen: Long? = savedState["highlight"]

    private var chapters: List<Chapter> = emptyList()
    private var manga: Manga? = null
    private var incognito = false

    @Volatile
    private var book: TextBook? = null

    /** The place shown on screen, which is where a recreated page starts. */
    var place = TextProgress.Place(0, 0f)
        private set

    private var sectionMinutes = 0f

    private var loadedAhead: Long? = null

    private var loadJob: Job? = null
    private var saveJob: Job? = null
    private var highlightsJob: Job? = null
    private var searchJob: Job? = null
    private var readStart: Instant? = null

    /** Writes outlive the reader, and have to land in the order they were made. */
    private val writes = Mutex()

    init {
        loadJob = viewModelScope.launch {
            load {
                val entry = getManga.await(mangaId) ?: error("Requested manga of id $mangaId not found")
                manga = entry
                incognito = getIncognitoState.await(entry.source)
                chapters = getChaptersByMangaId.await(mangaId, applyScanlatorFilter = true)
                    // Those open in the page reader
                    .filterNot { entry.isPdf(it) }
                    .sortedWith(getChapterSort(entry, sortDescending = false))
                state.update {
                    it.copy(title = entry.title, author = entry.author, chapters = chapters.map(Chapter::name))
                }
                openChapter(chapterId, savedProgress)
            }
        }
    }

    override fun onCleared() {
        // Closing waits for a read in progress, which mustn't hold up the main thread
        val openBook = book ?: return
        appScope.launch(Dispatchers.IO) { openBook.close() }
    }

    private suspend fun load(block: suspend () -> Unit) {
        state.update { it.copy(isLoading = true, error = null) }
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e)
            state.update { it.copy(isLoading = false, page = null, error = e.message ?: e.toString()) }
        }
    }

    /** @param progress where to start, or null for where the chapter was left. */
    private suspend fun openChapter(id: Long, progress: Int?) {
        val index = chapters.indexOfFirst { it.id == id }
        val chapter = chapters.getOrNull(index) ?: error("Requested chapter of id $id not found in chapter list")

        // Before it is opened, since a chapter that can't be is the one to try again
        chapterId = id
        state.update { it.copy(chapter = index, chapterTitle = chapter.name) }
        val previousBook = book
        val opened = withContext(Dispatchers.IO) {
            previousBook?.close()
            openBook(chapter)
        }
        book = opened
        state.update {
            it.copy(
                sections = TextContents.namesOf(
                    titles = opened.sections.map(EpubText.Section::title),
                    start = context.stringResource(MR.strings.text_reader_start),
                    untitled = { number -> context.stringResource(MR.strings.text_reader_section, number) },
                ),
                hasPreviousChapter = index > 0,
                hasNextChapter = index < chapters.lastIndex,
            )
        }
        val highlights = getHighlights.subscribe(id)
        highlightsJob?.cancel()
        highlightsJob = viewModelScope.launch {
            highlights.collect { current -> state.update { it.copy(highlights = current) } }
        }
        val opensAt = highlightToOpen?.takeIf { progress == null }
            ?.let { target -> highlights.first().find { it.id == target }?.range }
        if (opensAt != null) {
            showPlace(TextProgress.Place(opensAt.section, 0f), anchor = "highlight-$highlightToOpen")
            return
        }
        val start = progress ?: chapter.lastPageRead.takeIf { !chapter.read } ?: 0
        showPlace(opened.progress.placeAt(start))
    }

    private suspend fun openBook(chapter: Chapter): TextBook {
        val entry = checkNotNull(manga)
        if (entry.source in NovelSourceIds) return NovelChapter(novelChapterLoader.load(entry, chapter))
        val format = sourceManager.getOrStub(entry.source).openFile(chapter.toSChapter())
        if (format !is Format.Epub) error(context.stringResource(MR.strings.text_reader_only_epub))
        val opened = EpubBook(format.file.epubReader(context))
        try {
            check(opened.sections.isNotEmpty()) { context.stringResource(MR.strings.text_reader_empty) }
        } catch (e: Exception) {
            opened.close()
            throw e
        }
        return opened
    }

    private suspend fun showPlace(target: TextProgress.Place, anchor: String? = null, found: IntRange? = null) {
        val currentBook = book ?: return
        val (html, minutes) = withContext(Dispatchers.IO) {
            currentBook.sectionHtml(target.section) to
                TextSearch.minutesToRead(currentBook.sectionText(target.section))
        }
        place = target
        sectionMinutes = minutes
        state.update {
            it.copy(
                isLoading = false,
                section = target.section,
                progress = currentBook.progress.progressAt(target),
                minutesLeft = TextSearch.minutesLeft(minutes, target.fraction),
                page = Page(id = (it.page?.id ?: 0) + 1, html = html, anchor = anchor, found = found),
            )
        }
    }

    /** Goes somewhere else in the book, and remembers the place it was at. */
    fun jumpTo(section: Int, anchor: String? = null, found: IntRange? = null) {
        if (section !in state.value.sections.indices) return
        state.update { it.copy(returnTo = it.returnTo ?: it.progress) }
        startLoad { showPlace(TextProgress.Place(section, 0f), anchor, found) }
    }

    fun jumpBack() {
        val progress = state.value.returnTo ?: return
        val target = book?.progress?.placeAt(progress) ?: return
        forgetJump()
        startLoad { showPlace(target) }
    }

    fun forgetJump() {
        state.update { it.copy(returnTo = null) }
    }

    private fun openSection(index: Int) {
        forgetJump()
        startLoad { showPlace(TextProgress.Place(index, 0f)) }
    }

    fun search(query: String) {
        searchJob?.cancel()
        val pattern = TextSearch.patternOf(query)
        state.update { it.copy(search = Search(query, isSearching = pattern != null)) }
        val currentBook = book
        if (pattern == null || currentBook == null) return
        searchJob = viewModelScope.launch {
            // Typing goes on for longer than it takes to look for a letter
            delay(300.milliseconds)
            val matches = withContext(Dispatchers.IO) {
                currentBook.sections.indices.chunked(SECTIONS_PER_SEARCH).asSequence()
                    .flatMap { indices ->
                        ensureActive()
                        indices.zip(currentBook.sectionTexts(indices))
                    }
                    .flatMap { (index, text) -> TextSearch.find(index, text, pattern) }
                    .take(MAX_MATCHES)
                    .toList()
            }
            state.update { it.copy(search = Search(query, matches)) }
        }
    }

    /** Follows a link inside the book. @return whether it leads to a section. */
    fun openLink(path: String, anchor: String?): Boolean {
        val index = book?.sections?.indexOfFirst { it.path == path } ?: -1
        if (index < 0) return false
        jumpTo(index, anchor)
        return true
    }

    /** The next section, or the next chapter after the last one. */
    fun openNext() {
        val current = state.value
        when {
            current.section < current.sections.lastIndex -> openSection(current.section + 1)
            current.hasNextChapter -> openNeighbour(1)
        }
    }

    fun openPrevious() {
        val current = state.value
        when {
            current.section > 0 -> openSection(current.section - 1)
            current.hasPreviousChapter -> openNeighbour(-1)
        }
    }

    private fun openNeighbour(offset: Int) = openChapterAt(chapters.indexOfFirst { it.id == chapterId } + offset)

    fun openChapterAt(index: Int) {
        val target = chapters.getOrNull(index)?.takeIf { it.id != chapterId } ?: return
        saveHistory()
        searchJob?.cancel()
        state.update { it.copy(returnTo = null, search = Search()) }
        startLoad {
            savedProgress = null
            openChapter(target.id, progress = null)
            readStart = Clock.System.now()
        }
    }

    fun retry() = startLoad { openChapter(chapterId, savedProgress) }

    val isOnline: Boolean get() = manga?.let { it.source in NovelSourceIds } == true

    /** Where the site can be looked at, for sources that need a login or a check first. */
    suspend fun getChapterWebPage(): WebPage? {
        val entry = manga ?: return null
        val source = sourceManager.get(entry.source) as? TextSource ?: return null
        val chapter = chapters.find { it.id == chapterId } ?: return null
        return WebPage(source.getChapterUrl(chapter.toSChapter()), source.id, entry.title)
    }

    /** Has the next chapter ready by the time this one is read, which sites answer slowly to. */
    private fun loadAhead() {
        val entry = manga?.takeIf { it.source in NovelSourceIds } ?: return
        val next = chapters.getOrNull(state.value.chapter + 1)?.takeIf { it.id != loadedAhead } ?: return
        loadedAhead = next.id
        viewModelScope.launch {
            try {
                val _ = novelChapterLoader.load(entry, next)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.WARN, e) { "Failed to load the next chapter ahead" }
            }
        }
    }

    private fun startLoad(block: suspend () -> Unit) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch { load(block) }
    }

    fun readImage(path: String): ByteArray? = book?.read(path)

    /** @param pageId the page that moved, since one being replaced can still report where it is. */
    fun onProgress(pageId: Int, fraction: Float) {
        val currentBook = book ?: return
        val current = state.value
        if (current.isLoading || current.page?.id != pageId) return

        place = TextProgress.Place(current.section, fraction)
        val progress = currentBook.progress.progressAt(place)
        savedProgress = progress
        if (fraction > LOAD_AHEAD_AT) loadAhead()
        state.update { it.copy(progress = progress, minutesLeft = TextSearch.minutesLeft(sectionMinutes, fraction)) }
        if (incognito) return

        val index = chapters.indexOfFirst { it.id == chapterId }
        val chapter = chapters.getOrNull(index) ?: return
        if (chapter.lastPageRead == progress) return
        if (highlightToOpen != null && (chapter.read || progress < chapter.lastPageRead)) return
        val finished = progress >= TEXT_PROGRESS_MAX
        val updated = chapter.copy(lastPageRead = progress, read = chapter.read || finished)
        chapters = chapters.toMutableList().also { it[index] = updated }

        saveJob?.cancel()
        if (finished) {
            write(updated)
            if (!chapter.read) track(updated)
        } else {
            saveJob = viewModelScope.launch {
                delay(1.seconds)
                write(updated)
            }
        }
    }

    private fun write(chapter: Chapter) {
        appScope.launch(Dispatchers.Main.immediate) {
            writes.withLock {
                updateChapter.await(
                    ChapterUpdate(chapter.id) {
                        read = chapter.read
                        lastPageRead = chapter.lastPageRead
                    },
                )
            }
        }
    }

    private fun track(chapter: Chapter) {
        if (!trackPreferences.autoUpdateTrack.get()) return
        appScope.launch { trackChapter.await(context, mangaId, chapter.chapterNumber) }
    }

    fun startReadTimer() {
        readStart = Clock.System.now()
    }

    /** Saves the progress still waiting to be, and the time spent reading. */
    fun saveHistory() {
        if (saveJob?.isActive == true) {
            saveJob?.cancel()
            chapters.find { it.id == chapterId }?.let(::write)
        }
        if (incognito || book == null) return
        val end = Clock.System.now()
        val duration = readStart?.let { (end - it).inWholeMilliseconds } ?: 0
        readStart = null
        val update = HistoryUpdate(chapterId, end, duration)
        appScope.launch {
            upsertHistory.await(update)
            if (trackPreferences.autoUpdateTrack.get()) {
                // It is read from the progress that is being written
                writes.withLock {}
                trackChapter.awaitBookProgress(context, mangaId)
            }
        }
    }

    fun setReadingAloud(isOn: Boolean) {
        state.update { it.copy(isReadingAloud = isOn) }
    }

    /** Goes on with the next section until the book ends. */
    fun onReadAloudEnd() {
        if (state.value.hasNext) openNext() else setReadingAloud(false)
    }

    fun toggleMenu() {
        state.update { it.copy(menuVisible = !it.menuVisible) }
    }

    fun showDialog(dialog: Dialog?) {
        state.update { it.copy(dialog = dialog) }
    }

    /** @param text the word to look up, or null to go back to the book. */
    fun define(text: String?) {
        state.update { it.copy(definedText = text) }
    }

    /** @param withNote whether to write a note first, which is when it gets saved. */
    fun addHighlight(start: Int, end: Int, quote: String, fraction: Float, withNote: Boolean) {
        val currentBook = book ?: return
        val section = state.value.section
        val highlight = Highlight(
            id = -1L,
            mangaId = mangaId,
            chapterId = chapterId,
            range = Highlight.Range(section, start, end),
            progress = currentBook.progress.progressAt(TextProgress.Place(section, fraction)),
            quote = quote,
            note = "",
            color = preferences.highlightColor.get(),
            createdAt = Clock.System.now(),
        )
        if (withNote) {
            state.update { it.copy(openHighlight = highlight) }
        } else {
            appScope.launch { saveHighlight.await(highlight) }
        }
    }

    fun openHighlight(id: Long) {
        state.update { it.copy(openHighlight = it.highlights.find { highlight -> highlight.id == id }) }
    }

    fun closeHighlight() {
        state.update { it.copy(openHighlight = null) }
    }

    fun saveOpenHighlight(note: String, color: HighlightColor) {
        val highlight = state.value.openHighlight ?: return
        preferences.highlightColor.set(color)
        appScope.launch {
            if (highlight.id < 0) {
                saveHighlight.await(highlight.copy(note = note.trim(), color = color))
            } else {
                saveHighlight.awaitUpdate(highlight.id, note, color)
            }
        }
    }

    fun setAppDark(isDark: Boolean) {
        isAppDark.value = isDark
    }

    fun deleteOpenHighlight() {
        val highlight = state.value.openHighlight ?: return
        closeHighlight()
        if (highlight.id >= 0) appScope.launch { deleteHighlight.await(highlight.id) }
    }

    private fun currentStyle() = TextReaderPreferences.Style(
        fontSize = preferences.fontSize.get(),
        lineHeight = preferences.lineHeight.get(),
        margin = preferences.margin.get(),
        font = preferences.font.get(),
        alignment = preferences.alignment.get(),
        theme = preferences.theme(isAppDark.value).get(),
    )

    class WebPage(val url: String, val sourceId: Long, val title: String)

    enum class Dialog { Contents, Search, Settings }

    @Immutable
    data class Search(
        val query: String = "",
        val matches: List<TextMatch> = emptyList(),
        val isSearching: Boolean = false,
    )

    @Immutable
    data class Page(val id: Int, val html: String, val anchor: String?, val found: IntRange?)

    @Immutable
    data class State(
        val title: String = "",
        val author: String? = null,
        val chapterTitle: String = "",
        val chapters: List<String> = emptyList(),
        val chapter: Int = 0,
        val sections: List<String> = emptyList(),
        val section: Int = 0,
        val progress: Int = 0,
        val page: Page? = null,
        val hasPreviousChapter: Boolean = false,
        val hasNextChapter: Boolean = false,
        val isLoading: Boolean = true,
        val error: String? = null,
        val menuVisible: Boolean = false,
        val dialog: Dialog? = null,
        val highlights: List<Highlight> = emptyList(),
        val openHighlight: Highlight? = null,
        /** What was selected to look up. */
        val definedText: String? = null,
        val isReadingAloud: Boolean = false,
        /** In the section on screen. */
        val minutesLeft: Int = 0,
        val search: Search = Search(),
        /** Progress at the place that was left to look at another. */
        val returnTo: Int? = null,
    ) {
        /** Whether the contents are the chapters, since there is nothing to choose from inside this one. */
        val listsChapters: Boolean get() = sections.size <= 1 && chapters.size > 1

        /** Those in the section on screen. */
        val shownHighlights: List<Highlight> get() = highlights.filter { it.range?.section == section }
        val hasPrevious: Boolean get() = section > 0 || hasPreviousChapter
        val hasNext: Boolean get() = section < sections.lastIndex || hasNextChapter
    }

    private companion object {
        const val SECTIONS_PER_SEARCH = 50
        const val MAX_MATCHES = 200
        const val LOAD_AHEAD_AT = 0.3f
    }
}
