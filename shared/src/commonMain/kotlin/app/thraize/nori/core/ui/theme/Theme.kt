package app.thraize.nori.core.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

@Immutable
class NoriColors(
    val isDark: Boolean,
    val canvas: Color,
    val surface: Color,
    val ink: Color,
    val inkSoft: Color,
    val hairline: Color,
    val accent: Color,
    val accentSoft: Color,
    val onAccent: Color,
    val pastels: List<Color>,
    val statusOngoing: Color,
    val statusCompleted: Color,
    val statusHiatus: Color,
    val statusCancelled: Color,
    val star: Color,
    /** The "paper" behind manga pages in the reader. */
    val paper: Color,
)

val LightNoriColors = NoriColors(
    isDark = false,
    canvas = Color(0xFFF7F4EE),
    surface = Color(0xFFFFFFFF),
    ink = Color(0xFF1C1B26),
    inkSoft = Color(0xFF7B7885),
    hairline = Color(0xFFE6E0D6),
    accent = Color(0xFF5B4BD9),
    accentSoft = Color(0xFFECE9FB),
    onAccent = Color(0xFFFFFFFF),
    pastels = listOf(
        Color(0xFFF1DDD0), // peach
        Color(0xFFDDD8F3), // lavender
        Color(0xFFD3E9DF), // mint
        Color(0xFFD6E4F2), // sky
        Color(0xFFF3EBCB), // butter
        Color(0xFFF0D8DF), // rose
    ),
    statusOngoing = Color(0xFF6DBF9A),
    statusCompleted = Color(0xFF7DA9DB),
    statusHiatus = Color(0xFFE2B84F),
    statusCancelled = Color(0xFFDE8FA3),
    star = Color(0xFFE8B04A),
    paper = Color(0xFFF4EFE6),
)

/** Same personality at night: ink-blue canvas, softened pastels that stay legible behind dark text. */
val DarkNoriColors = NoriColors(
    isDark = true,
    canvas = Color(0xFF111016),
    surface = Color(0xFF1A1922),
    ink = Color(0xFFEEEBF7),
    inkSoft = Color(0xFF9D9AAB),
    hairline = Color(0xFF2A2833),
    accent = Color(0xFFA89DFF),
    accentSoft = Color(0xFF2A2646),
    onAccent = Color(0xFF111016),
    pastels = listOf(
        Color(0xFF4A3A33), // peach
        Color(0xFF3E3866), // lavender
        Color(0xFF2C4A3E), // mint
        Color(0xFF2C4361), // sky
        Color(0xFF51482C), // butter
        Color(0xFF5C3445), // rose
    ),
    statusOngoing = Color(0xFF63B38F),
    statusCompleted = Color(0xFF6F9FD6),
    statusHiatus = Color(0xFFD8AE47),
    statusCancelled = Color(0xFFD7849A),
    star = Color(0xFFE8B04A),
    paper = Color(0xFF18171F),
)

/** Deterministic pastel for a given id, used as a cover placeholder / card tint. */
fun NoriColors.pastelFor(seed: String): Color =
    pastels[(seed.hashCode() and Int.MAX_VALUE) % pastels.size]

/** Editorial feel: a serif for titles and headings, a clean sans for everything you tap and read. */
object NoriType {
    private val Display = FontFamily.Serif

    val wordmark = TextStyle(fontFamily = Display, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.6).sp)
    val heroTitle = TextStyle(fontFamily = Display, fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp)
    val cardTitle = TextStyle(fontSize = 12.5.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold)
    val chip = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.1.sp)
    val caption = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium)
    val small = TextStyle(fontSize = 11.5.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium)
    val screenTitle = TextStyle(fontFamily = Display, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp)
    val sectionTitle = TextStyle(fontFamily = Display, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp)
    val button = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.1.sp)
    val body = TextStyle(fontSize = 14.sp, lineHeight = 22.sp, fontWeight = FontWeight.Normal)
}

val LocalNoriColors = staticCompositionLocalOf { LightNoriColors }

object Nori {
    val colors: NoriColors
        @Composable @ReadOnlyComposable get() = LocalNoriColors.current
}

/**
 * Noir mode's palette: the same colors with the primary (the wordmark's dot, buttons, selected chips, switches...)
 * turned from purple to the red of the Noir icon.
 */
private fun NoriColors.asNoir(): NoriColors = NoriColors(
    isDark = isDark,
    canvas = canvas, surface = surface, ink = ink, inkSoft = inkSoft, hairline = hairline,
    accent = if (isDark) Color(0xFFFF5A6E) else Color(0xFFD92B45),
    accentSoft = if (isDark) Color(0xFF3A1D25) else Color(0xFFFBE3E7),
    onAccent = onAccent,
    pastels = pastels,
    statusOngoing = statusOngoing, statusCompleted = statusCompleted, statusHiatus = statusHiatus, statusCancelled = statusCancelled,
    star = star, paper = paper,
)

private val LightNoirColors = LightNoriColors.asNoir()
private val DarkNoirColors = DarkNoriColors.asNoir()

@Composable
fun NoriTheme(darkTheme: Boolean, noir: Boolean = false, content: @Composable () -> Unit) {
    val c = when {
        noir -> if (darkTheme) DarkNoirColors else LightNoirColors
        else -> if (darkTheme) DarkNoriColors else LightNoriColors
    }
    CompositionLocalProvider(LocalNoriColors provides c) {
        MaterialTheme(
            colorScheme = (if (darkTheme) darkColorScheme() else lightColorScheme()).copy(
                primary = c.accent,
                onPrimary = c.onAccent,
                background = c.canvas,
                onBackground = c.ink,
                surface = c.surface,
                onSurface = c.ink,
            ),
            content = content,
        )
    }
}
