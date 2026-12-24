package app.thraize.nori.core.image

/*
 * There is no panel detector on the desktop yet: LiteRT is published for Android only, and the Core ML build is Apple's.
 * With no model, PanelCache uses the gutter-based PanelFinder, which handles bordered pages but not borderless art.
 */
actual val MODEL_SIZE: Int = 1024
actual val MODEL_MIN_SCORE: Float = 0.25f

actual fun loadModelInput(path: String, crop: Crop): ModelInput? = null

actual fun runPanelModel(input: ModelInput): List<Detection>? = null
