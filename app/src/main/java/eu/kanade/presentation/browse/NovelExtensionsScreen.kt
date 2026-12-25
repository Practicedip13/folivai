package eu.kanade.presentation.browse

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import eu.kanade.presentation.browse.components.BaseBrowseItem
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.source.novel.NovelPluginListing
import eu.kanade.tachiyomi.source.novel.NovelPluginManager
import eu.kanade.tachiyomi.ui.browse.extension.novel.NovelExtensionsViewModel
import eu.kanade.tachiyomi.ui.browse.extension.novel.NovelExtensionsViewModel.Dialog
import eu.kanade.tachiyomi.ui.browse.extension.novel.NovelExtensionsViewModel.Installed
import eu.kanade.tachiyomi.util.system.LocaleHelper
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.AutoStories
import mihon.icons.materialsymbols.rounded.Delete
import mihon.icons.materialsymbols.rounded.Download
import mihon.icons.materialsymbols.rounded.Settings
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.FastScrollLazyColumn
import tachiyomi.presentation.core.components.material.PullRefresh
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.components.material.topSmallPaddingValues
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.LoadingScreen
import tachiyomi.presentation.core.util.plus

@Composable
fun NovelExtensionsScreen(
    state: NovelExtensionsViewModel.State,
    contentPadding: PaddingValues,
    viewModel: NovelExtensionsViewModel,
    onOpen: (Installed) -> Unit,
    onOpenSettings: (Installed) -> Unit,
) {
    PullRefresh(
        refreshing = state.isRefreshing,
        onRefresh = viewModel::refresh,
        enabled = state.repositories.isNotEmpty(),
    ) {
        when {
            state.isLoading -> LoadingScreen(Modifier.padding(contentPadding))
            state.repositories.isEmpty() && state.isEmpty && !state.isSearching -> AddFirstRepository(
                contentPadding = contentPadding,
                onAddOfficial = { viewModel.addRepository(NovelPluginManager.LNREADER_REPOSITORY) },
                onAddLink = { viewModel.showDialog(Dialog.AddRepository()) },
            )
            state.isEmpty && state.isRefreshing -> LoadingScreen(Modifier.padding(contentPadding))
            state.isEmpty -> EmptyScreen(
                stringRes = MR.strings.no_results_found,
                modifier = Modifier.padding(contentPadding),
            )
            else -> NovelExtensionList(state, contentPadding, viewModel, onOpen, onOpenSettings)
        }
    }

    when (val dialog = state.dialog) {
        Dialog.Repositories -> RepositoriesDialog(
            repositories = state.repositories,
            onAdd = { viewModel.showDialog(Dialog.AddRepository()) },
            onRemove = viewModel::removeRepository,
            onDismissRequest = viewModel::dismissDialog,
        )
        is Dialog.AddRepository -> AddRepositoryDialog(
            dialog = dialog,
            canAddOfficial = NovelPluginManager.LNREADER_REPOSITORY !in state.repositories,
            onAdd = viewModel::addRepository,
            onDismissRequest = viewModel::dismissDialog,
        )
        is Dialog.Uninstall -> AlertDialog(
            onDismissRequest = viewModel::dismissDialog,
            title = { Text(stringResource(MR.strings.novel_extension_uninstall, dialog.plugin.listing.name)) },
            text = { Text(stringResource(MR.strings.novel_extension_uninstall_info)) },
            confirmButton = {
                TextButton(onClick = { viewModel.uninstall(dialog.plugin) }) {
                    Text(stringResource(MR.strings.ext_uninstall))
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissDialog) { Text(stringResource(MR.strings.action_cancel)) }
            },
        )
        null -> Unit
    }
}

@Composable
private fun AddFirstRepository(contentPadding: PaddingValues, onAddOfficial: () -> Unit, onAddLink: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(MaterialTheme.padding.large),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = MaterialSymbols.Rounded.AutoStories,
            contentDescription = null,
            modifier = Modifier.size(56.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = stringResource(MR.strings.novel_extensions_empty_title),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(MR.strings.novel_extensions_empty_info),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
        Button(onClick = onAddOfficial) { Text(stringResource(MR.strings.novel_extensions_add_official)) }
        TextButton(onClick = onAddLink) { Text(stringResource(MR.strings.novel_extensions_add_link)) }
    }
}

