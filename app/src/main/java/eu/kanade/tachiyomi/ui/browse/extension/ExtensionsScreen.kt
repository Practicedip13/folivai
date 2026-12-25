package eu.kanade.tachiyomi.ui.browse.extension

import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.TabbedScreen
import eu.kanade.tachiyomi.ui.browse.extension.novel.NovelExtensionsViewModel
import eu.kanade.tachiyomi.ui.browse.extension.novel.novelExtensionsTab
import mihon.core.navigation.LocalNavigator
import tachiyomi.i18n.MR

@Composable
fun ExtensionsScreen(showNovels: Boolean) {
    val navigator = LocalNavigator.current
    val mangaViewModel = metroViewModel<ExtensionsViewModel>()
    val novelViewModel = metroViewModel<NovelExtensionsViewModel>()
    val searchQuery by mangaViewModel.searchQuery.collectAsStateWithLifecycle()

    val tabs = listOf(
        extensionsTab(mangaViewModel),
        novelExtensionsTab(novelViewModel),
    )
    TabbedScreen(
        titleRes = MR.strings.label_extensions,
        tabs = tabs,
        state = rememberPagerState(initialPage = if (showNovels) 1 else 0) { tabs.size },
        searchQuery = searchQuery,
        onChangeSearchQuery = {
            mangaViewModel.search(it)
            novelViewModel.search(it)
        },
        navigateUp = navigator::pop,
    )
}
