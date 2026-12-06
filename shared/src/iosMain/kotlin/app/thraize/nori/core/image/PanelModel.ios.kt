package app.thraize.nori.core.image

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.FloatVar
import kotlinx.cinterop.get
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.set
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
import platform.CoreML.MLMultiArray
import platform.CoreML.MLMultiArrayDataTypeFloat32
import platform.CoreML.create
import platform.Foundation.NSBundle
import platform.Foundation.NSLock
import platform.Foundation.NSNumber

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

/**
 * Input "images": 1 x 640 x 640 x 3 floats. Output "output": 1 x 8400 x 6, every candidate box: x1, y1, x2, y2
 * (fractions), panel score, text score. Overlapping candidates are merged in common code.
 */
@OptIn(ExperimentalForeignApi::class)
actual fun runPanelModel(input: ModelInput): List<Detection>? {
    val m = model ?: return null
    lock.lock()
    try {
        val shape = listOf(1, MODEL_SIZE, MODEL_SIZE, 3).map { NSNumber(int = it) }
        val array = MLMultiArray.create(shape = shape, dataType = MLMultiArrayDataTypeFloat32, error = null) ?: return null
        val into = array.dataPointer?.reinterpret<FloatVar>() ?: return null
        for (i in input.pixels.indices) into[i] = input.pixels[i]
        val features = MLDictionaryFeatureProvider(
            dictionary = mapOf<Any?, Any?>("images" to MLFeatureValue.featureValueWithMultiArray(array)),
            error = null,
        )
        val result = m.predictionFromFeatures(features, error = null) ?: return null
        val out = result.featureValueForName("output")?.multiArrayValue ?: return null
        val rows = out.count.toInt() / 6
        // Row and column steps from the array's own strides, in case it isn't packed.
        val strides = out.strides.map { (it as NSNumber).intValue }
        val rowStep = strides.getOrElse(1) { 6 }
        val colStep = strides.getOrElse(2) { 1 }
        val from = out.dataPointer?.reinterpret<FloatVar>() ?: return null
        val found = ArrayList<Detection>()
        for (r in 0 until rows) {
            val base = r * rowStep
            val score = from[base + 4 * colStep]
            if (score > 0.05f) {
                found += Detection(from[base], from[base + colStep], from[base + 2 * colStep], from[base + 3 * colStep], score)
            }
        }
        return found
    } catch (e: Throwable) {
        return null
    } finally {
        lock.unlock()
    }
}
