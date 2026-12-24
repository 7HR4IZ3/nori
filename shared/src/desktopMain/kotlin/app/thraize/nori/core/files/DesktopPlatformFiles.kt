package app.thraize.nori.core.files

import app.thraize.nori.core.storage.DesktopOs
import app.thraize.nori.core.ui.DesktopNotice
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toOkioPath
import java.awt.EventQueue
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File

/** The system's own open and save dialogs. Text has no share sheet to go to, so it is copied to the clipboard. */
class DesktopPlatformFiles(private val pickedDir: Path) : PlatformFiles {

    override fun export(path: Path, displayName: String) = onUiThread {
        val target = ask(FileDialog.SAVE, "Save") { file = displayName } ?: return@onUiThread
        val saved = runCatching { path.toFile().copyTo(target, overwrite = true) }.isSuccess
        DesktopNotice.show(if (saved) "Saved to ${target.path}" else "Couldn't save to ${target.path}")
    }

    override fun shareText(text: String) {
        val copied = runCatching { Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null) }.isSuccess
        DesktopNotice.show(if (copied) "Copied to the clipboard" else "Couldn't copy to the clipboard")
    }

    override fun pick(extensions: List<String>, onPicked: (PickedFile?) -> Unit) = onUiThread {
        val chosen = ask(FileDialog.LOAD, "Open") {
            // Windows ignores name filters but reads a pattern in the file box; the others are the other way round.
            if (DesktopOs.current == DesktopOs.Windows) file = extensions.joinToString(";") { "*.$it" }
            setFilenameFilter { _, name -> name.substringAfterLast('.', "").lowercase() in extensions }
        }
        onPicked(chosen?.let(::copyIn))
    }

    /** The importer deletes what it is given when it is done, so it must never be handed the user's own file. */
    fun copyIn(source: File): PickedFile? = runCatching {
        FileSystem.SYSTEM.createDirectories(pickedDir)
        val target = pickedDir / source.name
        FileSystem.SYSTEM.copy(source.toOkioPath(), target)
        PickedFile(target, source.name)
    }.getOrElse {
        DesktopNotice.show("Couldn't read ${source.name}")
        null
    }

    private fun ask(mode: Int, title: String, setup: FileDialog.() -> Unit): File? {
        val owner = Frame.getFrames().firstOrNull { it.isActive } ?: Frame.getFrames().firstOrNull { it.isVisible }
        val dialog = FileDialog(owner, title, mode).apply(setup)
        try {
            dialog.isVisible = true // waits here until the user is done; the window keeps drawing meanwhile
            return dialog.files.firstOrNull()
        } finally {
            dialog.dispose()
        }
    }

    /** Always later, never inside the click that asked: the dialog blocks, and Compose must finish handling that click first. */
    private fun onUiThread(block: () -> Unit) = EventQueue.invokeLater(block)
}
