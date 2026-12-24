package app.thraize.nori.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import app.thraize.nori.core.storage.DesktopOs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.awt.MouseInfo
import java.awt.Robot

/**
 * Java has no call for this. Linux and macOS have a command that holds the screen awake for as long as it runs; on
 * Windows, "moving" the pointer to where it already is counts as activity. Best effort: a system without the command
 * dims as usual.
 */
@Composable
actual fun KeepScreenOn(enabled: Boolean) {
    if (!enabled) return
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            when (DesktopOs.current) {
                DesktopOs.Windows -> nudgePointer()
                DesktopOs.MacOs -> hold("caffeinate", "-d", "-w", ProcessHandle.current().pid().toString())
                DesktopOs.Linux -> {
                    val sleep = arrayOf("sleep", "infinity")
                    hold("gnome-session-inhibit", "--inhibit", "idle", "--reason", "Reading", *sleep)
                    hold("systemd-inhibit", "--what=idle", "--who=Nori", "--why=Reading", *sleep)
                }
            }
        }
    }
}

/** Runs [command] until this is cancelled. Returns if it can't be started or ends by itself. */
private suspend fun hold(vararg command: String) {
    val process = runCatching {
        ProcessBuilder(*command)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start()
    }.getOrNull() ?: return
    // Leaving the reader cancels the effect; quitting the app does not, so that is covered separately.
    val atExit = Thread { process.stop() }
    Runtime.getRuntime().addShutdownHook(atExit)
    try {
        // Outside its own desktop a command may start and give up at once: then the next one gets its turn.
        while (process.isAlive) delay(1_000)
    } finally {
        process.stop()
        runCatching { Runtime.getRuntime().removeShutdownHook(atExit) }
    }
}

/** The inhibitors run `sleep` as a child of their own, which would otherwise stay behind. */
private fun Process.stop() {
    descendants().forEach { it.destroy() }
    destroy()
}

private suspend fun nudgePointer() {
    val robot = runCatching { Robot() }.getOrNull() ?: return
    while (true) {
        runCatching { MouseInfo.getPointerInfo()?.location?.let { robot.mouseMove(it.x, it.y) } }
        delay(NUDGE_EVERY_MS)
    }
}

/** Shorter than the shortest "turn off the screen" setting Windows offers (a minute). */
private const val NUDGE_EVERY_MS = 45_000L
