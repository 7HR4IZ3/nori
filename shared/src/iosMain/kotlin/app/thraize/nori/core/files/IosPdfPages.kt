package app.thraize.nori.core.files

import app.thraize.nori.data.pages.pageFileName
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.useContents
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okio.Path
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSURL
import platform.Foundation.writeToFile
import platform.PDFKit.PDFDocument
import platform.PDFKit.kPDFDisplayBoxMediaBox
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIScreen

/** PDFs through PDFKit, one page at a time. */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class IosPdfPages : PdfPages {
    override suspend fun render(pdf: Path, into: Path, maxWidth: Int, onPage: (done: Int, total: Int) -> Unit): List<String> {
        val document = PDFDocument(uRL = NSURL.fileURLWithPath(pdf.toString()))
        val total = document.pageCount.toInt()
        if (total == 0) throw UnsupportedOperationException("This PDF can't be opened. It may be locked with a password.")
        val names = mutableListOf<String>()
        val screenScale = UIScreen.mainScreen.scale
        for (i in 0 until total) {
            currentCoroutineContext().ensureActive()
            autoreleasepool {
                val page = document.pageAtIndex(i.toULong()) ?: return@autoreleasepool
                val (w, h) = page.boundsForBox(kPDFDisplayBoxMediaBox).useContents { size.width to size.height }
                if (w <= 0.0 || h <= 0.0) return@autoreleasepool
                // The thumbnail is drawn at the screen's scale; ask for the points that come to [maxWidth] pixels.
                var widthPoints = maxWidth / screenScale
                var image = page.thumbnailOfSize(CGSizeMake(widthPoints, widthPoints * h / w), forBox = kPDFDisplayBoxMediaBox)
                val pixels = image.size.useContents { width } * image.scale
                if (pixels < maxWidth * 0.8) { // drawn at 1x after all
                    widthPoints = maxWidth.toDouble()
                    image = page.thumbnailOfSize(CGSizeMake(widthPoints, widthPoints * h / w), forBox = kPDFDisplayBoxMediaBox)
                }
                val data = UIImageJPEGRepresentation(image, 0.88) ?: return@autoreleasepool
                val name = pageFileName(i, "page.jpg")
                if (data.writeToFile((into / name).toString(), atomically = true)) names += name
            }
            onPage(i + 1, total)
        }
        return names
    }
}
