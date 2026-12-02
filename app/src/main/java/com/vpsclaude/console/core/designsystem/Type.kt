package com.vpsclaude.console.core.designsystem

import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.vpsclaude.console.R

/** Host Grotesk and JetBrains Mono, bundled as variable fonts (SIL Open Font License). */
@OptIn(ExperimentalTextApi::class)
private fun hostGrotesk(weight: FontWeight) = Font(
    R.font.host_grotesk,
    weight = weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

@OptIn(ExperimentalTextApi::class)
private fun jetBrainsMono(weight: FontWeight) = Font(
    R.font.jetbrains_mono,
    weight = weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

val HostGrotesk = FontFamily(
    hostGrotesk(FontWeight.Normal),
    hostGrotesk(FontWeight.Medium),
    hostGrotesk(FontWeight.SemiBold),
)

val JetBrainsMono = FontFamily(
    jetBrainsMono(FontWeight.Normal),
    jetBrainsMono(FontWeight.Medium),
    jetBrainsMono(FontWeight.SemiBold),
)

/** Five sizes only: title 26, section 18, body 15, metadata 12.5, code 13 (user adjustable). */
@Immutable
data class VccType(
    val screenTitle: TextStyle,
    val sectionTitle: TextStyle,
    val cardTitle: TextStyle,
    val body: TextStyle,
    val bodyStrong: TextStyle,
    val metadata: TextStyle,
    val label: TextStyle,
    val code: TextStyle,
    val codeSmall: TextStyle,
)

fun vccType(codeSize: TextUnit = 13.sp) = VccType(
    screenTitle = TextStyle(fontFamily = HostGrotesk, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, lineHeight = 32.sp, letterSpacing = (-0.3).sp),
    sectionTitle = TextStyle(fontFamily = HostGrotesk, fontWeight = FontWeight.Medium, fontSize = 18.sp, lineHeight = 24.sp),
    cardTitle = TextStyle(fontFamily = HostGrotesk, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 22.sp),
    body = TextStyle(fontFamily = HostGrotesk, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp),
    bodyStrong = TextStyle(fontFamily = HostGrotesk, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 22.sp),
    metadata = TextStyle(fontFamily = HostGrotesk, fontWeight = FontWeight.Normal, fontSize = 12.5.sp, lineHeight = 17.sp),
    label = TextStyle(fontFamily = HostGrotesk, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.2.sp),
    code = TextStyle(fontFamily = JetBrainsMono, fontWeight = FontWeight.Normal, fontSize = codeSize, lineHeight = codeSize * 1.5f),
    codeSmall = TextStyle(fontFamily = JetBrainsMono, fontWeight = FontWeight.Normal, fontSize = 12.5.sp, lineHeight = 18.sp),
)

val LocalVccType = staticCompositionLocalOf { vccType() }

internal fun materialTypography(t: VccType) = Typography(
    headlineMedium = t.screenTitle,
    headlineSmall = t.screenTitle.copy(fontSize = 22.sp, lineHeight = 28.sp),
    titleLarge = t.sectionTitle,
    titleMedium = t.cardTitle,
    titleSmall = t.label,
    bodyLarge = t.body,
    bodyMedium = t.body.copy(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = t.metadata,
    labelLarge = t.label.copy(fontSize = 14.sp),
    labelMedium = t.label,
    labelSmall = t.metadata,
)
