package eu.kanade.tachiyomi.ui.browse.extension.novel

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import eu.kanade.tachiyomi.source.novel.NovelPlugin
import eu.kanade.tachiyomi.source.novel.NovelPluginListing
import eu.kanade.tachiyomi.source.novel.NovelPluginManager
import eu.kanade.tachiyomi.util.system.LocaleHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import logcat.LogPriority
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.logcat
import tachiyomi.i18n.MR
import kotlin.time.Duration.Companion.seconds

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class NovelExtensionsViewModel(
    private val pluginManager: NovelPluginManager,
    private val context: Context,
) : ViewModel() {

    private val searchQuery = MutableStateFlow<String?>(null)
    private val progress = MutableStateFlow(Progress())
    private val dialog = MutableStateFlow<Dialog?>(null)

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    private val lists = combine(
        pluginManager.installed,
        pluginManager.available,
        searchQuery,
    ) { installed, available, query ->
        val installedIds = installed.map { it.listing.id }.toSet()
        val newest = available.associateBy { it.id }
        Lists(
            installed = installed
                .filter { it.listing.matches(query) }
                .map { plugin ->
                    Installed(plugin, newest[plugin.listing.id]?.takeIf { it.isNewerThan(plugin.listing) })
                },
            available = available
                .filter { it.id !in installedIds && it.matches(query) }
                .groupBy { it.language }
                .toSortedMap(LocaleHelper.comparator),
        )
    }

    val state: StateFlow<State> = combine(
        lists,
        pluginManager.repositories,
        progress,
        dialog,
        searchQuery,
    ) { lists, repositories, progress, dialog, query ->
        State(
            isLoading = false,
            isRefreshing = progress.isRefreshing,
            repositories = repositories.sorted(),
            updates = lists.installed.filter { it.update != null },
            installed = lists.installed.filter { it.update == null },
            available = lists.available,
            workingOn = progress.workingOn,
            isSearching = !query.isNullOrBlank(),
            dialog = dialog,
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), State())

    init {
        refresh()
    }

    private fun NovelPluginListing.matches(query: String?): Boolean =
        query.isNullOrBlank() || name.contains(query.trim(), ignoreCase = true) ||
            site.contains(query.trim(), ignoreCase = true)

    fun search(query: String?) {
        searchQuery.value = query
    }

    fun refresh() {
        viewModelScope.launch {
            progress.update { it.copy(isRefreshing = true) }
            pluginManager.refresh().forEach { url ->
                _messages.send(context.stringResource(MR.strings.novel_repository_failed, url))
            }
            progress.update { it.copy(isRefreshing = false) }
        }
    }

    fun install(listing: NovelPluginListing) {
        if (listing.id in progress.value.workingOn) return
        progress.update { it.copy(workingOn = it.workingOn + listing.id) }
        viewModelScope.launch {
            try {
                pluginManager.install(listing)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e)
                _messages.send(
                    context.stringResource(MR.strings.novel_extension_failed, listing.name, e.message.orEmpty()),
                )
            } finally {
                progress.update { it.copy(workingOn = it.workingOn - listing.id) }
            }
        }
    }

    fun updateAll() = state.value.updates.mapNotNull { it.update }.forEach(::install)

    fun uninstall(plugin: NovelPlugin) {
        dismissDialog()
        viewModelScope.launch { val _ = pluginManager.uninstall(plugin) }
    }

    fun addRepository(url: String) {
        dialog.value = Dialog.AddRepository(isWorking = true)
        viewModelScope.launch {
            try {
                pluginManager.addRepository(url.trim())
                dismissDialog()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.WARN, e)
                dialog.value = Dialog.AddRepository(error = e.message.orEmpty())
            }
        }
    }

    fun removeRepository(url: String) {
        viewModelScope.launch { pluginManager.removeRepository(url) }
    }

    fun showDialog(shown: Dialog) {
        dialog.value = shown
    }

    fun dismissDialog() {
        dialog.value = null
    }

    private data class Progress(val isRefreshing: Boolean = false, val workingOn: Set<String> = emptySet())

    private class Lists(val installed: List<Installed>, val available: Map<String, List<NovelPluginListing>>)

    data class Installed(val plugin: NovelPlugin, val update: NovelPluginListing?)

    sealed interface Dialog {
        data object Repositories : Dialog
        data class AddRepository(val isWorking: Boolean = false, val error: String? = null) : Dialog
        data class Uninstall(val plugin: NovelPlugin) : Dialog
    }

    @Immutable
    data class State(
        val isLoading: Boolean = true,
        val isRefreshing: Boolean = false,
        val repositories: List<String> = emptyList(),
        val updates: List<Installed> = emptyList(),
        val installed: List<Installed> = emptyList(),
        val available: Map<String, List<NovelPluginListing>> = emptyMap(),
        val workingOn: Set<String> = emptySet(),
        val isSearching: Boolean = false,
        val dialog: Dialog? = null,
    ) {
        val isEmpty = updates.isEmpty() && installed.isEmpty() && available.isEmpty()
    }
}
