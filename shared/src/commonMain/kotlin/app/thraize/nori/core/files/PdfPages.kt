package app.thraize.nori.core.files

import okio.Path

/**
 * Turns a PDF into one image per page, with the platform's own PDF engine (PdfRenderer on Android, PDFKit on iOS).
 * Pages are written as `001.jpg`, `002.jpg`... into [into]; the answer is their file names, in order.
 */
interface PdfPages {
    suspend fun render(pdf: Path, into: Path, maxWidth: Int, onPage: (done: Int, total: Int) -> Unit): List<String>
}

/** For tests and platforms with no PDF engine. */
object NoPdfPages : PdfPages {
    override suspend fun render(pdf: Path, into: Path, maxWidth: Int, onPage: (done: Int, total: Int) -> Unit): List<String> =
        throw UnsupportedOperationException("This device can't open PDF files")
}
