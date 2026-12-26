package eu.kanade.presentation.textreader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.viewinterop.AndroidView
import eu.kanade.presentation.components.AdaptiveSheet
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.dictionary.DictionarySheet
import eu.kanade.presentation.notebook.HighlightSheet
import eu.kanade.tachiyomi.ui.textreader.TextContents
import eu.kanade.tachiyomi.ui.textreader.TextReaderPreferences
import eu.kanade.tachiyomi.ui.textreader.TextReaderViewModel
import eu.kanade.tachiyomi.util.system.copyToClipboard
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Close
import mihon.icons.materialsymbols.rounded.FormatListNumbered
import mihon.icons.materialsymbols.rounded.Public
import mihon.icons.materialsymbols.rounded.Refresh
import mihon.icons.materialsymbols.rounded.Search
import mihon.icons.materialsymbols.rounded.Settings
import mihon.icons.materialsymbols.rounded.SkipNext
import mihon.icons.materialsymbols.rounded.SkipPrevious
import mihon.icons.materialsymbols.rounded.Stop
import mihon.icons.materialsymbols.rounded.VolumeUp
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.SettingsChipRow
import tachiyomi.presentation.core.components.SliderItem
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.EmptyScreenAction
import tachiyomi.presentation.core.screens.LoadingScreen
import tachiyomi.presentation.core.util.collectAsState

@Composable
fun TextReaderScreen(
    state: TextReaderViewModel.State,
    style: TextReaderPreferences.Style,
    keepScreenOn: Boolean,
    viewModel: TextReaderViewModel,
    onOpenExternalLink: (String) -> Unit,
    onOpenInWebView: (() -> Unit)?,
    onNavigateUp: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(style.theme.background))
            .then(if (keepScreenOn) Modifier.keepScreenOn() else Modifier),
    ) {
        val page = state.page
        val error = state.error
        if (error != null) {
            EmptyScreen(
                message = error,
                modifier = Modifier.background(MaterialTheme.colorScheme.background),
                actions = listOfNotNull(
                    EmptyScreenAction(MR.strings.action_retry, MaterialSymbols.Rounded.Refresh, viewModel::retry),
                    onOpenInWebView?.let {
                        EmptyScreenAction(MR.strings.action_open_in_web_view, MaterialSymbols.Rounded.Public, it)
                    },
                ),
            )
        } else if (page != null) {
            val nextLabel = when {
                state.section < state.sections.lastIndex -> stringResource(MR.strings.action_next)
                state.hasNextChapter -> stringResource(MR.strings.action_next_chapter)
                else -> null
            }
            var webViewId by remember { mutableIntStateOf(0) }
            key(webViewId) {
                AndroidView(
                    factory = { context ->
                        TextReaderWebView(
                            context = context,
                            viewModel = viewModel,
                            onOpenExternalLink = onOpenExternalLink,
                            // A page that can't even be shown would only end the next process too
                            onRendererGone = { wasShown -> if (wasShown) webViewId++ else onNavigateUp() },
                        )
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .displayCutoutPadding(),
                    onRelease = TextReaderWebView::destroy,
                    update = {
                        it.show(page, style, state.shownHighlights, nextLabel)
                        it.setReadingAloud(state.isReadingAloud)
                    },
                )
            }
        }
        if (state.isLoading) LoadingScreen()

        // Without a page there is nothing to tap to bring the bars back
        val showBars = state.menuVisible || error != null
        AnimatedVisibility(
            visible = showBars,
            enter = slideInVertically { -it },
            exit = slideOutVertically { -it },
        ) {
            AppBar(
                title = state.title,
                // A book in one file is only named after its format
                subtitle = state.sections.getOrNull(state.section)
                    ?.takeIf { state.sections.size > 1 }
                    ?: state.chapterTitle,
                navigateUp = onNavigateUp,
                backgroundColor = MaterialTheme.colorScheme.surfaceContainer,
                actions = {
                    if (page != null) {
                        IconButton(onClick = { viewModel.showDialog(TextReaderViewModel.Dialog.Search) }) {
                            Icon(MaterialSymbols.Rounded.Search, stringResource(MR.strings.text_reader_search))
                        }
                    }
                },
            )
        }
        AnimatedVisibility(
            visible = showBars && page != null,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically { it },
            exit = slideOutVertically { it },
        ) {
            Column {
                state.returnTo?.let { ReturnBar(progress = it, viewModel = viewModel) }
                BottomBar(state = state, viewModel = viewModel)
            }
        }
    }

    when (state.dialog) {
        TextReaderViewModel.Dialog.Contents -> ContentsSheet(
            entries = remember(state.listsChapters, state.chapters, state.sections) {
                if (state.listsChapters) state.chapters.withIndex().toList() else TextContents.entriesOf(state.sections)
            },
            current = if (state.listsChapters) state.chapter else state.section,
            onSelect = {
                viewModel.showDialog(null)
                if (state.listsChapters) viewModel.openChapterAt(it) else viewModel.jumpTo(it)
            },
            onDismissRequest = { viewModel.showDialog(null) },
        )
        TextReaderViewModel.Dialog.Search -> TextSearchSheet(
            search = state.search,
            sections = state.sections,
            onQueryChange = viewModel::search,
            onSelect = {
                viewModel.showDialog(null)
                viewModel.jumpTo(it.section, found = it.start until it.end)
            },
            onDismissRequest = { viewModel.showDialog(null) },
        )
        TextReaderViewModel.Dialog.Settings -> SettingsSheet(
            preferences = viewModel.preferences,
            onDismissRequest = { viewModel.showDialog(null) },
        )
        null -> Unit
    }

    state.definedText?.let { DictionarySheet(word = it, onDismissRequest = { viewModel.define(null) }) }

    state.openHighlight?.let { highlight ->
        val context = LocalContext.current
        HighlightSheet(
            highlight = highlight,
            title = state.title,
            author = state.author,
            onSave = viewModel::saveOpenHighlight,
            onDelete = viewModel::deleteOpenHighlight,
            onCopy = { context.copyToClipboard(state.title, highlight.quote) },
            onOpen = null,
            onDismissRequest = viewModel::closeHighlight,
            startsWithNote = highlight.id < 0,
        )
    }
}

