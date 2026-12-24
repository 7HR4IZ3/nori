package app.thraize.nori.desktop

import androidx.compose.runtime.snapshotFlow
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import app.thraize.nori.core.util.AppCommands
import app.thraize.nori.core.util.AppCommand
import app.thraize.nori.core.ui.components.Tab
import app.thraize.nori.core.ui.DesktopScrollbar
import app.thraize.nori.core.ui.LocalScrollbar
import app.thraize.nori.core.ui.LocalFullscreen
import app.thraize.nori.App
import app.thraize.nori.core.storage.AppDirs
import app.thraize.nori.core.storage.desktopDirs
import app.thraize.nori.core.ui.DesktopAppIconSwitcher
import app.thraize.nori.core.ui.DesktopBack
import app.thraize.nori.core.ui.DesktopNotice
import app.thraize.nori.core.ui.LocalDesktop
import app.thraize.nori.core.util.ReaderKeys
import app.thraize.nori.core.util.ScreenRefresh
import app.thraize.nori.di.desktopModule
import app.thraize.nori.di.initNoriKoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import org.jetbrains.skia.Image
import java.awt.Dimension
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import javax.swing.JOptionPane
import kotlin.system.exitProcess

fun main() {
    val dirs = desktopDirs()
    val lock = lockProfile(dirs)
    if (lock == null) {
        JOptionPane.showMessageDialog(null, "Nori is already open.", "Nori", JOptionPane.INFORMATION_MESSAGE)
        exitProcess(0)
    }
    val icon = DesktopAppIconSwitcher()
    initNoriKoin(desktopModule(dirs, icon))

    val memory = WindowMemory(dirs.data.toNioPath().resolve("window.properties"))
    application(exitProcessOnExit = false) { NoriWindow(icon, memory, onClose = ::exitApplication) }

    // The stores write in the background: a choice made just before closing still has to reach the disk.
    Thread.sleep(LAST_WRITES_MS)
    lock.release()
    exitProcess(0)
}

/**
 * Two copies running on the same files would overwrite each other's library and progress, so only one may. The system
 * lets go of the lock by itself if the app crashes.
 */
