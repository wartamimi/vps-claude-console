package com.vpsclaude.console.core.designsystem

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes as M3Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import com.vpsclaude.console.domain.model.ThemeMode

private fun VccColors.toMaterial(): ColorScheme = if (isDark) {
    darkColorScheme(
        primary = accent,
        onPrimary = DarkTokens.Background,
        primaryContainer = surfaceRaised,
        onPrimaryContainer = textPrimary,
        secondary = textSecondary,
        onSecondary = background,
        background = background,
        onBackground = textPrimary,
        surface = surface,
        onSurface = textPrimary,
        surfaceVariant = surfaceRaised,
        onSurfaceVariant = textMuted,
        surfaceContainer = surface,
        surfaceContainerHigh = surfaceRaised,
        surfaceContainerHighest = surfaceRaised,
        surfaceContainerLow = backgroundAlt,
        surfaceContainerLowest = background,
        outline = border,
        outlineVariant = border,
        error = danger,
        onError = DarkTokens.Background,
        inverseSurface = inverseBackground,
        inverseOnSurface = inverseText,
        secondaryContainer = accentGlow,
        onSecondaryContainer = textPrimary,
    )
} else {
    lightColorScheme(
        primary = accent,
        onPrimary = LightTokens.Surface,
        primaryContainer = backgroundAlt,
        onPrimaryContainer = textPrimary,
        secondary = textSecondary,
        onSecondary = surface,
        background = background,
        onBackground = textPrimary,
        surface = surface,
        onSurface = textPrimary,
        surfaceVariant = backgroundAlt,
        onSurfaceVariant = textMuted,
        surfaceContainer = surface,
        surfaceContainerHigh = surface,
        surfaceContainerHighest = backgroundAlt,
        surfaceContainerLow = background,
        surfaceContainerLowest = surface,
        outline = border,
        outlineVariant = border,
        error = danger,
        onError = LightTokens.Surface,
        inverseSurface = inverseBackground,
        inverseOnSurface = inverseText,
        secondaryContainer = accentGlow,
        onSecondaryContainer = textPrimary,
    )
}

@Composable
fun VccTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    dynamicColor: Boolean = false,
    codeFontSizeSp: Int = 13,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val colors = if (dark) DarkVccColors else LightVccColors
    val type = remember(codeFontSizeSp) { vccType(codeFontSizeSp.sp) }
    val context = LocalContext.current
    val scheme = if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        // Dynamic colour only tints Material components; brand surfaces keep the VCC tokens.
        if (dark) dynamicDarkColorScheme(context).copy(background = colors.background, surface = colors.surface)
        else dynamicLightColorScheme(context).copy(background = colors.background, surface = colors.surface)
    } else {
        colors.toMaterial()
    }
    val vccColors = if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        colors.copy(accent = scheme.primary, accentGlow = scheme.primary.copy(alpha = 0.16f))
    } else colors

    CompositionLocalProvider(LocalVccColors provides vccColors, LocalVccType provides type) {
        MaterialTheme(
            colorScheme = scheme,
            typography = materialTypography(type),
            shapes = M3Shapes(
                extraSmall = RoundedCornerShape(8.dp),
                small = RoundedCornerShape(12.dp),
                medium = RoundedCornerShape(16.dp),
                large = RoundedCornerShape(24.dp),
                extraLarge = RoundedCornerShape(28.dp),
            ),
            content = content,
        )
    }
}

/** Shorthand for the design tokens inside composables. */
object Vcc {
    val colors: VccColors
        @Composable @ReadOnlyComposable get() = LocalVccColors.current
    val type: VccType
        @Composable @ReadOnlyComposable get() = LocalVccType.current
}