/** Offers the place that was left through the contents, a link or a search. */
@Composable
private fun ReturnBar(progress: Int, viewModel: TextReaderViewModel) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = MaterialTheme.padding.small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = viewModel::jumpBack, modifier = Modifier.weight(1f)) {
                Text(stringResource(MR.strings.text_reader_return, progress / 100))
            }
            IconButton(onClick = viewModel::forgetJump) {
                Icon(MaterialSymbols.Rounded.Close, stringResource(MR.strings.text_reader_stay))
            }
        }
    }
}

@Composable
private fun BottomBar(state: TextReaderViewModel.State, viewModel: TextReaderViewModel) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = MaterialTheme.padding.small),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = viewModel::openPrevious, enabled = state.hasPrevious) {
                Icon(MaterialSymbols.Rounded.SkipPrevious, stringResource(MR.strings.text_reader_previous))
            }
            IconButton(onClick = { viewModel.showDialog(TextReaderViewModel.Dialog.Contents) }) {
                Icon(MaterialSymbols.Rounded.FormatListNumbered, stringResource(MR.strings.text_reader_contents))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = stringResource(MR.strings.text_reader_percent, state.progress / 100),
                    style = MaterialTheme.typography.labelLarge,
                )
                if (state.minutesLeft > 0) {
                    Text(
                        text = stringResource(MR.strings.text_reader_minutes_left, state.minutesLeft),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
            IconButton(onClick = { viewModel.setReadingAloud(!state.isReadingAloud) }) {
                if (state.isReadingAloud) {
                    Icon(MaterialSymbols.Rounded.Stop, stringResource(MR.strings.read_aloud_stop))
                } else {
                    Icon(MaterialSymbols.Rounded.VolumeUp, stringResource(MR.strings.read_aloud))
                }
            }
            IconButton(onClick = { viewModel.showDialog(TextReaderViewModel.Dialog.Settings) }) {
                Icon(MaterialSymbols.Rounded.Settings, stringResource(MR.strings.action_settings))
            }
            IconButton(onClick = viewModel::openNext, enabled = state.hasNext) {
                Icon(MaterialSymbols.Rounded.SkipNext, stringResource(MR.strings.action_next))
            }
        }
    }
}