@Composable
private fun NovelExtensionList(
    state: NovelExtensionsViewModel.State,
    contentPadding: PaddingValues,
    viewModel: NovelExtensionsViewModel,
    onOpen: (Installed) -> Unit,
    onOpenSettings: (Installed) -> Unit,
) {
    val context = LocalContext.current

    fun LazyListScope.installedItems(extensions: List<Installed>) = items(
        items = extensions,
        key = { "installed-${it.plugin.listing.id}" },
        contentType = { "installed" },
    ) { extension ->
        NovelExtensionItem(
            listing = extension.update ?: extension.plugin.listing,
            isWorking = extension.plugin.listing.id in state.workingOn,
            onClick = { onOpen(extension) },
            modifier = Modifier.animateItem(),
        ) {
            extension.update?.let { update ->
                IconButton(onClick = { viewModel.install(update) }) {
                    Icon(MaterialSymbols.Rounded.Download, stringResource(MR.strings.ext_update))
                }
            }
            if (extension.plugin.details.settings.isNotEmpty()) {
                IconButton(onClick = { onOpenSettings(extension) }) {
                    Icon(MaterialSymbols.Rounded.Settings, stringResource(MR.strings.action_settings))
                }
            }
            IconButton(onClick = { viewModel.showDialog(Dialog.Uninstall(extension.plugin)) }) {
                Icon(MaterialSymbols.Rounded.Delete, stringResource(MR.strings.ext_uninstall))
            }
        }
    }

    FastScrollLazyColumn(contentPadding = contentPadding + topSmallPaddingValues) {
        if (state.updates.isNotEmpty()) {
            item(key = "updates", contentType = "header") {
                NovelExtensionHeader(stringResource(MR.strings.ext_updates_pending)) {
                    TextButton(onClick = viewModel::updateAll) { Text(stringResource(MR.strings.ext_update_all)) }
                }
            }
            installedItems(state.updates)
        }
        if (state.installed.isNotEmpty()) {
            item(key = "installed", contentType = "header") {
                NovelExtensionHeader(stringResource(MR.strings.ext_installed))
            }
            installedItems(state.installed)
        }
        state.available.forEach { (language, listings) ->
            item(key = "language-$language", contentType = "header") {
                NovelExtensionHeader(LocaleHelper.getSourceDisplayName(language, context))
            }
            items(items = listings, key = { "available-${it.id}" }, contentType = { "available" }) { listing ->
                NovelExtensionItem(
                    listing = listing,
                    isWorking = listing.id in state.workingOn,
                    onClick = { viewModel.install(listing) },
                    modifier = Modifier.animateItem(),
                ) {
                    IconButton(onClick = { viewModel.install(listing) }) {
                        Icon(MaterialSymbols.Rounded.Download, stringResource(MR.strings.ext_install))
                    }
                }
            }
        }
    }
}

@Composable
private fun NovelExtensionHeader(text: String, action: @Composable () -> Unit = {}) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MaterialTheme.padding.medium, vertical = MaterialTheme.padding.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            modifier = Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.titleLarge,
        )
        action()
    }
}

@Composable
private fun NovelExtensionItem(
    listing: NovelPluginListing,
    isWorking: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable () -> Unit,
) {
    val fallback = painterResource(R.drawable.ic_default_source)
    BaseBrowseItem(
        modifier = modifier,
        onClickItem = onClick,
        icon = {
            AsyncImage(
                model = listing.iconUrl,
                contentDescription = null,
                modifier = Modifier.size(44.dp).clip(MaterialTheme.shapes.small),
                placeholder = fallback,
                error = fallback,
            )
        },
        action = {
            if (isWorking) {
                Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                }
            } else {
                actions()
            }
        },
    ) {
        Column(modifier = Modifier.weight(1f).padding(horizontal = MaterialTheme.padding.medium)) {
            Text(
                text = listing.name,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = listing.site.substringAfter("://").trimEnd('/') + " • " + listing.version,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun RepositoriesDialog(
    repositories: List<String>,
    onAdd: () -> Unit,
    onRemove: (String) -> Unit,
    onDismissRequest: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(MR.strings.novel_repositories)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(MR.strings.novel_repositories_info))
                repositories.forEach { url ->
                    Row(
                        modifier = Modifier.padding(top = MaterialTheme.padding.small),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = url,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        IconButton(onClick = { onRemove(url) }) {
                            Icon(MaterialSymbols.Rounded.Delete, stringResource(MR.strings.action_remove))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onAdd) { Text(stringResource(MR.strings.action_add)) } },
        dismissButton = {
            TextButton(onClick = onDismissRequest) { Text(stringResource(MR.strings.action_close)) }
        },
    )
}

@Composable
private fun AddRepositoryDialog(
    dialog: Dialog.AddRepository,
    canAddOfficial: Boolean,
    onAdd: (String) -> Unit,
    onDismissRequest: () -> Unit,
) {
    var url by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(MR.strings.novel_repository_add)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small)) {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    enabled = !dialog.isWorking,
                    label = { Text(stringResource(MR.strings.novel_repository_url)) },
                    supportingText = dialog.error?.let { error -> { Text(error) } },
                    isError = dialog.error != null,
                    singleLine = true,
                )
                if (canAddOfficial) {
                    TextButton(
                        onClick = { onAdd(NovelPluginManager.LNREADER_REPOSITORY) },
                        enabled = !dialog.isWorking,
                    ) {
                        Text(stringResource(MR.strings.novel_extensions_add_official))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onAdd(url) }, enabled = url.isNotBlank() && !dialog.isWorking) {
                Text(stringResource(if (dialog.isWorking) MR.strings.loading else MR.strings.action_add))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) { Text(stringResource(MR.strings.action_cancel)) }
        },
    )
}
