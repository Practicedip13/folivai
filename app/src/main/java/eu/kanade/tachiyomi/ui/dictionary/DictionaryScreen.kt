package eu.kanade.tachiyomi.ui.dictionary

import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.dictionary.Dictionary
import mihon.core.navigation.LocalNavigator
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun DictionaryScreen() {
    val navigator = LocalNavigator.current
    val viewModel = metroViewModel<DictionaryViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()

    Scaffold(
        topBar = { AppBar(title = stringResource(MR.strings.label_dictionary), navigateUp = navigator::pop) },
    ) { contentPadding ->
        Dictionary(
            state = state,
            onType = viewModel::type,
            onLookUp = viewModel::lookUp,
            onGoBack = viewModel::goBack,
            modifier = Modifier.padding(contentPadding).imePadding(),
            asksForWord = true,
        )
    }
}
