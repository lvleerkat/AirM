package com.lvleerkat.airm.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lvleerkat.airm.data.AppSettings
import com.lvleerkat.airm.data.SettingsRepository

val AirGood = Color(0xFF3FB950)
val AirBad = Color(0xFFF85149)
val AirStop = Color(0xFF4A505A)

// Fixed colours (not the wallpaper-based ones), so they look the same on every phone.
private fun darkColors(accent: Color): ColorScheme {
    val base = Color(0xFF0E1116)
    val on = if (accent.luminance() > 0.4f) Color.Black else Color.White
    return darkColorScheme(
        primary = accent,
        onPrimary = on,
        primaryContainer = lerp(base, accent, 0.42f),
        onPrimaryContainer = Color.White,
        secondary = accent,
        onSecondary = on,
        secondaryContainer = lerp(base, accent, 0.32f),
        onSecondaryContainer = Color.White,
        tertiary = accent,
        background = base,
        surface = base,
        surfaceVariant = Color(0xFF1B2028),
        surfaceContainer = Color(0xFF151A21),
        surfaceContainerHigh = Color(0xFF1B2028),
        surfaceContainerHighest = Color(0xFF242A33),
    )
}

private fun lightColors(chosen: Color): ColorScheme {
    // Pale colours are darkened so they still show on white.
    val accent = if (chosen.luminance() > 0.4f) lerp(chosen, Color.Black, 0.45f) else chosen
    val container = lerp(Color.White, accent, 0.18f)
    val onContainer = lerp(Color.Black, accent, 0.3f)
    return lightColorScheme(
        primary = accent,
        onPrimary = Color.White,
        primaryContainer = container,
        onPrimaryContainer = onContainer,
        secondary = accent,
        onSecondary = Color.White,
        secondaryContainer = container,
        onSecondaryContainer = onContainer,
        tertiary = accent,
        background = Color.White,
        surface = Color.White,
        surfaceVariant = Color(0xFFF0F1F3),
        surfaceContainer = Color(0xFFF4F5F7),
        surfaceContainerHigh = Color(0xFFEEF0F2),
        surfaceContainerHighest = Color(0xFFE6E8EB),
    )
}

@Composable
fun AirMTheme(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val repo = remember { SettingsRepository(ctx) }
    val settings by repo.flow.collectAsStateWithLifecycle(initialValue = AppSettings())
    val accent = Color(settings.shownThemeColor)
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColors(accent) else lightColors(accent), content = content)
}
