package app.thraize.nori.core.media

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.UIKit.UIImage
import platform.UIKit.UIImageWriteToSavedPhotosAlbum

/** Saves into Photos (iOS asks once for "add to Photos" permission; see NSPhotoLibraryAddUsageDescription). */
@OptIn(ExperimentalForeignApi::class)
class IosMediaSaver : MediaSaver {
    override suspend fun saveImage(path: String, displayName: String): Boolean = withContext(Dispatchers.Main) {
        val image = UIImage.imageWithContentsOfFile(path) ?: return@withContext false
        UIImageWriteToSavedPhotosAlbum(image, null, null, null)
        true
    }
}
