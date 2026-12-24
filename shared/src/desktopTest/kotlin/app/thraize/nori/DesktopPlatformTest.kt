package app.thraize.nori

import app.thraize.nori.core.files.DesktopPdfPages
import app.thraize.nori.core.image.decodeGray
import app.thraize.nori.core.media.DesktopMediaSaver
import app.thraize.nori.core.media.fileNameFor
import app.thraize.nori.core.storage.DesktopOs
import app.thraize.nori.core.storage.desktopDirs
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toOkioPath
import okio.Path.Companion.toPath
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.pdmodel.encryption.AccessPermission
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopPlatformTest {
    private val temp: File = Files.createTempDirectory("nori-test").toFile()

    @AfterTest
    fun cleanUp() {
        temp.deleteRecursively()
    }

    @Test
    fun foldersFollowEachSystem() {
        val none: (String) -> String? = { null }
        val linux = desktopDirs(DesktopOs.Linux, "/home/me", none)
        assertEquals("/home/me/.local/share/nori".toPath(), linux.data)
        assertEquals("/home/me/.cache/nori".toPath(), linux.cache)

        val xdg = desktopDirs(DesktopOs.Linux, "/home/me") { mapOf("XDG_DATA_HOME" to "/data", "XDG_CACHE_HOME" to "relative")[it] }
        assertEquals("/data/nori".toPath(), xdg.data)
        assertEquals("/home/me/.cache/nori".toPath(), xdg.cache, "a relative folder is not valid and is ignored")

        val windows = desktopDirs(DesktopOs.Windows, "C:\\Users\\me") {
            mapOf("APPDATA" to "C:\\Users\\me\\AppData\\Roaming", "LOCALAPPDATA" to "D:\\Local")[it]
        }
        assertEquals("C:\\Users\\me\\AppData\\Roaming\\Nori".toPath(), windows.data)
        assertEquals("D:\\Local\\Nori Cache".toPath(), windows.cache)

        val own = desktopDirs(DesktopOs.Windows, "C:\\Users\\me") { if (it == "NORI_HOME") "E:\\Nori" else null }
        assertEquals("E:\\Nori\\data".toPath(), own.data)
        assertEquals("E:\\Nori\\cache".toPath(), own.cache)
    }

    @Test
    fun savedPagesGetNamesEverySystemAccepts() {
        assertEquals("Re Zero Ch. 1.png", fileNameFor("Re:Zero / Ch. 1", "png"))
        assertEquals("What.jpg", fileNameFor("What?", "jpg"))
        assertEquals("page 3.JPG", fileNameFor("page 3.JPG", "jpg"))
        assertEquals("page.webp", fileNameFor("???", "webp"))
    }

    @Test
    fun savesAPageIntoPictures() = runTest {
        val page = File(temp, "001.png").apply { writeText("picture") }
        assertTrue(DesktopMediaSaver { File(temp, "Pictures") }.saveImage(page.path, "One: 1"))
        assertEquals("picture", File(temp, "Pictures/Nori/One 1.png").readText())
    }

    @Test
    fun rendersPdfPagesAtTheAskedWidth() = runTest {
        val pdf = File(temp, "book.pdf")
        PDDocument().use { doc ->
            doc.addPage(PDPage(PDRectangle(400f, 600f)))
            doc.addPage(PDPage(PDRectangle(400f, 600f)).apply { rotation = 90 })
            doc.save(pdf)
        }
        val progress = mutableListOf<Int>()
        val names = DesktopPdfPages().render(pdf.toOkioPath(), temp.toOkioPath(), 300) { done, _ -> progress += done }

        assertEquals(listOf("001.jpg", "002.jpg"), names)
        assertContentEquals(listOf(1, 2), progress)
        val sizes = names.map { ImageIO.read(File(temp, it)).run { width to height } }
        assertEquals(listOf(300 to 450, 300 to 200), sizes)
        val gray = decodeGray(File(temp, "001.jpg").path, 150)!!
        assertEquals(100 to 150, gray.width to gray.height)
        assertEquals(255, gray.luma[0].toInt() and 0xFF, "an empty page is white")
    }

    @Test
    fun aLockedPdfSaysSo() = runTest {
        val pdf = File(temp, "locked.pdf")
        PDDocument().use { doc ->
            doc.addPage(PDPage())
            doc.protect(StandardProtectionPolicy("owner", "user", AccessPermission()))
            doc.save(pdf)
        }
        val error = assertFailsWith<UnsupportedOperationException> {
            DesktopPdfPages().render(pdf.toOkioPath(), temp.toOkioPath(), 300) { _, _ -> }
        }
        assertTrue("password" in error.message.orEmpty())
    }

    @Test
    fun anUnreadablePictureIsNoPicture() {
        assertNull(decodeGray(File(temp, "missing.png").path, 100))
    }
}
