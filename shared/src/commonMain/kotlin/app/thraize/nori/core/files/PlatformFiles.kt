package app.thraize.nori.core.files

import okio.Path

/** A file the user picked, copied into the app's own cache folder so it can be read freely. */
class PickedFile(val path: Path, val name: String)

/** Getting files out of the app and into it, the way each platform does it. */
interface PlatformFiles {
    /** Hands a file the app wrote to the user: the share sheet on iOS (Save to Files, AirDrop...), a "save as" picker on Android. */
    fun export(path: Path, displayName: String)

    /** Opens the platform's share sheet for a piece of text. */
    fun shareText(text: String)

    /**
     * Lets the user pick a file. [extensions] (without the dot) are what the picker offers where it can filter; the answer is a
     * copy in the cache folder, or null when the user cancelled.
     */
    fun pick(extensions: List<String>, onPicked: (PickedFile?) -> Unit)
}

/** For tests and previews: nothing happens. */
object NoPlatformFiles : PlatformFiles {
    override fun export(path: Path, displayName: String) = Unit
    override fun shareText(text: String) = Unit
    override fun pick(extensions: List<String>, onPicked: (PickedFile?) -> Unit) = onPicked(null)
}
