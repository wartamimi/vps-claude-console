package com.vpsclaude.console.core.designsystem

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Raw brand tokens from the design direction. Screens use [VccColors] roles, never these directly. */
internal object DarkTokens {
    val Background = Color(0xFF0B0D1A)
    val BackgroundAlt = Color(0xFF121522)
    val Surface = Color(0xFF121522)
    val SurfaceRaised = Color(0xFF181B2B)
    val SurfaceSunken = Color(0xFF080A14)
    val TextPrimary = Color(0xFFFAF9FA)
    val TextSecondary = Color(0xFFE5E5E4)
    val TextMuted = Color(0xB3D6D6D5) // #D6D6D5 at 70%
    val Accent = Color(0xFFA5D8FF)
    val ButtonPrimary = Color(0xFFEEF0F6)
    val ButtonText = Color(0xFF040404)
    val Border = Color(0xFF222433)
    val InverseBackground = Color(0xFFEFEDEF)
    val InverseText = Color(0xFF040404)
    val Success = Color(0xFF7EE2A8)
    val Warning = Color(0xFFF5C97A)
    val Danger = Color(0xFFFF8A8A)
    val CodeBackground = Color(0xFF0E1020)
}

/** Light palette defined on its own, not an inversion of the dark one. */
internal object LightTokens {
    val Background = Color(0xFFF7F7FA)
    val BackgroundAlt = Color(0xFFEFF0F5)
    val Surface = Color(0xFFFFFFFF)
    val SurfaceRaised = Color(0xFFFFFFFF)
    val SurfaceSunken = Color(0xFFEDEEF3)
    val TextPrimary = Color(0xFF0B0D1A)
    val TextSecondary = Color(0xFF3C3F4E)
    val TextMuted = Color(0xFF6B6E7D)
    val Accent = Color(0xFF1F6FB2) // darker blue so it passes contrast on white
    val ButtonPrimary = Color(0xFF0B0D1A)
    val ButtonText = Color(0xFFFAF9FA)
    val Border = Color(0xFFE2E3EA)
    val InverseBackground = Color(0xFF121522)
    val InverseText = Color(0xFFFAF9FA)
    val Success = Color(0xFF1E8E4E)
    val Warning = Color(0xFFA86A00)
    val Danger = Color(0xFFC62E2E)
    val CodeBackground = Color(0xFFF1F2F7)
}

/** Semantic colour roles shared by every screen. */
@Immutable
data class VccColors(
    val background: Color,
    val backgroundAlt: Color,
    val surface: Color,
    val surfaceRaised: Color,
    val surfaceSunken: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val accent: Color,
    val accentGlow: Color,
    val buttonPrimary: Color,
    val buttonText: Color,
    val border: Color,
    val inverseBackground: Color,
    val inverseText: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val codeBackground: Color,
    val isDark: Boolean,
)

val DarkVccColors = VccColors(
    background = DarkTokens.Background,
    backgroundAlt = DarkTokens.BackgroundAlt,
    surface = DarkTokens.Surface,
    surfaceRaised = DarkTokens.SurfaceRaised,
    surfaceSunken = DarkTokens.SurfaceSunken,
    textPrimary = DarkTokens.TextPrimary,
    textSecondary = DarkTokens.TextSecondary,
    textMuted = DarkTokens.TextMuted,
    accent = DarkTokens.Accent,
    accentGlow = DarkTokens.Accent.copy(alpha = 0.18f),
    buttonPrimary = DarkTokens.ButtonPrimary,
    buttonText = DarkTokens.ButtonText,
    border = DarkTokens.Border,
    inverseBackground = DarkTokens.InverseBackground,
    inverseText = DarkTokens.InverseText,
    success = DarkTokens.Success,
    warning = DarkTokens.Warning,
    danger = DarkTokens.Danger,
    codeBackground = DarkTokens.CodeBackground,
    isDark = true,
)

val LightVccColors = VccColors(
    background = LightTokens.Background,
    backgroundAlt = LightTokens.BackgroundAlt,
    surface = LightTokens.Surface,
    surfaceRaised = LightTokens.SurfaceRaised,
    surfaceSunken = LightTokens.SurfaceSunken,
    textPrimary = LightTokens.TextPrimary,
    textSecondary = LightTokens.TextSecondary,
    textMuted = LightTokens.TextMuted,
    accent = LightTokens.Accent,
    accentGlow = LightTokens.Accent.copy(alpha = 0.12f),
    buttonPrimary = LightTokens.ButtonPrimary,
    buttonText = LightTokens.ButtonText,
    border = LightTokens.Border,
    inverseBackground = LightTokens.InverseBackground,
    inverseText = LightTokens.InverseText,
    success = LightTokens.Success,
    warning = LightTokens.Warning,
    danger = LightTokens.Danger,
    codeBackground = LightTokens.CodeBackground,
    isDark = false,
)

val LocalVccColors = staticCompositionLocalOf { DarkVccColors }
