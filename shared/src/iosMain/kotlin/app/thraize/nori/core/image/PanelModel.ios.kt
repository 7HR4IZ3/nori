package app.thraize.nori.core.image

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.FloatVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.set
import kotlinx.cinterop.value
import okio.FileSystem
import okio.Path.Companion.toPath
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Color
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect
import platform.CoreML.MLDictionaryFeatureProvider
import platform.CoreML.MLFeatureValue
import platform.CoreML.MLModel
import platform.CoreFoundation.kCFAllocatorDefault
import platform.CoreVideo.CVPixelBufferCreate
import platform.CoreVideo.CVPixelBufferGetBaseAddress
import platform.CoreVideo.CVPixelBufferGetBytesPerRow
import platform.CoreVideo.CVPixelBufferLockBaseAddress
import platform.CoreVideo.CVPixelBufferRef
import platform.CoreVideo.CVPixelBufferRefVar
import platform.CoreVideo.CVPixelBufferRelease
import platform.CoreVideo.CVPixelBufferUnlockBaseAddress
import platform.CoreVideo.kCVPixelFormatType_32BGRA
import platform.Foundation.NSBundle
import platform.Foundation.NSLock
import platform.Foundation.NSNumber
import kotlin.math.roundToInt

/** ShadowB as a Core ML model: 1024 x 1024. Its end-to-end output is already merged, so a lower bar scores best (F1 86% at 0.15). */
actual val MODEL_SIZE: Int = 1024
actual val MODEL_MIN_SCORE: Float = 0.15f

actual fun loadModelInput(path: String, crop: Crop): ModelInput? = runCatching {
    val bytes = FileSystem.SYSTEM.read(path.toPath()) { readByteArray() }
    val image = Image.makeFromEncoded(bytes)
    val (padX, padY, w, h) = letterbox((image.width * crop.width).toInt().coerceAtLeast(1), image.height).toList()
    val bitmap = Bitmap()
    bitmap.allocPixels(ImageInfo(MODEL_SIZE, MODEL_SIZE, ColorType.RGBA_8888, ColorAlphaType.PREMUL))
    val canvas = Canvas(bitmap)
    canvas.clear(Color.makeRGB(MODEL_PAD, MODEL_PAD, MODEL_PAD))
    canvas.drawImageRect(
        image,
        Rect.makeLTRB(image.width * crop.left, 0f, image.width * crop.right, image.height.toFloat()),
        Rect.makeXYWH(padX, padY, w, h),
        FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR),
        null,
        true,
    )
    canvas.close()
    val rgba = bitmap.readPixels() ?: return null
    bitmap.close()
    image.close()
    val n = MODEL_SIZE * MODEL_SIZE
    val pixels = FloatArray(n * 3)
    for (i in 0 until n) {
        pixels[i * 3] = (rgba[i * 4].toInt() and 0xFF) / 255f
        pixels[i * 3 + 1] = (rgba[i * 4 + 1].toInt() and 0xFF) / 255f
        pixels[i * 3 + 2] = (rgba[i * 4 + 2].toInt() and 0xFF) / 255f
    }
    ModelInput(pixels, padX, padY, w, h, image.width, image.height, crop)
}.getOrNull()

/** The Core ML model, compiled into the app bundle by Xcode from PanelDetector.mlpackage; null if it's missing. */
private val model: MLModel? by lazy {
    val url = NSBundle.mainBundle.URLForResource("PanelDetector", withExtension = "mlmodelc") ?: return@lazy null
    @OptIn(ExperimentalForeignApi::class)
    MLModel.modelWithContentsOfURL(url, error = null)
}

private val lock = NSLock()

private const val OUT_COLUMNS = 38 // x1, y1, x2, y2 (pixels of the square), score, class (0 = panel), 32 mask coefficients

/** The page as a 32-bit BGRA pixel buffer, which is what the model's image input takes. Release it with CVPixelBufferRelease. */
@OptIn(ExperimentalForeignApi::class)
private fun pixelBuffer(input: ModelInput): CVPixelBufferRef? = memScoped {
    val size = input.size
    val holder = alloc<CVPixelBufferRefVar>()
    val status = CVPixelBufferCreate(kCFAllocatorDefault, size.convert(), size.convert(), kCVPixelFormatType_32BGRA, null, holder.ptr)
    val buffer = holder.value
    if (status != 0 || buffer == null) return@memScoped null
    CVPixelBufferLockBaseAddress(buffer, 0u)
    val base = CVPixelBufferGetBaseAddress(buffer)?.reinterpret<ByteVar>()
    if (base == null) {
        CVPixelBufferUnlockBaseAddress(buffer, 0u)
        CVPixelBufferRelease(buffer)
        return@memScoped null
    }
    val rowBytes = CVPixelBufferGetBytesPerRow(buffer).toInt()
    val pixels = input.pixels
    for (y in 0 until size) {
        val row = y * rowBytes
        for (x in 0 until size) {
            val from = (y * size + x) * 3
            val at = row + x * 4
            base[at] = (pixels[from + 2] * 255f).roundToInt().toByte()
            base[at + 1] = (pixels[from + 1] * 255f).roundToInt().toByte()
            base[at + 2] = (pixels[from] * 255f).roundToInt().toByte()
            base[at + 3] = 255.toByte()
        }
    }
    CVPixelBufferUnlockBaseAddress(buffer, 0u)
    buffer
}

/**
 * Input "images": the page as a 1024 x 1024 image. Output "output": 1 x 1000 x 38, the model's merged boxes, best
 * first (see [OUT_COLUMNS]); only panels (class 0) are kept. Mask output "protos" is ignored.
 */
@OptIn(ExperimentalForeignApi::class)
actual fun runPanelModel(input: ModelInput): List<Detection>? {
    val m = model ?: return null
    lock.lock()
    var buffer: CVPixelBufferRef? = null
    try {
        buffer = pixelBuffer(input) ?: return null
        val features = MLDictionaryFeatureProvider(
            dictionary = mapOf<Any?, Any?>("images" to MLFeatureValue.featureValueWithPixelBuffer(buffer)),
            error = null,
        )
        val result = m.predictionFromFeatures(features, error = null) ?: return null
        val out = result.featureValueForName("output")?.multiArrayValue ?: return null
        val rows = out.count.toInt() / OUT_COLUMNS
        // Row and column steps from the array's own strides, in case it isn't packed.
        val strides = out.strides.map { (it as NSNumber).intValue }
        val rowStep = strides.getOrElse(1) { OUT_COLUMNS }
        val colStep = strides.getOrElse(2) { 1 }
        val from = out.dataPointer?.reinterpret<FloatVar>() ?: return null
        val side = input.size.toFloat()
        val found = ArrayList<Detection>()
        for (r in 0 until rows) {
            val base = r * rowStep
            val score = from[base + 4 * colStep]
            if (score > 0.05f && from[base + 5 * colStep].toInt() == 0) {
                found += Detection(
                    from[base] / side, from[base + colStep] / side,
                    from[base + 2 * colStep] / side, from[base + 3 * colStep] / side, score,
                )
            }
        }
        return found
    } catch (e: Throwable) {
        return null
    } finally {
        buffer?.let { CVPixelBufferRelease(it) }
        lock.unlock()
    }
}
