package app.thraize.nori.core.image

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test

/**
 * Developer tool, skipped unless BENCH_DIRS is set (comma-separated). Each dir holds model detections recorded by
 * tools/panels/export_looks.py. Runs the app's own pipeline (cleanup, spreads, slanted-gutter shapes) over them and
 * writes side-by-side overlays plus a count report to BENCH_OUT, so model variants can be compared on real pages.
 */
class PanelBench {
    @Serializable private class Look(val png: String, val left: Float, val right: Float, val padX: Float, val padY: Float, val w: Float, val h: Float, val raw: List<List<Float>>)
    @Serializable private class Page(val name: String, val page: String, val width: Int, val height: Int, val looks: List<Look>)

    @Test
    fun run() {
        val dirs = System.getenv("BENCH_DIRS")?.split(",") ?: return
        val outDir = File(System.getenv("BENCH_OUT") ?: return).apply { mkdirs() }
        val report = StringBuilder()
        val results = dirs.map { dir ->
            val pages: List<Page> = Json.decodeFromString(File(dir, "index.json").readText())
            pages.associate { p ->
                val inputs = p.looks.map { l ->
                    val img = ImageIO.read(File(dir, "in/${l.png}"))
                    val px = FloatArray(MODEL_SIZE * MODEL_SIZE * 3)
                    for (i in 0 until MODEL_SIZE * MODEL_SIZE) {
                        val c = img.getRGB(i % MODEL_SIZE, i / MODEL_SIZE)
                        px[i * 3] = (c shr 16 and 0xFF) / 255f; px[i * 3 + 1] = (c shr 8 and 0xFF) / 255f; px[i * 3 + 2] = (c and 0xFF) / 255f
                    }
                    ModelInput(px, l.padX, l.padY, l.w, l.h, p.width, p.height, Crop(l.left, l.right)) to l.raw.map { Detection(it[0], it[1], it[2], it[3], it[4]) }
                }
                val whole = inputs.first().first
                val boxes = inputs.flatMap { (input, raw) -> PanelDetections.boxes(raw, input) }
                val panels = PanelShapes.refine(PanelDetections.finish(boxes, rightToLeft = true, spread = whole.isSpread), whole.gray())
                p.name to (p.page to panels)
            }
        }
        for (name in results.first().keys.sorted()) {
            val page = ImageIO.read(File(results.first().getValue(name).first))
            val h = 640
            val pw = page.width * h / page.height
            val sheet = BufferedImage((pw + 10) * results.size, h, BufferedImage.TYPE_INT_RGB)
            val g = sheet.createGraphics()
            g.color = Color.DARK_GRAY; g.fillRect(0, 0, sheet.width, h)
            report.append(name)
            results.forEachIndexed { k, r ->
                val panels = r.getValue(name).second
                report.append(" ${panels.size}")
                val x0 = k * (pw + 10)
                g.drawImage(page, x0, 0, pw, h, null)
                g.stroke = BasicStroke(3f); g.font = Font(Font.SANS_SERIF, Font.BOLD, 16)
                panels.forEachIndexed { n, pan ->
                    g.color = Color(255, 40, 100)
                    g.drawPolygon(pan.outline.map { x0 + (it.x * pw).toInt() }.toIntArray(), pan.outline.map { (it.y * h).toInt() }.toIntArray(), pan.outline.size)
                    g.fillOval(x0 + (pan.left * pw).toInt() + 3, (pan.top * h).toInt() + 3, 22, 22)
                    g.color = Color.WHITE; g.drawString("${n + 1}", x0 + (pan.left * pw).toInt() + 9, (pan.top * h).toInt() + 20)
                }
            }
            report.append('\n')
            g.dispose()
            ImageIO.write(sheet, "jpg", File(outDir, "$name.jpg"))
        }
        File(outDir, "report.txt").writeText(report.toString())
    }
}
