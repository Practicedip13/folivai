package mihon.core.archive

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import java.io.ByteArrayOutputStream
import java.io.Closeable
import kotlin.math.sqrt

/** Draws the pages of a PDF. The system can only draw one at a time, so calls wait for each other. */
class PdfReader(descriptor: ParcelFileDescriptor) : Closeable {

    private val renderer = try {
        PdfRenderer(descriptor)
    } catch (e: Exception) {
        descriptor.close()
        throw e
    }

    private var isClosed = false

    val pageCount: Int = renderer.pageCount

    /** @return the page as a JPEG, [width] wide unless that makes it too large. */
    @Synchronized
    fun renderPage(index: Int, width: Int): ByteArray {
        check(!isClosed) { "The PDF is closed" }
        return renderer.openPage(index).use { page ->
            val scale = minOf(
                width.toFloat() / page.width,
                sqrt(MAX_PIXELS / (page.width.toFloat() * page.height)),
            )
            val bitmap = Bitmap.createBitmap(
                (page.width * scale).toInt().coerceAtLeast(1),
                (page.height * scale).toInt().coerceAtLeast(1),
                Bitmap.Config.ARGB_8888,
            )
            try {
                // Pages are transparent where nothing is printed
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                val output = ByteArrayOutputStream()
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)) { "Could not draw the page" }
                output.toByteArray()
            } finally {
                bitmap.recycle()
            }
        }
    }

    @Synchronized
    override fun close() {
        if (isClosed) return
        isClosed = true
        renderer.close()
    }

    private companion object {
        const val MAX_PIXELS = 8_000_000f
        const val JPEG_QUALITY = 95
    }
}
