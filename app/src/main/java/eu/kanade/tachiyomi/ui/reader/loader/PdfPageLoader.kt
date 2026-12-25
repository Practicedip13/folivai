package eu.kanade.tachiyomi.ui.reader.loader

import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import mihon.core.archive.PdfReader
import java.io.ByteArrayInputStream

/**
 * Loader used to load a chapter from a .pdf file. Pages are drawn when the viewer asks for them.
 */
internal class PdfPageLoader(private val reader: PdfReader, private val pageWidth: Int) : PageLoader() {

    override var isLocal: Boolean = true

    override suspend fun getPages(): List<ReaderPage> {
        return List(reader.pageCount) { i ->
            ReaderPage(i).apply {
                stream = { ByteArrayInputStream(reader.renderPage(i, pageWidth)) }
                status = Page.State.Ready
            }
        }
    }

    override suspend fun loadPage(page: ReaderPage) {
        check(!isRecycled)
    }

    override fun recycle() {
        super.recycle()
        reader.close()
    }
}
