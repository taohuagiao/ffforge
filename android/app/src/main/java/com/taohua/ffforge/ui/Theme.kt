package com.taohua.ffforge.ui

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
import com.taohua.ffforge.R

@Immutable
data class ForgeColors(
    val bg: Color,
    val glow: Color,
    val panel: Color,
    val panelSoft: Color,
    val ink: Color,
    val muted: Color,
    val line: Color,
    val lineStrong: Color,
    val accent: Color,
    val accentInk: Color,
    val accentSoft: Color,
    val danger: Color,
    val dangerSoft: Color,
    val warn: Color,
    val warnSoft: Color,
    val success: Color,
    val successSoft: Color,
    val isDark: Boolean,
)

val LightForgeColors = ForgeColors(
    bg = Color(0xFFE8EDF0),
    glow = Color(0x1AC24A17),
    panel = Color(0xFFFFFFFF),
    panelSoft = Color(0xFFF2F5F6),
    ink = Color(0xFF13181C),
    muted = Color(0xFF5B666E),
    line = Color(0x1A13181C),
    lineStrong = Color(0x3813181C),
    accent = Color(0xFFC24A17),
    accentInk = Color(0xFFFFFFFF),
    accentSoft = Color(0x1AC24A17),
    danger = Color(0xFFB3261E),
    dangerSoft = Color(0x1AB3261E),
    warn = Color(0xFF8A5A0C),
    warnSoft = Color(0x1F8A5A0C),
    success = Color(0xFF1E7A46),
    successSoft = Color(0x1A1E7A46),
    isDark = false,
)

val DarkForgeColors = ForgeColors(
    bg = Color(0xFF0F1215),
    glow = Color(0x17FF7A3D),
    panel = Color(0xFF181C20),
    panelSoft = Color(0xFF1E2328),
    ink = Color(0xFFEEF1F3),
    muted = Color(0xFF97A2AA),
    line = Color(0x1AEEF1F3),
    lineStrong = Color(0x38EEF1F3),
    accent = Color(0xFFFF7A3D),
    accentInk = Color(0xFF1B0D06),
    accentSoft = Color(0x24FF7A3D),
    danger = Color(0xFFE37A6D),
    dangerSoft = Color(0x24E37A6D),
    warn = Color(0xFFD9A24A),
    warnSoft = Color(0x24D9A24A),
    success = Color(0xFF5FD08A),
    successSoft = Color(0x245FD08A),
    isDark = true,
)

val LocalForgeColors = staticCompositionLocalOf { LightForgeColors }

object ForgeTheme {
    val colors: ForgeColors
        @Composable get() = LocalForgeColors.current

    val mono: FontFamily
        @Composable get() = FontFamily(
            Font(R.font.plex_mono_medium, FontWeight.Medium),
        )
}

val PlexSans = FontFamily(
    Font(R.font.plex_sans_regular, FontWeight.Normal),
    Font(R.font.plex_sans_medium, FontWeight.Medium),
    Font(R.font.plex_sans_semibold, FontWeight.SemiBold),
)

private fun buildTypography(): Typography {
    val base = Typography()
    fun TextStyle.plex() = copy(fontFamily = PlexSans)
    return Typography(
        displayLarge = base.displayLarge.plex(),
        displayMedium = base.displayMedium.plex(),
        displaySmall = base.displaySmall.plex(),
        headlineLarge = base.headlineLarge.plex(),
        headlineMedium = base.headlineMedium.plex(),
        headlineSmall = base.headlineSmall.plex(),
        titleLarge = base.titleLarge.plex().copy(
            fontSize = 23.sp,
            lineHeight = 28.sp,
            fontWeight = FontWeight.SemiBold,
        ),
        titleMedium = base.titleMedium.plex(),
        titleSmall = base.titleSmall.plex(),
        bodyLarge = base.bodyLarge.plex(),
        bodyMedium = base.bodyMedium.plex(),
        bodySmall = base.bodySmall.plex(),
        labelLarge = base.labelLarge.plex(),
        labelMedium = base.labelMedium.plex(),
        labelSmall = base.labelSmall.plex(),
    )
}

@Composable
fun FFForgeTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) DarkForgeColors else LightForgeColors
    val scheme = if (darkTheme) {
        darkColorScheme(
            primary = colors.accent,
            onPrimary = colors.accentInk,
            primaryContainer = colors.accentSoft,
            onPrimaryContainer = colors.ink,
            background = colors.bg,
            onBackground = colors.ink,
            surface = colors.panel,
            onSurface = colors.ink,
            surfaceVariant = colors.panelSoft,
            onSurfaceVariant = colors.muted,
            outline = colors.lineStrong,
            outlineVariant = colors.line,
            error = colors.danger,
            onError = Color.White,
        )
    } else {
        lightColorScheme(
            primary = colors.accent,
            onPrimary = colors.accentInk,
            primaryContainer = colors.accentSoft,
            onPrimaryContainer = colors.ink,
            background = colors.bg,
            onBackground = colors.ink,
            surface = colors.panel,
            onSurface = colors.ink,
            surfaceVariant = colors.panelSoft,
            onSurfaceVariant = colors.muted,
            outline = colors.lineStrong,
            outlineVariant = colors.line,
            error = colors.danger,
            onError = Color.White,
        )
    }
    CompositionLocalProvider(LocalForgeColors provides colors) {
        MaterialTheme(
            colorScheme = scheme,
            typography = buildTypography(),
            content = content,
        )
    }
}