private fun lockProfile(dirs: AppDirs): FileLock? {
    val folder = Files.createDirectories(dirs.data.toNioPath())
    val channel = FileChannel.open(folder.resolve("nori.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE)
    return channel.tryLock()
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun NoriWindow(icon: DesktopAppIconSwitcher, memory: WindowMemory, onClose: () -> Unit) {
    val state = remember { memory.open() }
    /** What leaving full screen goes back to. */
    val beforeFullscreen = remember { mutableStateOf(WindowPlacement.Floating) }
    fun setFullscreen(on: Boolean) {
        if (on) beforeFullscreen.value = state.placement
        state.placement = if (on) WindowPlacement.Fullscreen else beforeFullscreen.value
    }
    fun toggleFullscreen() = setFullscreen(state.placement != WindowPlacement.Fullscreen)
    LaunchedEffect(state) { snapshotFlow { Triple(state.size, state.position, state.placement) }.collect { memory.note(state) } }
    val noir by icon.noir.collectAsState()
    val image = remember(noir) { iconPainter(if (noir) "nori-noir.png" else "nori.png") }
    Window(
        onCloseRequest = { memory.save(state); onClose() },
        state = state,
        title = "Nori",
        icon = image,
        onPreviewKeyEvent = ::onShortcut,
        onKeyEvent = { onKey(it, state.placement == WindowPlacement.Fullscreen, ::setFullscreen) },
    ) {
        LaunchedEffect(Unit) { window.minimumSize = Dimension(420, 600) }
        Box(
            Modifier.fillMaxSize().onPointerEvent(PointerEventType.Press, PointerEventPass.Initial) { event ->
                if (event.button == PointerButton.Back) DesktopBack.goBack()
            },
        ) {
            CompositionLocalProvider(
                LocalDesktop provides true,
                LocalScrollbar provides DesktopScrollbar,
                LocalFullscreen provides ::toggleFullscreen,
            ) {
                DropToImport { App() }
            }
            Notice(Modifier.align(Alignment.BottomCenter))
        }
    }
}

private fun iconPainter(name: String): BitmapPainter {
    val bytes = checkNotNull(DesktopAppIconSwitcher::class.java.getResourceAsStream("/$name")) { "$name is missing" }.use { it.readBytes() }
    return BitmapPainter(Image.makeFromEncoded(bytes).toComposeImageBitmap())
}

/** Ctrl with a letter or a number means the same everywhere, also while typing in the search box. */
private fun onShortcut(event: KeyEvent): Boolean {
    if (!event.isCtrlPressed || event.isAltPressed || event.isMetaPressed) return false
    // The system also reports the character of the key, and a text field would take Ctrl+1 for a "1".
    if (event.type == KeyEventType.Unknown) return true
    if (event.type != KeyEventType.KeyDown) return false
    val command = when (event.key) {
        Key.K, Key.F -> AppCommand.Search
        Key.O -> AppCommand.Import
        Key.Comma -> AppCommand.Open(Tab.You)
        else -> TabKeys.indexOf(event.key).takeIf { it >= 0 }?.let { AppCommand.Open(Tab.entries[it]) } ?: return false
    }
    return AppCommands.send(command)
}

/** Ctrl and one of these opens the sidebar's pages, top to bottom. */
private val TabKeys = listOf(Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six)

/** Only sees keys nothing in the window used, so typing in the search box never turns a page. */
private fun onKey(event: KeyEvent, fullscreen: Boolean, setFullscreen: (Boolean) -> Unit): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    if (event.key == Key.F11) {
        setFullscreen(!fullscreen)
        return true
    }
    if (event.isCtrlPressed) {
        when (event.key) {
            Key.Equals, Key.Plus, Key.NumPadAdd -> return ReaderKeys.zooms.tryEmit(1)
            Key.Minus, Key.NumPadSubtract -> return ReaderKeys.zooms.tryEmit(-1)
            Key.Zero, Key.NumPad0 -> return ReaderKeys.zooms.tryEmit(0)
        }
    }
    if (event.key == Key.F5 || event.isCtrlPressed && event.key == Key.R) return ScreenRefresh.refresh()
    if (event.isAltPressed && event.key == Key.DirectionLeft) return DesktopBack.goBack()
    if (event.isAltPressed || event.isCtrlPressed || event.isMetaPressed) return false
    // Nothing listens to these while no chapter is open.
    return when (event.key) {
        Key.Escape -> when {
            fullscreen -> { setFullscreen(false); true }
            else -> DesktopBack.goBack()
        }
        Key.DirectionLeft -> ReaderKeys.arrows.tryEmit(-1)
        Key.DirectionRight -> ReaderKeys.arrows.tryEmit(1)
        Key.DirectionUp -> ReaderKeys.scrolls.tryEmit(-ARROW_SHARE)
        Key.DirectionDown -> ReaderKeys.scrolls.tryEmit(ARROW_SHARE)
        Key.PageUp -> ReaderKeys.scrolls.tryEmit(-PAGE_SHARE)
        Key.PageDown -> ReaderKeys.scrolls.tryEmit(PAGE_SHARE)
        Key.Spacebar -> ReaderKeys.scrolls.tryEmit(if (event.isShiftPressed) -PAGE_SHARE else PAGE_SHARE)
        Key.MoveHome -> ReaderKeys.ends.tryEmit(-1)
        Key.MoveEnd -> ReaderKeys.ends.tryEmit(1)
        Key.Equals, Key.Plus, Key.NumPadAdd -> ReaderKeys.zooms.tryEmit(1)
        Key.Minus, Key.NumPadSubtract -> ReaderKeys.zooms.tryEmit(-1)
        Key.Zero, Key.NumPad0 -> ReaderKeys.zooms.tryEmit(0)
        Key.F -> { setFullscreen(!fullscreen); true }
        Key.Slash -> AppCommands.send(AppCommand.Search)
        else -> false
    }
}

/** A line at the bottom of the window for a few seconds. */
@Composable
private fun Notice(modifier: Modifier) {
    var text by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        DesktopNotice.messages.collectLatest {
            text = it
            visible = true
            delay(NOTICE_MS)
            visible = false
        }
    }
    AnimatedVisibility(visible, modifier.padding(24.dp), enter = fadeIn(), exit = fadeOut()) {
        BasicText(
            text,
            Modifier.background(Color(0xE6262330), CircleShape).padding(horizontal = 18.dp, vertical = 10.dp),
            style = TextStyle(color = Color.White, fontSize = 14.sp),
        )
    }
}

private const val LAST_WRITES_MS = 400L
private const val NOTICE_MS = 4_000L

/** How far one press moves the strip in Scroll mode, as a share of the window's height. */
private const val ARROW_SHARE = 0.25f
private const val PAGE_SHARE = 0.9f
