package eu.kanade.tachiyomi.ui.browse.extension.novel

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.kanade.presentation.browse.NovelExtensionsScreen
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.TabContent
import eu.kanade.presentation.util.libraryTitleRes
import eu.kanade.tachiyomi.ui.browse.source.browse.BrowseSourceViewModel.Listing
import mihon.core.navigation.BrowseSourceRoute
import mihon.core.navigation.LocalNavigator
import mihon.core.navigation.SourcePreferencesRoute
import tachiyomi.domain.manga.model.ContentType
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun novelExtensionsTab(viewModel: NovelExtensionsViewModel): TabContent {
    val navigator = LocalNavigator.current
    val state by viewModel.state.collectAsStateWithLifecycle()

    return TabContent(
        titleRes = ContentType.Novel.libraryTitleRes,
        badgeNumber = state.updates.size.takeIf { it > 0 },
        searchEnabled = true,
        actions = listOf(
            AppBar.OverflowAction(
                title = stringResource(MR.strings.novel_repositories),
                onClick = { viewModel.showDialog(NovelExtensionsViewModel.Dialog.Repositories) },
            ),
        ),
        content = { contentPadding, snackbarHostState ->
            NovelExtensionsScreen(
                state = state,
                contentPadding = contentPadding,
                viewModel = viewModel,
                onOpen = { navigator.push(BrowseSourceRoute(it.plugin.sourceId, Listing.Popular.query)) },
                onOpenSettings = { navigator.push(SourcePreferencesRoute(it.plugin.sourceId)) },
            )
            LaunchedEffect(viewModel) {
                viewModel.messages.collect { snackbarHostState.showSnackbar(it) }
            }
        },
    )
}
