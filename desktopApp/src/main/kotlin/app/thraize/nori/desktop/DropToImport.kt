package app.thraize.nori.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.awtTransferable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.thraize.nori.core.files.DesktopPlatformFiles
import app.thraize.nori.core.files.PlatformFiles
import app.thraize.nori.core.ui.DesktopNotice
import app.thraize.nori.data.LocalImporter
import org.koin.mp.KoinPlatform
import java.awt.datatransfer.DataFlavor
import java.io.File

private val IMPORTABLE = setOf("cbz", "zip", "pdf")

/** Files dropped anywhere on the window are imported, as if chosen with the Import button. */
@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
fun DropToImport(content: @Composable () -> Unit) {
    var over by remember { mutableStateOf(false) }
    val target = remember {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) { over = true }
            override fun onExited(event: DragAndDropEvent) { over = false }
            override fun onEnded(event: DragAndDropEvent) { over = false }
            override fun onDrop(event: DragAndDropEvent): Boolean {
                over = false
                val dropped = runCatching { event.awtTransferable.getTransferData(DataFlavor.javaFileListFlavor) as List<*> }.getOrNull()
                return import(dropped.orEmpty().filterIsInstance<File>())
            }
        }
    }
    Box(
        Modifier.fillMaxSize().dragAndDropTarget(
            shouldStartDragAndDrop = { event -> event.awtTransferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor) },
            target = target,
        ),
    ) {
        content()
        AnimatedVisibility(over, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(Color(0xCC111016)), contentAlignment = Alignment.Center) {
                BasicText("Drop to import", style = TextStyle(color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.SemiBold))
            }
        }
    }
}

private fun import(files: List<File>): Boolean {
    val usable = files.filter { it.isFile && it.extension.lowercase() in IMPORTABLE }
    val first = usable.firstOrNull()
    if (first == null) {
        DesktopNotice.show("Nori can import CBZ, ZIP and PDF files")
        return false
    }
    // The importer takes one at a time.
    if (usable.size > 1) DesktopNotice.show("Importing ${first.name}. Drop the others one by one.")
    val koin = KoinPlatform.getKoin()
    val picked = (koin.get<PlatformFiles>() as DesktopPlatformFiles).copyIn(first) ?: return false
    koin.get<LocalImporter>().start(picked)
    return true
}
