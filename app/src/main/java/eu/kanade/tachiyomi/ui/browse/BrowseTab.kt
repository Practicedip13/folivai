package eu.kanade.tachiyomi.ui.browse

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.result.ResultEffect
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.browse.DiscoverScreen
import eu.kanade.presentation.browse.SourceOptionsDialog
import eu.kanade.tachiyomi.ui.browse.source.SourcesViewModel
import eu.kanade.tachiyomi.ui.home.TopLevelRoute
import eu.kanade.tachiyomi.ui.main.MainActivity
import mihon.core.navigation.BrowseSourceRoute
import mihon.core.navigation.ExtensionsRoute
import mihon.core.navigation.GlobalSearchRoute
import mihon.core.navigation.LocalNavigator
import mihon.core.navigation.MigrateSourcesRoute
import mihon.core.navigation.SourcesFilterRoute
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun BrowseTab() {
    val context = LocalContext.current
    val navigator = LocalNavigator.current
    val viewModel = metroViewModel<SourcesViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    DiscoverScreen(
        state = state,
        snackbarHostState = snackbarHostState,
        onSearch = { navigator.push(GlobalSearchRoute()) },
        onOpenSource = { source, listing -> navigator.push(BrowseSourceRoute(source.id, listing.query)) },
        onLongClickSource = viewModel::showSourceDialog,
        onOpenExtensions = { showNovels -> navigator.push(ExtensionsRoute(showNovels)) },
        onFilter = { navigator.push(SourcesFilterRoute) },
        onMigrate = { navigator.push(MigrateSourcesRoute) },
    )

    state.dialog?.let { dialog ->
        SourceOptionsDialog(
            source = dialog.source,
            onClickPin = {
                viewModel.togglePin(dialog.source)
                viewModel.closeDialog()
            },
            onClickDisable = {
                viewModel.toggleSource(dialog.source)
                viewModel.closeDialog()
            },
            onDismiss = viewModel::closeDialog,
        )
    }

    val internalError = stringResource(MR.strings.internal_error)
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                SourcesViewModel.Event.FailedFetchingSources -> snackbarHostState.showSnackbar(internalError)
            }
        }
    }

    LaunchedEffect(Unit) {
        (context as? MainActivity)?.ready = true
    }

    ResultEffect<Unit>(resultKey = TopLevelRoute.Browse.reselectEventKey) {
        navigator.push(GlobalSearchRoute())
    }
}
