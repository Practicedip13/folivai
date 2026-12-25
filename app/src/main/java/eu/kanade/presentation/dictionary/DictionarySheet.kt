package eu.kanade.presentation.dictionary

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AdaptiveSheet
import eu.kanade.tachiyomi.ui.dictionary.DictionaryViewModel

/**
 * The dictionary, over what is being read.
 *
 * @param word to look up, or null to ask for one.
 */
@Composable
fun DictionarySheet(word: String?, onDismissRequest: () -> Unit) {
    val viewModel = metroViewModel<DictionaryViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Turning the phone shouldn't lose the word that was gone to from here
    var isOpened by rememberSaveable(word) { mutableStateOf(false) }
    LaunchedEffect(word) {
        if (!isOpened) viewModel.open(word)
        isOpened = true
    }

    AdaptiveSheet(
        onDismissRequest = {
            viewModel.open(null)
            onDismissRequest()
        },
    ) {
        Dictionary(
            state = state,
            onType = viewModel::type,
            onLookUp = viewModel::lookUp,
            onGoBack = viewModel::goBack,
            modifier = Modifier.fillMaxHeight(if (word == null) 0.9f else 0.6f),
            asksForWord = word == null,
        )
    }
}
