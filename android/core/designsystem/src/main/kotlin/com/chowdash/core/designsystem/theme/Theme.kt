package com.chowdash.core.designsystem.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val EmberOutline = Color(0xFFE0D2C2)

private val EmberColorScheme = lightColorScheme(
    primary = ChowDashColors.EmberPrimary,
    onPrimary = ChowDashColors.CardSurface,
    primaryContainer = ChowDashColors.AmberBadgeBg,
    onPrimaryContainer = ChowDashColors.EspressoInk,
    secondary = ChowDashColors.EmberDark,
    onSecondary = ChowDashColors.CardSurface,
    secondaryContainer = ChowDashColors.CreamSurfaceVariant,
    onSecondaryContainer = ChowDashColors.EspressoInk,
    tertiary = ChowDashColors.SuccessGreen,
    onTertiary = ChowDashColors.CardSurface,
    background = ChowDashColors.CreamBackground,
    onBackground = ChowDashColors.EspressoInk,
    surface = ChowDashColors.CardSurface,
    onSurface = ChowDashColors.EspressoInk,
    surfaceVariant = ChowDashColors.CreamSurfaceVariant,
    onSurfaceVariant = ChowDashColors.MutedInk,
    surfaceContainerLowest = ChowDashColors.CardSurface,
    surfaceContainerLow = ChowDashColors.CreamBackground,
    surfaceContainer = ChowDashColors.CreamSurfaceVariant,
    outline = EmberOutline,
    outlineVariant = ChowDashColors.CreamSurfaceVariant,
    error = ChowDashColors.ErrorRed,
    onError = ChowDashColors.CardSurface,
)

@Composable
fun ChowDashTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = EmberColorScheme,
        typography = ChowDashTypography,
        shapes = ChowDashShapes,
        content = content,
    )
}
