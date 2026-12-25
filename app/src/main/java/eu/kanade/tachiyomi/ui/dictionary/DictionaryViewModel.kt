package eu.kanade.tachiyomi.ui.dictionary

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tachiyomi.domain.dictionary.interactor.LookUpWord
import tachiyomi.domain.dictionary.interactor.SuggestWords
import tachiyomi.domain.dictionary.model.DictionaryEntry
import kotlin.time.Duration.Companion.milliseconds

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class DictionaryViewModel(
    private val lookUpWord: LookUpWord,
    private val suggestWords: SuggestWords,
) : ViewModel() {

    val state: StateFlow<State>
        field = MutableStateFlow(State())

    private var job: Job? = null

    /** Starts over, at [word] if there is one. */
    fun open(word: String?) {
        job?.cancel()
        state.value = State()
        if (word != null) show(word, trail = emptyList())
    }

    fun type(query: String) {
        job?.cancel()
        state.update { State(query = query, suggestions = it.suggestions.takeIf { query.isNotBlank() }) }
        if (query.isBlank()) return
        job = viewModelScope.launch {
            delay(100.milliseconds)
            val suggestions = suggestWords.await(query)
            state.update { it.copy(suggestions = suggestions) }
        }
    }

    fun lookUp(word: String) {
        if (word.isBlank()) return
        val current = state.value
        show(word, trail = if (current.entries == null) current.trail else current.trail + current.query)
    }

    fun goBack() {
        val trail = state.value.trail
        show(trail.lastOrNull() ?: return, trail.dropLast(1))
    }

    private fun show(word: String, trail: List<String>) {
        job?.cancel()
        job = viewModelScope.launch {
            val entries = lookUpWord.await(word)
            state.value = State(query = word.trim(), entries = entries, trail = trail)
        }
    }

    @Immutable
    data class State(
        val query: String = "",
        /** What was found, or null while a word is being typed. */
        val entries: List<DictionaryEntry>? = null,
        val suggestions: List<String>? = null,
        /** The words that led to this one. */
        val trail: List<String> = emptyList(),
    )
}
