package com.melhive.airm.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Fire engine red. Keep in step with airm_accent in res/values/colors.xml. */
val AirAccent = Color(0xFFCE2029)
val AirGood = Color(0xFF3FB950)
val AirBad = Color(0xFFF85149)
val AirStop = Color(0xFF4A505A)

// Fixed colours (not the wallpaper-based ones), so the red looks the same on every phone.
private val DarkColors = darkColorScheme(
    primary = AirAccent,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF5C1115),
    onPrimaryContainer = Color.White,
    secondary = AirAccent,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF4A1519),
    onSecondaryContainer = Color.White,
    tertiary = AirAccent,
    background = Color(0xFF0E1116),
    surface = Color(0xFF0E1116),
    surfaceVariant = Color(0xFF1B2028),
    surfaceContainer = Color(0xFF151A21),
    surfaceContainerHigh = Color(0xFF1B2028),
    surfaceContainerHighest = Color(0xFF242A33),
)
private val LightColors = lightColorScheme(
    primary = AirAccent,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDAD7),
    onPrimaryContainer = Color(0xFF410004),
    secondary = AirAccent,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFDAD7),
    onSecondaryContainer = Color(0xFF410004),
    tertiary = AirAccent,
    background = Color.White,
    surface = Color.White,
    surfaceVariant = Color(0xFFF0F1F3),
    surfaceContainer = Color(0xFFF4F5F7),
    surfaceContainerHigh = Color(0xFFEEF0F2),
    surfaceContainerHighest = Color(0xFFE6E8EB),
)

@Composable
fun AirMTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors, content = content)
}
