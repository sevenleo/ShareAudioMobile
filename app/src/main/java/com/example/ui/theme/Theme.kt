package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

private val DarkColorScheme =
  darkColorScheme(
    primary = VividPrimary,
    primaryContainer = VividPrimaryContainer,
    onPrimary = VividOnPrimary,
    onPrimaryContainer = VividOnPrimaryContainer,
    secondary = VividSecondary,
    secondaryContainer = VividSecondaryContainer,
    onSecondary = VividOnSecondary,
    onSecondaryContainer = VividOnSecondaryContainer,
    tertiary = VividTertiary,
    tertiaryContainer = VividTertiaryContainer,
    onTertiary = VividOnTertiary,
    onTertiaryContainer = VividOnTertiaryContainer,
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    outline = VividOutline,
    outlineVariant = VividOutlineVariant
  )

private val LightColorScheme =
  lightColorScheme(
    primary = VividPrimary,
    primaryContainer = VividPrimaryContainer,
    onPrimary = VividOnPrimary,
    onPrimaryContainer = VividOnPrimaryContainer,
    secondary = VividSecondary,
    secondaryContainer = VividSecondaryContainer,
    onSecondary = VividOnSecondary,
    onSecondaryContainer = VividOnSecondaryContainer,
    tertiary = VividTertiary,
    tertiaryContainer = VividTertiaryContainer,
    onTertiary = VividOnTertiary,
    onTertiaryContainer = VividOnTertiaryContainer,
    background = VividBackground,
    onBackground = VividOnBackground,
    surface = VividSurface,
    onSurface = VividOnSurface,
    surfaceVariant = VividSurfaceVariant,
    onSurfaceVariant = VividOnSurfaceVariant,
    outline = VividOutline,
    outlineVariant = VividOutlineVariant
  )

@Composable
fun MyApplicationTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  // Dynamic color is available on Android 12+
  dynamicColor: Boolean = false,
  content: @Composable () -> Unit,
) {
  val colorScheme =
    when {
      dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
        val context = LocalContext.current
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
      }

      darkTheme -> DarkColorScheme
      else -> LightColorScheme
    }

  MaterialTheme(colorScheme = colorScheme, typography = Typography, content = content)
}
