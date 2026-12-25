package tachiyomi.presentation.widget

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.core.security.SecurityPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.history.interactor.GetHistory
import tachiyomi.domain.reading.interactor.GetReadingActivity
import tachiyomi.domain.updates.interactor.GetUpdates

@Inject
class WidgetManager(
    private val getUpdates: GetUpdates,
    private val getHistory: GetHistory,
    private val getReadingActivity: GetReadingActivity,
    private val securityPreferences: SecurityPreferences,
) {

    context(context: Context)
    fun init(scope: CoroutineScope) {
        scope.launch(Dispatchers.Default) {
            val manager = GlanceAppWidgetManager(context)
            val placed = (updatesWidgets + ReadingGlanceWidget()).filter {
                manager.getGlanceIds(it.javaClass).isNotEmpty()
            }
            placedWidgets.update { it + placed.map { widget -> widget.javaClass } }
        }

        watch(scope, updatesWidgets) {
            getUpdates.subscribe(read = false, after = BaseUpdatesGridGlanceWidget.DateLimit)
                .map { updates -> updates.map { it.chapterId }.toSet() }
        }
        watch(scope, listOf(ReadingGlanceWidget())) {
            combine(getHistory.subscribe("").map { it.firstOrNull()?.mangaId }, getReadingActivity.subscribe(), ::Pair)
        }
    }

    /** Updates [group] when [changes] tells of something else. Only watches while one of it is on the home screen. */
    @OptIn(ExperimentalCoroutinesApi::class)
    context(context: Context)
    private fun watch(scope: CoroutineScope, group: List<GlanceAppWidget>, changes: () -> Flow<Any>) {
        placedWidgets
            .map { placed -> group.any { it.javaClass in placed } }
            .distinctUntilChanged()
            .flatMapLatest { hasWidgets ->
                if (hasWidgets) {
                    combine(changes(), securityPreferences.useAuthenticator.changes(), ::Pair)
                } else {
                    emptyFlow()
                }
            }
            .distinctUntilChanged()
            .onEach {
                try {
                    group.forEach { it.updateAll(context) }
                } catch (e: Exception) {
                    this@WidgetManager.logcat(LogPriority.ERROR, e) { "Failed to update widget" }
                }
            }
            .flowOn(Dispatchers.Default)
            .launchIn(scope)
    }

    companion object {
        private val updatesWidgets: List<GlanceAppWidget>
            get() = listOf(UpdatesGridGlanceWidget(), UpdatesGridCoverScreenGlanceWidget())

        private val placedWidgets = MutableStateFlow(emptySet<Class<out GlanceAppWidget>>())

        internal fun onWidgetEnabled(widget: GlanceAppWidget) {
            placedWidgets.update { it + widget.javaClass }
        }

        internal fun onWidgetDisabled(widget: GlanceAppWidget) {
            placedWidgets.update { it - widget.javaClass }
        }
    }
}
