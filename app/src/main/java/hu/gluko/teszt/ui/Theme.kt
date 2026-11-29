package hu.gluko.teszt.ui

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

class Colors(
    val background: Color,
    val surface: Color,
    val surfaceHigh: Color,
    val text: Color,
    val dim: Color,
    val faint: Color,
    val accent: Color,
    val low: Color,
    val high: Color,
    val dark: Boolean,
)

val DarkColors = Colors(
    background = Color(0xFF0F1115),
    surface = Color(0xFF181B21),
    surfaceHigh = Color(0xFF22262D),
    text = Color(0xFFECEEF2),
    dim = Color(0xFF8C929E),
    faint = Color(0xFF3A3F48),
    accent = Color(0xFF5EC4A0),
    low = Color(0xFFF06E6E),
    high = Color(0xFFF0BE5A),
    dark = true,
)

val LightColors = Colors(
    background = Color(0xFFF3F4F6),
    surface = Color(0xFFFFFFFF),
    surfaceHigh = Color(0xFFE9ECF0),
    text = Color(0xFF16191E),
    dim = Color(0xFF636B78),
    faint = Color(0xFFCDD2D9),
    accent = Color(0xFF23966F),
    low = Color(0xFFD33F3F),
    high = Color(0xFFC07F0C),
    dark = false,
)

/**
 * Colours of the current theme. The screen is rebuilt when the theme changes
 * (see MainActivity), so plain reads are enough.
 */
object Palette {
    @Volatile var current: Colors = DarkColors

    val Background get() = current.background
    val Surface get() = current.surface
    val SurfaceHigh get() = current.surfaceHigh
    val Text get() = current.text
    val Dim get() = current.dim
    val Faint get() = current.faint
    val Accent get() = current.accent
    val Low get() = current.low
    val High get() = current.high
}

private val typography = Typography(
    titleLarge = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.2.sp),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 16.sp),
    bodyMedium = TextStyle(fontSize = 14.sp),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.4.sp),
)

@Composable
fun GlukoTheme(colors: Colors, content: @Composable () -> Unit) {
    Palette.current = colors
    val scheme = if (colors.dark) darkColorScheme(
        primary = colors.accent, onPrimary = colors.background, secondary = colors.accent,
        background = colors.background, onBackground = colors.text, surface = colors.surface, onSurface = colors.text,
        surfaceVariant = colors.surfaceHigh, onSurfaceVariant = colors.dim, outline = colors.faint, error = colors.low,
        surfaceContainerLow = colors.surface, surfaceContainerHigh = colors.surfaceHigh,
    ) else lightColorScheme(
        primary = colors.accent, onPrimary = Color.White, secondary = colors.accent,
        background = colors.background, onBackground = colors.text, surface = colors.surface, onSurface = colors.text,
        surfaceVariant = colors.surfaceHigh, onSurfaceVariant = colors.dim, outline = colors.faint, error = colors.low,
        surfaceContainerLow = colors.surface, surfaceContainerHigh = colors.surfaceHigh,
    )
    MaterialTheme(colorScheme = scheme, typography = typography) {
        // Without this, text outside a Surface defaults to black.
        CompositionLocalProvider(LocalContentColor provides colors.text, content = content)
    }
}

/** Colour for a value given the alarm limits. */
fun rangeColor(mmol: Double, low: Double, high: Double): Color = when {
    mmol < low -> Palette.Low
    mmol > high -> Palette.High
    else -> Palette.Text
}
