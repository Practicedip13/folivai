package eu.kanade.tachiyomi.ui.paper

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.kanade.presentation.paper.PaperReadingScreen
import eu.kanade.tachiyomi.ui.base.activity.BaseActivity
import eu.kanade.tachiyomi.util.view.setComposeContent
import mihon.app.di.AppGraph
import mihon.core.metro.metroGraph

/** Times the reading of a paper book, and asks which page it stopped at. */
class PaperReadingActivity : BaseActivity() {

    private val graph: AppGraph by lazy { metroGraph() }

    private val viewModel by viewModels<PaperReadingViewModel> { graph.viewModelFactory }

    override fun onCreate(savedInstanceState: Bundle?) {
        registerSecureActivity(this)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        super.onCreate(savedInstanceState)

        setComposeContent {
            val state by viewModel.state.collectAsStateWithLifecycle()

            LaunchedEffect(state.isDone) {
                if (state.isDone) finish()
            }

            PaperReadingScreen(state = state, viewModel = viewModel, onNavigateUp = ::finish)
        }
    }

    companion object {
        fun newIntent(context: Context, mangaId: Long): Intent =
            Intent(context, PaperReadingActivity::class.java).putExtra("manga", mangaId)
    }
}
