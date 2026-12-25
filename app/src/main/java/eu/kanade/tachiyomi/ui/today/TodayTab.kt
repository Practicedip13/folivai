package eu.kanade.tachiyomi.ui.today

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.result.LocalResultEventBus
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.more.settings.screen.SettingsBooksScreen
import eu.kanade.presentation.today.GoalDialog
import eu.kanade.presentation.today.TodayScreen
import eu.kanade.tachiyomi.ui.home.TabEvent
import eu.kanade.tachiyomi.ui.main.MainActivity
import eu.kanade.tachiyomi.ui.paper.PaperReadingActivity
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import mihon.core.navigation.BrowseSourceRoute
import mihon.core.navigation.HistoryRoute
import mihon.core.navigation.LocalNavigator
import mihon.core.navigation.MangaRoute
import mihon.core.navigation.NotebookRoute
import mihon.core.navigation.StatsRoute
import tachiyomi.domain.source.model.BookSourceIds

@Composable
fun TodayTab() {
    val navigator = LocalNavigator.current
    val resultEventBus = LocalResultEventBus.current
    val context = LocalContext.current
    val viewModel = metroViewModel<TodayViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showGoalDialog by rememberSaveable { mutableStateOf(false) }

    TodayScreen(
        state = state,
        onContinue = { context.startActivity(ReaderActivity.newIntent(context, it.mangaId, it.chapterId)) },
        onOpenEntry = { navigator.push(MangaRoute(it)) },
        onOpenTimer = { context.startActivity(PaperReadingActivity.newIntent(context, it)) },
        onOpenStats = { navigator.push(StatsRoute) },
        onOpenHistory = { navigator.push(HistoryRoute) },
        onOpenNotebook = { navigator.push(NotebookRoute) },
        onEditGoal = { showGoalDialog = true },
        onAddFiles = { navigator.push(SettingsBooksScreen) },
        onAddPaperBook = { navigator.push(BrowseSourceRoute(BookSourceIds.PAPER, null)) },
        onBrowse = { resultEventBus.sendResult<TabEvent>(TabEvent.Browse()) },
    )

    val activity = state.activity
    if (showGoalDialog && activity != null) {
        GoalDialog(
            goal = activity.goal,
            onConfirm = viewModel::setDailyGoal,
            onDismissRequest = { showGoalDialog = false },
        )
    }

    LaunchedEffect(state.isLoading) {
        if (!state.isLoading) (context as? MainActivity)?.ready = true
    }
}
