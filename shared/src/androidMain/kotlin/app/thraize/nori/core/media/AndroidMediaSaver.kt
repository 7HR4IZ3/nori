package app.thraize.nori.core.media

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Saves into Pictures/Nori via MediaStore (no permission needed on Android 10+). */
class AndroidMediaSaver(private val context: Context) : MediaSaver {
    override suspend fun saveImage(path: String, displayName: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(path)
            val mime = if (path.endsWith(".png", ignoreCase = true)) "image/png" else "image/jpeg"
            val resolver = context.contentResolver
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                    put(MediaStore.Images.Media.MIME_TYPE, mime)
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Nori")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@runCatching false
                resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } } ?: return@runCatching false
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                true
            } else {
                // Android 8–9: needs the storage permission declared in the manifest.
                @Suppress("DEPRECATION")
                MediaStore.Images.Media.insertImage(resolver, path, displayName, null) != null
            }
        }.getOrDefault(false)
    }
}
