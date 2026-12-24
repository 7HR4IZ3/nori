package app.thraize.nori.desktop

import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties

/** Opens the window where and how it was closed. */
class WindowMemory(private val file: Path) {
    /** The size and place it has when it doesn't fill the screen. */
    private var floating: Rectangle? = null

    fun open(): WindowState {
        val saved = runCatching { read() }.getOrNull()
        floating = saved?.first
        val screen = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
        val size = saved?.first?.let { DpSize(it.width.dp, it.height.dp) }
            ?: DpSize(minOf(1280, screen.width).dp, minOf(860, screen.height).dp) // roomy, but never larger than the screen
        // A monitor that has since been unplugged would leave the window out of reach.
        val place = saved?.first?.takeIf(::onSomeScreen)?.let { WindowPosition(it.x.dp, it.y.dp) } ?: WindowPosition(Alignment.Center)
        return WindowState(if (saved?.second == true) WindowPlacement.Maximized else WindowPlacement.Floating, position = place, size = size)
    }

    /** Call whenever the window changed: only its floating size is worth keeping. */
    fun note(state: WindowState) {
        val at = state.position
        if (state.placement != WindowPlacement.Floating || at !is WindowPosition.Absolute) return
        floating = Rectangle(at.x.value.toInt(), at.y.value.toInt(), state.size.width.value.toInt(), state.size.height.value.toInt())
    }

    fun save(state: WindowState) {
        note(state)
        val bounds = floating ?: return
        val values = Properties().apply {
            setProperty("x", "${bounds.x}")
            setProperty("y", "${bounds.y}")
            setProperty("width", "${bounds.width}")
            setProperty("height", "${bounds.height}")
            setProperty("maximized", "${state.placement == WindowPlacement.Maximized}")
        }
        runCatching { Files.newBufferedWriter(file).use { values.store(it, null) } }
    }

    private fun read(): Pair<Rectangle, Boolean>? {
        if (!Files.exists(file)) return null
        val values = Properties().apply { Files.newBufferedReader(file).use(::load) }
        fun number(key: String) = values.getProperty(key).toInt()
        val bounds = Rectangle(number("x"), number("y"), number("width").coerceIn(420, 16_000), number("height").coerceIn(600, 16_000))
        return bounds to values.getProperty("maximized").toBoolean()
    }

    private fun onSomeScreen(bounds: Rectangle): Boolean =
        GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices.any { screen ->
            // Enough of the title bar has to be on it to take hold of.
            val seen = screen.defaultConfiguration.bounds.intersection(Rectangle(bounds.x, bounds.y, bounds.width, 40))
            seen.width >= 120 && seen.height >= 20
        }
}
