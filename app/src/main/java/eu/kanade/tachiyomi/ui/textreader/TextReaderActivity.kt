package eu.kanade.tachiyomi.ui.textreader

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import eu.kanade.presentation.textreader.TextReaderScreen
import eu.kanade.tachiyomi.ui.base.activity.BaseActivity
import eu.kanade.tachiyomi.ui.webview.WebViewActivity
import eu.kanade.tachiyomi.util.system.openInBrowser
import eu.kanade.tachiyomi.util.view.setComposeContent
import kotlinx.coroutines.launch
import mihon.app.di.AppGraph
import mihon.core.metro.metroGraph
import tachiyomi.domain.highlight.model.Highlight
import tachiyomi.presentation.core.util.collectAsState

/** Reads novels and books. Manga is read in [eu.kanade.tachiyomi.ui.reader.ReaderActivity]. */
class TextReaderActivity : BaseActivity() {

    private val graph: AppGraph by lazy { metroGraph() }

    private val viewModel by viewModels<TextReaderViewModel> { graph.viewModelFactory }

    override fun onCreate(savedInstanceState: Bundle?) {
        registerSecureActivity(this)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        super.onCreate(savedInstanceState)
        viewModel.setAppDark(resources.configuration.isNightMode())

        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE

        setComposeContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            val style by viewModel.style.collectAsStateWithLifecycle()
            val keepScreenOn by graph.readerPreferences.keepScreenOn.collectAsState()

            LaunchedEffect(state.menuVisible) {
                if (state.menuVisible) {
                    insetsController.show(WindowInsetsCompat.Type.systemBars())
                } else {
                    insetsController.hide(WindowInsetsCompat.Type.systemBars())
                }
            }

            TextReaderScreen(
                state = state,
                style = style,
                keepScreenOn = keepScreenOn || state.isReadingAloud,
                viewModel = viewModel,
                onOpenExternalLink = { openInBrowser(it) },
                onOpenInWebView = ::openInWebView.takeIf { viewModel.isOnline },
                onNavigateUp = ::finish,
            )
        }
    }

    private fun openInWebView() {
        lifecycleScope.launch {
            val page = viewModel.getChapterWebPage() ?: return@launch
            startActivity(
                WebViewActivity.newIntent(this@TextReaderActivity, page.url, page.sourceId, page.title),
            )
        }
    }

    private fun Configuration.isNightMode(): Boolean =
        uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    override fun onResume() {
        super.onResume()
        viewModel.startReadTimer()
    }

    override fun onPause() {
        viewModel.saveHistory()
        super.onPause()
    }

    override fun onStop() {
        // Android may stop the app at any moment once it is out of sight, and the voice with it
        viewModel.setReadingAloud(false)
        super.onStop()
    }

    companion object {
        fun newIntent(context: Context, mangaId: Long, chapterId: Long): Intent {
            return Intent(context, TextReaderActivity::class.java)
                .putExtra("manga", mangaId)
                .putExtra("chapter", chapterId)
        }

        /** Opens the book at [highlight]. */
        fun newIntent(context: Context, highlight: Highlight): Intent {
            return newIntent(context, highlight.mangaId, highlight.chapterId)
                .putExtra("highlight", highlight.id)
        }
    }
}
