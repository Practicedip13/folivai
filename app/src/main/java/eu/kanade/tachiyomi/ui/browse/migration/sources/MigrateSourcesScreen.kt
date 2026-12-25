package eu.kanade.tachiyomi.ui.browse.migration.sources

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.browse.MigrateSourceScreen
import eu.kanade.presentation.components.AppBar
import mihon.core.navigation.LocalNavigator
import mihon.core.navigation.MigrateMangaRoute
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun MigrateSourcesScreen() {
    val navigator = LocalNavigator.current
    val viewModel = metroViewModel<MigrateSourceViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()

    Scaffold(
        topBar = { scrollBehavior ->
            AppBar(
                title = stringResource(MR.strings.label_migration),
                navigateUp = navigator::pop,
                scrollBehavior = scrollBehavior,
            )
        },
    ) { contentPadding ->
        MigrateSourceScreen(
            state = state,
            contentPadding = contentPadding,
            onClickItem = { source -> navigator.push(MigrateMangaRoute(source.id)) },
            onToggleSortingDirection = viewModel::toggleSortingDirection,
            onToggleSortingMode = viewModel::toggleSortingMode,
        )
    }
}
