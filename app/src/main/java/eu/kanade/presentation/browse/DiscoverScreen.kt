package eu.kanade.presentation.browse

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.icerock.moko.resources.StringResource
import eu.kanade.presentation.browse.components.BaseSourceItem
import eu.kanade.presentation.browse.components.SourceIcon
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.AppBarActions
import eu.kanade.presentation.util.libraryTitleRes
import eu.kanade.tachiyomi.ui.browse.source.SourcesViewModel
import eu.kanade.tachiyomi.ui.browse.source.browse.BrowseSourceViewModel.Listing
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Add
import mihon.icons.materialsymbols.rounded.Search
import mihon.icons.materialsymbols.roundedfilled.Extension
import mihon.icons.materialsymbols.roundedfilled.Keep
import tachiyomi.domain.manga.model.ContentType
import tachiyomi.domain.source.model.Pin
import tachiyomi.domain.source.model.Source
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.ScrollbarLazyColumn
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.LoadingScreen
import tachiyomi.presentation.core.util.plus
import tachiyomi.source.local.isFileBased

@Composable
fun DiscoverScreen(
    state: SourcesViewModel.State,
    snackbarHostState: SnackbarHostState,
    onSearch: () -> Unit,
    onOpenSource: (Source, Listing) -> Unit,
    onLongClickSource: (Source) -> Unit,
    onOpenExtensions: (showNovels: Boolean) -> Unit,
    onFilter: () -> Unit,
    onMigrate: () -> Unit,
) {
    Scaffold(
        topBar = { scrollBehavior ->
            AppBar(
                title = stringResource(MR.strings.discover),
                actions = {
                    AppBarActions(
                        listOf(
                            AppBar.Action(
                                title = stringResource(MR.strings.label_extensions),
                                icon = MaterialSymbols.RoundedFilled.Extension,
                                onClick = { onOpenExtensions(false) },
                            ),
                            AppBar.OverflowAction(stringResource(MR.strings.action_filter), onFilter),
                            AppBar.OverflowAction(stringResource(MR.strings.label_migration), onMigrate),
                        ),
                    )
                },
                scrollBehavior = scrollBehavior,
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { contentPadding ->
        if (state.isLoading) {
            LoadingScreen(Modifier.padding(contentPadding))
            return@Scaffold
        }
        ScrollbarLazyColumn(
            contentPadding = contentPadding + PaddingValues(bottom = MaterialTheme.padding.large),
        ) {
            item(key = "search") { SearchField(onClick = onSearch) }

            item(key = "books") {
                SectionTitle(MR.strings.discover_your_books)
                BookTiles(state.books, onClick = { onOpenSource(it, Listing.Popular) }, onLongClickSource)
            }

            state.lastUsed?.let { source ->
                item(key = "last-used") {
                    SectionTitle(MR.strings.last_used_source)
                    SourceRow(source, onOpenSource, onLongClickSource)
                }
            }
            sources(ContentType.Novel, state.novels, onOpenSource, onLongClickSource) { onOpenExtensions(true) }
            sources(ContentType.Manga, state.manga, onOpenSource, onLongClickSource) { onOpenExtensions(false) }
        }
    }
}

private fun LazyListScope.sources(
    type: ContentType,
    sources: List<Source>,
    onOpenSource: (Source, Listing) -> Unit,
    onLongClickSource: (Source) -> Unit,
    onAdd: () -> Unit,
) {
    item(key = "title-$type") { SectionTitle(type.libraryTitleRes) }
    items(sources, key = { "source-${it.id}" }) { source ->
        SourceRow(source, onOpenSource, onLongClickSource, Modifier.animateItem())
    }
    if (sources.isEmpty()) {
        item(key = "add-$type") { AddExtension(onClick = onAdd) }
    }
}

@Composable
private fun SearchField(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MaterialTheme.padding.medium, vertical = MaterialTheme.padding.small),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier.heightIn(min = 56.dp).padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(MaterialSymbols.Rounded.Search, contentDescription = null)
            Text(
                text = stringResource(MR.strings.discover_search),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}

@Composable
private fun SectionTitle(title: StringResource) {
    Text(
        text = stringResource(title),
        modifier = Modifier
            .padding(horizontal = MaterialTheme.padding.medium)
            .padding(top = MaterialTheme.padding.large, bottom = MaterialTheme.padding.small)
            .semantics { heading() },
        style = MaterialTheme.typography.titleLarge,
    )
}

@Composable
private fun BookTiles(sources: List<Source>, onClick: (Source) -> Unit, onLongClick: (Source) -> Unit) {
    Column(
        modifier = Modifier.padding(horizontal = MaterialTheme.padding.medium),
        verticalArrangement = Arrangement.spacedBy(TILE_SPACING),
    ) {
        sources.chunked(2).forEach { row ->
            Row(
                modifier = Modifier.height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(TILE_SPACING),
            ) {
                row.forEach { source ->
                    BookTile(source, { onClick(source) }, { onLongClick(source) }, Modifier.weight(1f).fillMaxHeight())
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun BookTile(source: Source, onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier
            .clip(MaterialTheme.shapes.large)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.padding(MaterialTheme.padding.medium),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
        ) {
            SourceIcon(source)
            Text(
                text = source.name,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleSmall,
            )
        }
    }
}

@Composable
private fun SourceRow(
    source: Source,
    onOpen: (Source, Listing) -> Unit,
    onLongClick: (Source) -> Unit,
    modifier: Modifier = Modifier,
) {
    BaseSourceItem(
        source = source,
        modifier = modifier,
        onClickItem = { onOpen(source, Listing.Popular) },
        onLongClickItem = { onLongClick(source) },
        action = {
            if (Pin.Actual in source.pin) {
                Icon(
                    imageVector = MaterialSymbols.RoundedFilled.Keep,
                    contentDescription = stringResource(MR.strings.pinned_sources),
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.tertiary,
                )
            }
            if (source.supportsLatest) {
                TextButton(onClick = { onOpen(source, Listing.Latest) }) {
                    Text(stringResource(MR.strings.latest))
                }
            }
        },
    )
}

@Composable
private fun AddExtension(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(horizontal = MaterialTheme.padding.medium),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(MaterialTheme.padding.medium),
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(MaterialSymbols.Rounded.Add, contentDescription = null)
            Text(stringResource(MR.strings.discover_no_sources), style = MaterialTheme.typography.titleSmall)
        }
    }
}

private val TILE_SPACING = 12.dp

@Composable
fun SourceOptionsDialog(
    source: Source,
    onClickPin: () -> Unit,
    onClickDisable: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        title = {
            Text(text = source.visualName)
        },
        text = {
            Column {
                val textId = if (Pin.Pinned in source.pin) MR.strings.action_unpin else MR.strings.action_pin
                Text(
                    text = stringResource(textId),
                    modifier = Modifier
                        .clickable(onClick = onClickPin)
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                )
                if (!source.isFileBased()) {
                    Text(
                        text = stringResource(MR.strings.action_disable),
                        modifier = Modifier
                            .clickable(onClick = onClickDisable)
                            .fillMaxWidth()
                            .padding(vertical = 16.dp),
                    )
                }
            }
        },
        onDismissRequest = onDismiss,
        confirmButton = {},
    )
}
