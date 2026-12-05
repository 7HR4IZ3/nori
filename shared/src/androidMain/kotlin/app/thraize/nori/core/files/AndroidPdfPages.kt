package app.thraize.nori.core.files

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import app.thraize.nori.data.pages.pageFileName
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okio.Path
import java.io.FileOutputStream
import kotlin.math.roundToInt

/** PDFs through the system's own renderer, one page at a time so a long book never holds more than one bitmap. */
class AndroidPdfPages : PdfPages {
    override suspend fun render(pdf: Path, into: Path, maxWidth: Int, onPage: (done: Int, total: Int) -> Unit): List<String> {
        val names = mutableListOf<String>()
        ParcelFileDescriptor.open(pdf.toFile(), ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                val total = renderer.pageCount
                for (i in 0 until total) {
                    currentCoroutineContext().ensureActive()
                    renderer.openPage(i).use { page ->
                        val height = (page.height * (maxWidth.toFloat() / page.width)).roundToInt().coerceAtLeast(1)
                        val bitmap = Bitmap.createBitmap(maxWidth, height, Bitmap.Config.ARGB_8888)
                        try {
                            bitmap.eraseColor(Color.WHITE) // a PDF page is transparent where nothing is drawn; JPEG would make that black
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            val name = pageFileName(i, "page.jpg")
                            FileOutputStream((into / name).toFile()).use { out -> bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out) }
                            names += name
                        } finally {
                            bitmap.recycle()
                        }
                    }
                    onPage(i + 1, total)
                }
            }
        }
        return names
    }
}
