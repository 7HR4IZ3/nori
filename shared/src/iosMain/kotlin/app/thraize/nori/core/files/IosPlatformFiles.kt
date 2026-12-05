package app.thraize.nori.core.files

import kotlinx.cinterop.ExperimentalForeignApi
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIViewController
import platform.UIKit.UIWindow
import platform.UIKit.popoverPresentationController
import platform.UniformTypeIdentifiers.UTType
import platform.darwin.NSObject

/** The share sheet and Files picker, driven from Kotlin. */
@OptIn(ExperimentalForeignApi::class)
class IosPlatformFiles(private val pickedDir: Path) : PlatformFiles {
    /** The picker only keeps a weak reference to its delegate, so it is held here until the user is done. */
    private var delegate: PickerDelegate? = null

    override fun export(path: Path, displayName: String) {
        present(UIActivityViewController(activityItems = listOf(NSURL.fileURLWithPath(path.toString())), applicationActivities = null))
    }

    override fun shareText(text: String) {
        present(UIActivityViewController(activityItems = listOf(text), applicationActivities = null))
    }

    override fun pick(extensions: List<String>, onPicked: (PickedFile?) -> Unit) {
        val types = extensions.mapNotNull { UTType.typeWithFilenameExtension(it) }
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = types, asCopy = true)
        val chosen = PickerDelegate { url ->
            delegate = null
            if (url == null) {
                onPicked(null)
            } else {
                val name = url.lastPathComponent ?: "picked"
                FileSystem.SYSTEM.createDirectories(pickedDir)
                val target = pickedDir / name
                NSFileManager.defaultManager.removeItemAtPath(target.toString(), null)
                val copied = NSFileManager.defaultManager.copyItemAtPath(url.path ?: "", target.toString(), null)
                onPicked(if (copied) PickedFile(target.toString().toPath(), name) else null)
            }
        }
        delegate = chosen
        picker.delegate = chosen
        present(picker)
    }

    private fun present(controller: UIViewController) {
        var top = (UIApplication.sharedApplication.windows.firstOrNull() as? UIWindow)?.rootViewController ?: return
        while (top.presentedViewController != null) top = top.presentedViewController!!
        // On an iPad the share sheet is a popover and needs somewhere to point at.
        controller.popoverPresentationController?.sourceView = top.view
        controller.popoverPresentationController?.sourceRect = CGRectMake(0.0, 0.0, 1.0, 1.0)
        top.presentViewController(controller, animated = true, completion = null)
    }

    private class PickerDelegate(private val onResult: (NSURL?) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
        override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
            onResult(didPickDocumentsAtURLs.firstOrNull() as? NSURL)
        }

        override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
            onResult(null)
        }
    }
}
