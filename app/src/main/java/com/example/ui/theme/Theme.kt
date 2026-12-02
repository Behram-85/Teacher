package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val TeacherLightColorScheme = lightColorScheme(
    primary = OxfordInk,
    onPrimary = Color.White,
    primaryContainer = OxfordInkContainer,
    onPrimaryContainer = OnOxfordInkContainer,
    secondary = TerracottaAmber,
    onSecondary = Color.White,
    secondaryContainer = TerracottaAmberContainer,
    onSecondaryContainer = OnTerracottaAmberContainer,
    tertiary = CitationEmerald,
    onTertiary = Color.White,
    tertiaryContainer = CitationEmeraldContainer,
    onTertiaryContainer = OnCitationEmeraldContainer,
    background = WarmAlabaster,
    onBackground = SlateCharcoal,
    surface = WarmPaper,
    onSurface = SlateCharcoal,
    surfaceVariant = WarmParchment,
    onSurfaceVariant = SlateMuted,
    surfaceContainerLowest = WarmPaper,
    surfaceContainerLow = Color(0xFFF7F4EE),
    surfaceContainer = WarmParchment,
    surfaceContainerHigh = WarmSurfaceHigh,
    outline = WarmOutline,
    outlineVariant = WarmOutlineSubtle,
    error = CrimsonError,
    onError = Color.White,
    errorContainer = CrimsonErrorContainer,
    onErrorContainer = Color(0xFF410002),
)

private val TeacherDarkColorScheme = darkColorScheme(
    primary = LuminousSky,
    onPrimary = OxfordInkDark,
    primaryContainer = DeepIndigoContainer,
    onPrimaryContainer = OnDeepIndigoContainer,
    secondary = WarmGlowAmber,
    onSecondary = Color(0xFF431D05),
    secondaryContainer = DeepAmberContainer,
    onSecondaryContainer = OnDeepAmberContainer,
    tertiary = MintCitation,
    onTertiary = Color(0xFF043223),
    tertiaryContainer = DeepMintContainer,
    onTertiaryContainer = OnDeepMintContainer,
    background = MidnightCanvas,
    onBackground = IvoryInk,
    surface = MidnightSurface,
    onSurface = IvoryInk,
    surfaceVariant = MidnightSurfaceHigh,
    onSurfaceVariant = CoolSlateMuted,
    surfaceContainerLowest = MidnightCanvas,
    surfaceContainerLow = MidnightSurface,
    surfaceContainer = MidnightSurfaceHigh,
    surfaceContainerHigh = MidnightSurfaceHighest,
    outline = MidnightOutline,
    outlineVariant = Color(0xFF253042),
    error = DarkError,
    onError = Color(0xFF690005),
    errorContainer = DarkErrorContainer,
    onErrorContainer = Color(0xFFFFDAD6),
)

val TeacherShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun TeacherTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) TeacherDarkColorScheme else TeacherLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = TeacherTypography,
        shapes = TeacherShapes,
        content = content
    )
}
