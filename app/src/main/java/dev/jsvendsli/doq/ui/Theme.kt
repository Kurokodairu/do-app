package dev.jsvendsli.doq.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import dev.jsvendsli.doq.R
import dev.jsvendsli.doq.data.ThemeMode

@Immutable
data class DoColors(
    val bg: Color,
    val card: Color,
    val ink: Color,
    val onInk: Color,
    val muted: Color,
    val ring: Color,
    val line: Color,
    val red: Color,
    val redText: Color,
    val switchOff: Color,
    val dark: Boolean,
)

val LightColors = DoColors(
    bg = Color(0xFFFFFFFF), card = Color(0xFFF2F2F2), ink = Color(0xFF111111), onInk = Color(0xFFFFFFFF),
    muted = Color(0xFF5E5E5E), ring = Color(0xFF8A8A8A), line = Color(0xFFE3E3E3),
    red = Color(0xFFD71921), redText = Color(0xFFC8161E), switchOff = Color(0xFFC4C4C4), dark = false,
)

val DarkColors = DoColors(
    bg = Color(0xFF000000), card = Color(0xFF161616), ink = Color(0xFFF2F2F2), onInk = Color(0xFF111111),
    muted = Color(0xFFA0A0A0), ring = Color(0xFF6E6E6E), line = Color(0xFF262626),
    red = Color(0xFFD71921), redText = Color(0xFFFF4D4D), switchOff = Color(0xFF3A3A3A), dark = true,
)

val LocalDo = staticCompositionLocalOf { LightColors }

/** Dot-matrix display font (Doto, SIL OFL). Used for the logo and big numbers only. */
val Doto = FontFamily(Font(R.font.doto, FontWeight.Black))

@Composable
fun DoTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val c = if (dark) DarkColors else LightColors
    val scheme = if (dark) {
        darkColorScheme(
            primary = c.ink, onPrimary = c.onInk, background = c.bg, onBackground = c.ink,
            surface = c.bg, onSurface = c.ink, surfaceVariant = c.card, onSurfaceVariant = c.muted,
            surfaceContainerHigh = c.card, surfaceContainerHighest = c.card, surfaceContainerLow = c.bg,
            surfaceContainer = c.card, outline = c.ring, outlineVariant = c.line,
            secondaryContainer = c.card, onSecondaryContainer = c.ink, error = c.redText,
        )
    } else {
        lightColorScheme(
            primary = c.ink, onPrimary = c.onInk, background = c.bg, onBackground = c.ink,
            surface = c.bg, onSurface = c.ink, surfaceVariant = c.card, onSurfaceVariant = c.muted,
            surfaceContainerHigh = c.bg, surfaceContainerHighest = c.card, surfaceContainerLow = c.bg,
            surfaceContainer = c.card, outline = c.ring, outlineVariant = c.line,
            secondaryContainer = c.card, onSecondaryContainer = c.ink, error = c.redText,
        )
    }
    val base = Typography()
    val typography = base.copy(
        bodyLarge = base.bodyLarge.copy(fontSize = 16.sp, fontWeight = FontWeight.Medium),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Bold),
    )
    CompositionLocalProvider(LocalDo provides c) {
        MaterialTheme(colorScheme = scheme, typography = typography, content = content)
    }
}

val PageTitle = TextStyle(fontSize = 40.sp, lineHeight = 46.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1.2).sp)
val SectionStyle = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
