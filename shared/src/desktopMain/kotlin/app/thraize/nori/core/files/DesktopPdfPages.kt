package app.thraize.nori.core.files

import app.thraize.nori.data.pages.pageFileName
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okio.Path
import org.apache.pdfbox.Loader
import org.apache.pdfbox.io.IOUtils
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException
import org.apache.pdfbox.rendering.ImageType
import org.apache.pdfbox.rendering.PDFRenderer
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam

/** PDFs through Apache PDFBox, one page at a time so a long book never holds more than one bitmap. */
class DesktopPdfPages : PdfPages {
    override suspend fun render(pdf: Path, into: Path, maxWidth: Int, onPage: (done: Int, total: Int) -> Unit): List<String> {
        val document = try {
            // Scratch data goes to a temporary file: scanned books can be hundreds of megabytes.
            Loader.loadPDF(pdf.toFile(), IOUtils.createTempFileOnlyStreamCache())
        } catch (e: InvalidPasswordException) {
            throw UnsupportedOperationException("This PDF can't be opened. It is locked with a password.")
        }
        val names = mutableListOf<String>()
        document.use { doc ->
            val renderer = PDFRenderer(doc).apply { isSubsamplingAllowed = true }
            val total = doc.numberOfPages
            for (i in 0 until total) {
                currentCoroutineContext().ensureActive()
                val page = doc.getPage(i)
                // The page as it is shown: a quarter turn swaps its sides.
                val box = page.cropBox
                val width = if (page.rotation % 180 == 0) box.width else box.height
                if (width > 0f) {
                    val name = pageFileName(i, "page.jpg")
                    writeJpeg(renderer.renderImage(i, maxWidth / width, ImageType.RGB), (into / name).toFile())
                    names += name
                }
                onPage(i + 1, total)
            }
        }
        return names
    }

    private fun writeJpeg(image: BufferedImage, file: File) {
        val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
        try {
            ImageIO.createImageOutputStream(file).use { out ->
                writer.output = out
                val quality = writer.defaultWriteParam.apply {
                    compressionMode = ImageWriteParam.MODE_EXPLICIT
                    compressionQuality = 0.88f
                }
                writer.write(null, IIOImage(image, null, null), quality)
            }
        } finally {
            writer.dispose()
        }
    }
}
