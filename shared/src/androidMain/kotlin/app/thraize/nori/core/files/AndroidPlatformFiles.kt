package app.thraize.nori.core.files

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import okio.FileSystem
import okio.Path
import okio.buffer
import okio.sink
import okio.source

/**
 * Android's file pickers are Activity Result launchers, which have to be registered while the activity starts: the
 * activity calls [attach] from `onCreate`, and the launchers live as long as it does.
 */
class AndroidPlatformFiles(private val context: Context, private val pickedDir: Path) : PlatformFiles {
    private var createDocument: ActivityResultLauncher<String>? = null
    private var openDocument: ActivityResultLauncher<Array<String>>? = null
    private var pendingExport: Path? = null
    private var pendingPick: ((PickedFile?) -> Unit)? = null

    fun attach(activity: ComponentActivity) {
        createDocument = activity.registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> finishExport(uri) }
        openDocument = activity.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> finishPick(uri) }
    }

    override fun export(path: Path, displayName: String) {
        pendingExport = path
        createDocument?.launch(displayName)
    }

    override fun shareText(text: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    override fun pick(extensions: List<String>, onPicked: (PickedFile?) -> Unit) {
        pendingPick = onPicked
        // Comic archives often come with no useful MIME type, so everything is offered and the caller checks the name.
        openDocument?.launch(arrayOf("*/*"))
    }

    private fun finishExport(uri: Uri?) {
        val source = pendingExport
        pendingExport = null
        if (uri == null || source == null) return
        context.contentResolver.openOutputStream(uri)?.sink()?.buffer()?.use { sink ->
            FileSystem.SYSTEM.read(source) { readAll(sink) }
        }
    }

    private fun finishPick(uri: Uri?) {
        val done = pendingPick
        pendingPick = null
        if (done == null) return
        if (uri == null) {
            done(null)
            return
        }
        val name = displayName(uri) ?: "picked"
        FileSystem.SYSTEM.createDirectories(pickedDir)
        val target = pickedDir / name
        try {
            context.contentResolver.openInputStream(uri)?.source()?.buffer()?.use { input ->
                FileSystem.SYSTEM.write(target) { writeAll(input) }
            } ?: return done(null)
            done(PickedFile(target, name))
        } catch (e: Exception) {
            done(null)
        }
    }

    private fun displayName(uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
}
