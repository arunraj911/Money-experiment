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

private val LightColorScheme = lightColorScheme(
    primary = EmeraldDeep,
    onPrimary = Color.White,
    primaryContainer = EmeraldSoft,
    onPrimaryContainer = EmeraldDeep,
    secondary = PayPalBlue,
    onSecondary = Color.White,
    secondaryContainer = PayPalTint,
    onSecondaryContainer = PayPalNavy,
    tertiary = AmberPending,
    onTertiary = Color.White,
    tertiaryContainer = AmberContainer,
    onTertiaryContainer = Color(0xFF78350F),
    background = AlabasterBg,
    onBackground = InkPrimary,
    surface = CrispSurface,
    onSurface = InkPrimary,
    surfaceVariant = SoftSurfaceVariant,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = CrispSurface,
    surfaceContainerLow = Color(0xFFF2F5F1),
    surfaceContainer = Color(0xFFECF0EC),
    surfaceContainerHigh = Color(0xFFE5EAE5),
    outline = HairlineOutline,
    outlineVariant = Color(0xFFE2E8E4),
    error = CrimsonError,
    onError = Color.White,
    errorContainer = CrimsonContainer,
    onErrorContainer = Color(0xFF7F1D1D),
)

private val DarkColorScheme = darkColorScheme(
    primary = EmeraldMint,
    onPrimary = EmeraldDeep,
    primaryContainer = EmeraldContainerDark,
    onPrimaryContainer = EmeraldSoft,
    secondary = Color(0xFF5FB3F2),
    onSecondary = PayPalNavy,
    secondaryContainer = PayPalTintDark,
    onSecondaryContainer = Color(0xFFD6ECFF),
    tertiary = AmberDark,
    onTertiary = Color(0xFF3B2806),
    tertiaryContainer = AmberContainerDark,
    onTertiaryContainer = AmberContainer,
    background = ObsidianBg,
    onBackground = ObsidianInk,
    surface = ObsidianSurface,
    onSurface = ObsidianInk,
    surfaceVariant = ObsidianCard,
    onSurfaceVariant = ObsidianMuted,
    surfaceContainerLowest = Color(0xFF0E1714),
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianCard,
    surfaceContainerHigh = Color(0xFF21322C),
    outline = ObsidianOutline,
    outlineVariant = Color(0xFF22332D),
    error = CrimsonDark,
    onError = Color(0xFF450A0A),
    errorContainer = CrimsonContainerDark,
    onErrorContainer = CrimsonContainer,
)

private val TaskPulseShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun TaskPulseTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = TaskPulseShapes,
        content = content,
    )
}