@Composable
private fun ContentsSheet(
    entries: List<IndexedValue<String>>,
    current: Int,
    onSelect: (Int) -> Unit,
    onDismissRequest: () -> Unit,
) {
    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        val open = entries.indexOfLast { it.index <= current }
        Column {
            Text(
                text = stringResource(MR.strings.text_reader_contents),
                modifier = Modifier
                    .padding(horizontal = MaterialTheme.padding.large)
                    .padding(top = MaterialTheme.padding.large, bottom = MaterialTheme.padding.small)
                    .semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
            )
            LazyColumn(state = rememberLazyListState(initialFirstVisibleItemIndex = open.coerceAtLeast(0))) {
                itemsIndexed(entries) { position, (index, title) ->
                    Text(
                        text = title,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(index) }
                            .padding(horizontal = MaterialTheme.padding.large, vertical = MaterialTheme.padding.medium),
                        color = if (position == open) MaterialTheme.colorScheme.primary else Color.Unspecified,
                        fontWeight = if (position == open) FontWeight.Bold else null,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsSheet(preferences: TextReaderPreferences, onDismissRequest: () -> Unit) {
    val fontSize by preferences.fontSize.collectAsState()
    val lineHeight by preferences.lineHeight.collectAsState()
    val margin by preferences.margin.collectAsState()
    val speechRate by preferences.speechRate.collectAsState()
    val font by preferences.font.collectAsState()
    val alignment by preferences.alignment.collectAsState()
    val themePreference = preferences.theme(isAppDark = isSystemInDarkTheme())
    val theme by themePreference.collectAsState()

    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(vertical = MaterialTheme.padding.medium),
        ) {
            SliderItem(
                value = fontSize,
                valueRange = TextReaderPreferences.FONT_SIZES,
                label = stringResource(MR.strings.text_reader_font_size),
                onChange = preferences.fontSize::set,
            )
            SliderItem(
                value = lineHeight / LINE_HEIGHT_STEP,
                valueRange = TextReaderPreferences.LINE_HEIGHTS.let {
                    it.first / LINE_HEIGHT_STEP..it.last / LINE_HEIGHT_STEP
                },
                label = stringResource(MR.strings.text_reader_line_height),
                valueString = stringResource(MR.strings.text_reader_percent, lineHeight),
                onChange = { preferences.lineHeight.set(it * LINE_HEIGHT_STEP) },
            )
            SliderItem(
                value = margin / MARGIN_STEP,
                valueRange = TextReaderPreferences.MARGINS.let { it.first / MARGIN_STEP..it.last / MARGIN_STEP },
                label = stringResource(MR.strings.text_reader_margin),
                valueString = margin.toString(),
                onChange = { preferences.margin.set(it * MARGIN_STEP) },
            )
            SliderItem(
                value = speechRate / SPEECH_RATE_STEP,
                valueRange = TextReaderPreferences.SPEECH_RATES.let {
                    it.first / SPEECH_RATE_STEP..it.last / SPEECH_RATE_STEP
                },
                label = stringResource(MR.strings.read_aloud_speed),
                valueString = stringResource(MR.strings.text_reader_percent, speechRate),
                onChange = { preferences.speechRate.set(it * SPEECH_RATE_STEP) },
            )
            SettingsChipRow(MR.strings.text_reader_theme) {
                TextReaderPreferences.Theme.entries.forEach {
                    FilterChip(
                        selected = it == theme,
                        onClick = { themePreference.set(it) },
                        label = { Text(stringResource(it.titleRes)) },
                    )
                }
            }
            SettingsChipRow(MR.strings.text_reader_font) {
                TextReaderPreferences.Font.entries.forEach {
                    FilterChip(
                        selected = it == font,
                        onClick = { preferences.font.set(it) },
                        label = { Text(stringResource(it.titleRes)) },
                    )
                }
            }
            SettingsChipRow(MR.strings.text_reader_alignment) {
                TextReaderPreferences.Alignment.entries.forEach {
                    FilterChip(
                        selected = it == alignment,
                        onClick = { preferences.alignment.set(it) },
                        label = { Text(stringResource(it.titleRes)) },
                    )
                }
            }
        }
    }
}

private const val LINE_HEIGHT_STEP = 10
private const val MARGIN_STEP = 4
private const val SPEECH_RATE_STEP = 10
