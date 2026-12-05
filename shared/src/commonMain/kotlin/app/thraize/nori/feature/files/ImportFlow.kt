package app.thraize.nori.feature.files

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.thraize.nori.core.files.PlatformFiles
import app.thraize.nori.core.ui.components.NoriDialog
import app.thraize.nori.data.ImportResult
import app.thraize.nori.data.ImportState
import app.thraize.nori.data.LocalImporter
import org.koin.compose.koinInject

private val IMPORTABLE = listOf("cbz", "zip", "pdf")

/** Opens the file picker; whatever is chosen is imported in the background (see [ImportStatus]). */
@Composable
fun rememberImportPicker(): () -> Unit {
    val files: PlatformFiles = koinInject()
    val importer: LocalImporter = koinInject()
    return remember(files, importer) {
        { files.pick(IMPORTABLE) { picked -> if (picked != null) importer.start(picked) } }
    }
}

/** The progress and the answer of an import, shown over whatever screen it was started from. */
@Composable
fun ImportStatus(onOpen: (mangaId: String) -> Unit, importer: LocalImporter = koinInject()) {
    val state by importer.state.collectAsState()
    var hiddenFor by remember { mutableStateOf<String?>(null) }
    when (val s = state) {
        ImportState.Idle -> Unit
        is ImportState.Working -> if (hiddenFor != s.name) {
            NoriDialog(
                title = "Importing",
                body = if (s.total > 0) "${s.name}\n${s.done} of ${s.total} pages" else s.name,
                confirm = "Keep going in the background",
                cancel = "",
                onConfirm = { hiddenFor = s.name },
                onDismiss = { hiddenFor = s.name },
            )
        }
        is ImportState.Finished -> when (val r = s.result) {
            is ImportResult.Imported -> NoriDialog(
                title = "Imported",
                body = "“${r.title}” is on your shelf: ${r.chapters} ${if (r.chapters == 1) "chapter" else "chapters"}, ${r.pages} pages.",
                confirm = "Open",
                cancel = "Done",
                onConfirm = { importer.dismiss(); onOpen(r.mangaId) },
                onDismiss = importer::dismiss,
            )
            is ImportResult.Failed -> NoriDialog(
                title = "Couldn't import",
                body = r.reason,
                confirm = "OK",
                cancel = "",
                onConfirm = importer::dismiss,
                onDismiss = importer::dismiss,
            )
        }
    }
}
