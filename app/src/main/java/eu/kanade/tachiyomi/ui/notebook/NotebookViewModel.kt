package eu.kanade.tachiyomi.ui.notebook

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import tachiyomi.domain.highlight.interactor.DeleteHighlight
import tachiyomi.domain.highlight.interactor.GetHighlights
import tachiyomi.domain.highlight.interactor.SaveHighlight
import tachiyomi.domain.highlight.model.HighlightColor
import tachiyomi.domain.highlight.model.HighlightWithBook
import kotlin.time.Duration.Companion.seconds

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class NotebookViewModel(
    getHighlights: GetHighlights,
    private val saveHighlight: SaveHighlight,
    private val deleteHighlight: DeleteHighlight,
) : ViewModel() {

    private val query = MutableStateFlow<String?>(null)
    private val openId = MutableStateFlow<Long?>(null)

    val state: StateFlow<State> = combine(getHighlights.subscribeAll(), query, openId) { highlights, query, openId ->
        State(
            isLoading = false,
            query = query,
            all = highlights,
            shown = if (query.isNullOrBlank()) highlights else highlights.filter { it.matches(query.trim()) },
            open = highlights.find { it.highlight.id == openId },
        )
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), State())

    private fun HighlightWithBook.matches(query: String) =
        listOfNotNull(highlight.quote, highlight.note, title, author).any { it.contains(query, ignoreCase = true) }

    fun search(newQuery: String?) {
        query.value = newQuery
    }

    fun open(id: Long?) {
        openId.value = id
    }

    fun save(id: Long, note: String, color: HighlightColor) {
        viewModelScope.launch { saveHighlight.awaitUpdate(id, note, color) }
    }

    fun delete(id: Long) {
        openId.value = null
        viewModelScope.launch { deleteHighlight.await(id) }
    }

    @Immutable
    data class State(
        val isLoading: Boolean = true,
        val query: String? = null,
        val all: List<HighlightWithBook> = emptyList(),
        val shown: List<HighlightWithBook> = emptyList(),
        val open: HighlightWithBook? = null,
    )
}
