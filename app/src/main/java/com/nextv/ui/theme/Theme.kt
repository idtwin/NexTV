package com.nextv.ui.theme

import androidx.compose.runtime.Composable
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

@OptIn(ExperimentalTvMaterial3Api::class)
private val NexTVDarkColorScheme = darkColorScheme(
    primary = NexTVAmber,
    onPrimary = NexTVBackground,
    primaryContainer = NexTVSurfaceElevated,
    onPrimaryContainer = NexTVTextPrimary,
    secondary = NexTVLiveRed,
    onSecondary = NexTVTextPrimary,
    secondaryContainer = NexTVSurface,
    onSecondaryContainer = NexTVTextPrimary,
    tertiary = NexTVAmber,
    onTertiary = NexTVBackground,
    background = NexTVBackground,
    onBackground = NexTVTextPrimary,
    surface = NexTVSurface,
    onSurface = NexTVTextPrimary,
    surfaceVariant = NexTVSurfaceElevated,
    onSurfaceVariant = NexTVTextSecondary,
    inverseSurface = NexTVSurfaceElevated,
    inverseOnSurface = NexTVTextPrimary,
    border = NexTVBorder,
    borderVariant = NexTVBorder,
    error = NexTVLiveRed,
    onError = NexTVTextPrimary,
)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun NexTVTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = NexTVDarkColorScheme,
        typography = NexTVTypography,
        content = content,
    )
}
