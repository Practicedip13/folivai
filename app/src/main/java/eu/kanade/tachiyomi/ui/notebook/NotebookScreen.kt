package eu.kanade.tachiyomi.ui.notebook

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.SearchToolbar
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.presentation.notebook.HighlightSheet
import eu.kanade.presentation.notebook.QuoteText
import eu.kanade.tachiyomi.ui.textreader.TextReaderActivity
import eu.kanade.tachiyomi.util.system.copyToClipboard
import eu.kanade.tachiyomi.util.system.shareText
import mihon.core.navigation.LocalNavigator
import mihon.core.navigation.MangaRoute
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Share
import tachiyomi.domain.highlight.model.HighlightWithBook
import tachiyomi.domain.highlight.service.toMarkdown
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.LoadingScreen

@Composable
fun NotebookScreen() {
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val viewModel = metroViewModel<NotebookViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val exportTitle = stringResource(MR.strings.notebook_export)

    Scaffold(
        topBar = { scrollBehavior ->
            SearchToolbar(
                titleContent = {
                    Text(
                        text = stringResource(MR.strings.label_notebook),
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                navigateUp = navigator::pop,
                searchQuery = state.query,
                onChangeSearchQuery = viewModel::search,
                actions = {
                    if (state.shown.isNotEmpty()) {
                        IconButton(onClick = { context.shareText(state.shown.toMarkdown(), exportTitle) }) {
                            Icon(MaterialSymbols.Rounded.Share, exportTitle)
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { contentPadding ->
        when {
            state.isLoading -> LoadingScreen(Modifier.padding(contentPadding))
            state.all.isEmpty() -> EmptyScreen(MR.strings.notebook_empty, Modifier.padding(contentPadding))
            state.shown.isEmpty() -> EmptyScreen(MR.strings.no_results_found, Modifier.padding(contentPadding))
            else -> {
                val books = remember(state.shown) { state.shown.groupBy { it.highlight.mangaId }.values.toList() }
                LazyColumn(contentPadding = contentPadding) {
                    books.forEach { highlights ->
                        val first = highlights.first()
                        item(key = "book-${first.highlight.mangaId}") {
                            BookHeader(first, onClick = { navigator.push(MangaRoute(first.highlight.mangaId)) })
                        }
                        items(highlights, key = { it.highlight.id }) {
                            HighlightItem(it, onClick = { viewModel.open(it.highlight.id) })
                        }
                    }
                }
            }
        }
    }

    state.open?.let { open ->
        val highlight = open.highlight
        HighlightSheet(
            highlight = highlight,
            title = open.title,
            author = open.author,
            onSave = { note, color -> viewModel.save(highlight.id, note, color) },
            onDelete = { viewModel.delete(highlight.id) },
            onCopy = { context.copyToClipboard(open.title, highlight.quote) },
            onOpen = {
                viewModel.open(null)
                if (highlight.range == null) {
                    // Typed in from a paper book, which has nothing to open
                    navigator.push(MangaRoute(highlight.mangaId))
                } else {
                    context.startActivity(TextReaderActivity.newIntent(context, highlight))
                }
            },
            onDismissRequest = { viewModel.open(null) },
        )
    }
}

@Composable
private fun BookHeader(book: HighlightWithBook, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = MaterialTheme.padding.medium)
            .padding(top = MaterialTheme.padding.large, bottom = MaterialTheme.padding.small),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MangaCover.Book(data = book.cover, modifier = Modifier.width(36.dp), title = book.title)
        Column {
            Text(
                text = book.title,
                modifier = Modifier.semantics { heading() },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleLarge,
            )
            book.author?.let {
                Text(
                    text = it,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun HighlightItem(item: HighlightWithBook, onClick: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(
            modifier = Modifier.padding(MaterialTheme.padding.medium),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
        ) {
            QuoteText(highlight = item.highlight)
            if (item.highlight.note.isNotEmpty()) {
                Text(
                    text = item.highlight.note,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        HorizontalDivider(modifier = Modifier.padding(horizontal = MaterialTheme.padding.medium))
    }
}
