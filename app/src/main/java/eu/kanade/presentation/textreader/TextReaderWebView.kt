package eu.kanade.presentation.textreader

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.ui.graphics.toArgb
import eu.kanade.presentation.notebook.marker
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.textreader.ReadAloud
import eu.kanade.tachiyomi.ui.textreader.TextReaderHtml
import eu.kanade.tachiyomi.ui.textreader.TextReaderPreferences
import eu.kanade.tachiyomi.ui.textreader.TextReaderViewModel
import eu.kanade.tachiyomi.util.system.toast
import org.json.JSONArray
import org.json.JSONObject
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.ImageUtil
import tachiyomi.domain.highlight.model.Highlight
import tachiyomi.i18n.MR
import java.io.ByteArrayInputStream
import java.util.UUID

/**
 * Shows one section of a book.
 *
 * @param onRendererGone called when the system ended the process that draws the page, after which this view is of no
 * use anymore. It is told whether a page was shown by then.
 */
@SuppressLint("ViewConstructor")
class TextReaderWebView(
    context: Context,
    private val viewModel: TextReaderViewModel,
    private val onOpenExternalLink: (String) -> Unit,
    private val onRendererGone: (wasShown: Boolean) -> Unit,
) : WebView(context) {

    @Volatile
    private var pageId = 0
    private var style: TextReaderPreferences.Style? = null
    private var highlights: List<Highlight> = emptyList()

    /** What the page paints, which it asks for itself, since it can be ready before or after they are. */
    @Volatile
    private var highlightsJson = "[]"

    private var wasShown = false
    private var isReadingAloud = false
    private var passages: List<Passage> = emptyList()
    private val readAloud = ReadAloud(
        context = context,
        onPassage = { index ->
            val passage = passages[index]
            evaluateJavascript("showSpoken(${passage.start}, ${passage.end})", null)
        },
        onEnd = viewModel::onReadAloudEnd,
        onStopped = { hasVoice ->
            if (!hasVoice) context.toast(MR.strings.read_aloud_no_voice)
            viewModel.setReadingAloud(false)
        },
    )

    init {
        @SuppressLint("SetJavaScriptEnabled")
        settings.javaScriptEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        // The size is set in the reader, the one from the system would change it a second time
        settings.textZoom = 100
        isVerticalScrollBarEnabled = false
        addJavascriptInterface(Bridge(), "Reader")
        webViewClient = Client()
    }

    fun show(
        page: TextReaderViewModel.Page,
        newStyle: TextReaderPreferences.Style,
        newHighlights: List<Highlight>,
        nextLabel: String?,
    ) {
        if (newHighlights != highlights) {
            highlights = newHighlights
            highlightsJson = newHighlights.toJson()
            if (page.id == pageId) evaluateJavascript("window.paintHighlights && paintHighlights()", null)
        }
        if (page.id == pageId) {
            if (newStyle != style) evaluateJavascript("applyStyle(${JSONObject.quote(newStyle.css)})", null)
            style = newStyle
            return
        }
        pageId = page.id
        style = newStyle
        if (isReadingAloud) readAloud.stop()
        setBackgroundColor(newStyle.theme.background.toInt())
        val html = TextReaderHtml.page(
            body = page.html,
            style = newStyle.css,
            fraction = viewModel.place.fraction,
            anchor = page.anchor,
            found = page.found,
            nextLabel = nextLabel,
            nonce = UUID.randomUUID().toString(),
        )
        loadDataWithBaseURL(TextReaderHtml.BASE_URL, html, "text/html", "utf-8", null)
    }

    fun setReadingAloud(isOn: Boolean) {
        if (isOn == isReadingAloud) return
        isReadingAloud = isOn
        if (isOn) {
            speakFromScreen()
        } else {
            readAloud.stop()
            evaluateJavascript("window.hideSpoken && hideSpoken()", null)
        }
    }

    private fun speakFromScreen() {
        val speakingPage = pageId
        evaluateJavascript("window.passages ? passages() : null") { result ->
            // Without a result the page isn't there yet, and speaks once it is
            if (result == "null" || speakingPage != pageId || !isReadingAloud) return@evaluateJavascript
            val found = JSONArray(result)
            passages = List(found.length()) { index ->
                val passage = found.getJSONObject(index)
                Passage(passage.getInt("start"), passage.getInt("end"), passage.getString("text"))
            }
            if (passages.isEmpty()) {
                viewModel.onReadAloudEnd()
            } else {
                readAloud.speak(passages.map { it.text }, viewModel.preferences.speechRate.get())
            }
        }
    }

    override fun destroy() {
        readAloud.release()
        super.destroy()
    }

    fun turnPage(direction: Int) {
        evaluateJavascript("turnPage($direction)", null)
    }

    private fun List<Highlight>.toJson(): String = JSONArray(
        mapNotNull { highlight ->
            val range = highlight.range ?: return@mapNotNull null
            JSONObject()
                .put("id", highlight.id)
                .put("start", range.start)
                .put("end", range.end)
                .put("quote", highlight.quote)
                .put("color", highlight.color.marker.toArgb().toCssColor())
        },
    ).toString()

    private fun Int.toCssColor(): String = "#%06x%02x".format(this and 0xFFFFFF, this ushr 24)

    override fun startActionMode(callback: ActionMode.Callback, type: Int): ActionMode? =
        super.startActionMode(SelectionActions(callback), type)

    private fun highlightSelection(withNote: Boolean) {
        evaluateJavascript("takeSelection()") { result ->
            if (result == "null") return@evaluateJavascript
            val selection = JSONObject(result)
            viewModel.addHighlight(
                start = selection.getInt("start"),
                end = selection.getInt("end"),
                quote = selection.getString("quote"),
                fraction = selection.getDouble("fraction").toFloat(),
                withNote = withNote,
            )
        }
    }

    private fun defineSelection() {
        evaluateJavascript("takeSelection()") { result ->
            if (result != "null") viewModel.define(JSONObject(result).getString("quote"))
        }
    }

    /** Puts the dictionary and highlighting in front of what the system offers for selected text. */
    private inner class SelectionActions(private val system: ActionMode.Callback) : ActionMode.Callback2() {

        override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
            addTo(menu)
            return system.onCreateActionMode(mode, menu)
        }

        override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean {
            val isChanged = system.onPrepareActionMode(mode, menu)
            if (menu.findItem(DEFINE_ID) != null) return isChanged
            addTo(menu)
            return true
        }

        private fun addTo(menu: Menu) {
            // The rest is hidden behind a button when it doesn't fit
            menu.add(Menu.NONE, DEFINE_ID, 0, context.stringResource(MR.strings.dictionary_define))
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
            menu.add(Menu.NONE, HIGHLIGHT_ID, 0, context.stringResource(MR.strings.highlight_add))
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
            menu.add(Menu.NONE, NOTE_ID, 0, context.stringResource(MR.strings.highlight_add_note))
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
        }

        override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
            when (item.itemId) {
                DEFINE_ID -> defineSelection()
                HIGHLIGHT_ID -> highlightSelection(withNote = false)
                NOTE_ID -> highlightSelection(withNote = true)
                else -> return system.onActionItemClicked(mode, item)
            }
            return true
        }

        override fun onDestroyActionMode(mode: ActionMode) = system.onDestroyActionMode(mode)

        override fun onGetContentRect(mode: ActionMode, view: View, outRect: Rect) {
            if (system is ActionMode.Callback2) {
                system.onGetContentRect(mode, view, outRect)
            } else {
                super.onGetContentRect(mode, view, outRect)
            }
        }
    }

    /** Called from the page, on a thread of the WebView. */
    private inner class Bridge {
        private val main = Handler(Looper.getMainLooper())

        @JavascriptInterface
        fun onProgress(fraction: Float) {
            val reportingPage = pageId
            main.post { viewModel.onProgress(reportingPage, fraction) }
        }

        @JavascriptInterface
        fun onTap() {
            main.post(viewModel::toggleMenu)
        }

        @JavascriptInterface
        fun onNext() {
            main.post(viewModel::openNext)
        }

        @JavascriptInterface
        fun onReady() {
            main.post {
                wasShown = true
                if (isReadingAloud) speakFromScreen()
            }
        }

        @JavascriptInterface
        fun highlights(): String = highlightsJson

        @JavascriptInterface
        fun onHighlight(id: String) {
            main.post { viewModel.openHighlight(id.toLong()) }
        }
    }

    private inner class Client : WebViewClient() {
        /** Serves images out of the book, and refuses everything else, so a book can't reach the network. */
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            // Holds its own contents. The page itself comes by here as one too, since version 159 of the WebView
            if (request.url.scheme == "data") return null
            if (request.url.toString() == TextReaderHtml.FONT_URL) {
                return WebResourceResponse("font/ttf", null, context.resources.openRawResource(R.font.literata))
            }
            val path = TextReaderHtml.pathOf(request.url.toString())
            val bytes = path?.let(viewModel::readImage)
            val type = path?.let(::imageType) ?: bytes?.let { ImageUtil.findImageType(it.inputStream())?.mime }
            return if (bytes == null || type == null) {
                WebResourceResponse(
                    "text/plain",
                    "utf-8",
                    404,
                    "Not Found",
                    emptyMap(),
                    ByteArrayInputStream(ByteArray(0)),
                )
            } else {
                WebResourceResponse(type, null, ByteArrayInputStream(bytes))
            }
        }

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val url: Uri = request.url
            val path = TextReaderHtml.pathOf(url.toString())
            when {
                path != null -> {
                    val _ = viewModel.openLink(path, url.fragment)
                }
                request.hasGesture() && (url.scheme == "http" || url.scheme == "https") ->
                    onOpenExternalLink(url.toString())
            }
            return true
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            onRendererGone(wasShown)
            return true
        }
    }

    private fun imageType(path: String): String? = when (path.substringAfterLast('.').lowercase()) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "avif" -> "image/avif"
        "bmp" -> "image/bmp"
        "svg" -> "image/svg+xml"
        else -> null
    }

    private class Passage(val start: Int, val end: Int, val text: String)

    private companion object {
        val DEFINE_ID = generateViewId()
        val HIGHLIGHT_ID = generateViewId()
        val NOTE_ID = generateViewId()
    }
}
