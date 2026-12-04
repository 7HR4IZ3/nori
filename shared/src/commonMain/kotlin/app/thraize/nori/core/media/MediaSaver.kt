package app.thraize.nori.core.media

/** Copies an image file into the device's photo library (Gallery on Android, Photos on iOS). */
interface MediaSaver {
    /** @return true when the image was saved. */
    suspend fun saveImage(path: String, displayName: String): Boolean
}
