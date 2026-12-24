package com.lvleerkat.airm.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lvleerkat.airm.data.AppSettings
import com.lvleerkat.airm.data.IDLE_STOP_CHOICES
import com.lvleerkat.airm.data.SettingsRepository
import com.lvleerkat.airm.engine.CameraZone
import com.lvleerkat.airm.engine.HandPreference
import androidx.compose.material3.Switch
import androidx.compose.ui.Alignment
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** All settings apply live to the running engine. */
@Composable
fun SettingsScreen() {
    val ctx = LocalContext.current
    val repo = remember { SettingsRepository(ctx) }
    val scope = rememberCoroutineScope()
    val s by repo.flow.collectAsStateWithLifecycle(initialValue = AppSettings())
    fun save(t: (AppSettings) -> AppSettings) = scope.launch { repo.update(t) }
    var confirmReset by remember { mutableStateOf(false) }

    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SectionHeading("Cursor")
        Text("Camera zone", style = MaterialTheme.typography.titleSmall)
        Text("Where you hold your hand. Smaller zones need less movement.", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        CameraZone.entries.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { z ->
                    FilterChip(selected = s.zone == z, onClick = { save { it.copy(zone = z) } }, label = { Text(z.label) })
                }
            }
        }
        SettingSlider("Horizontal sensitivity", s.sensitivityX, 0.5f..2.5f, "%.1f×",
            "Higher = less left and right movement to cross the screen.", step = 0.1f) { v -> save { it.copy(sensitivityX = v) } }
        SettingSlider("Vertical sensitivity", s.sensitivityY, 0.5f..2.5f, "%.1f×",
            "Higher = less up and down movement to cross the screen.", step = 0.1f) { v -> save { it.copy(sensitivityY = v) } }
        SettingSlider("Smoothing", s.smoothing, 0.5f..1.5f, "%.2f",
            "Higher = steadier cursor but more lag.", step = 0.05f) { v -> save { it.copy(smoothing = v) } }
        HorizontalDivider()
        SectionHeading("Gestures")
        SettingSlider("Pinch closes below", s.pinchOn, 0.08f..0.7f, "%.2f",
            "Thumb–index distance ÷ hand size. Lower = must pinch tighter.", step = 0.02f) { v ->
            save { it.copy(pinchOn = v, pinchOff = maxOf(it.pinchOff, v + PINCH_GAP)) }
        }
        SettingSlider("Pinch opens above", s.pinchOff, 0.12f..0.9f, "%.2f",
            "Must be above the close value; the gap prevents flicker.", step = 0.02f) { v ->
            save { it.copy(pinchOff = maxOf(v, it.pinchOn + PINCH_GAP)) }
        }

        Text("Hand", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HandPreference.entries.forEach { h ->
                FilterChip(selected = s.hand == h, onClick = { save { it.copy(hand = h) } },
                    label = { Text(h.name.lowercase().replaceFirstChar { c -> c.uppercase() }) })
            }
        }
        SettingSlider("Scroll distance", s.scrollSpeed, 0.5f..2f, "%.1f×", "How far each pinch on a scroll arrow moves.", step = 0.1f) { v ->
            save { it.copy(scrollSpeed = v) }
        }
        SettingSlider("Auto-disarm", s.autoDisarmSec.toFloat(), 5f..120f, "%.0f s",
            "Disarms after this long without seeing a hand. Longer uses more battery.",
            step = 5f) { v -> save { it.copy(autoDisarmSec = v.roundToInt()) } }
        IdleStopSlider(s.idleStopMin) { v -> save { it.copy(idleStopMin = v) } }

        HorizontalDivider()
        SectionHeading("Appearance")
        SwitchRow("Status text", "Words on screen while AirM runs. Turn off to see only the cursor and buttons.", s.statusText) { v -> save { it.copy(statusText = v) } }
        SwitchRow("Show buttons when armed", "Show the on-screen buttons as soon as AirM is armed. Three fingers still shows or hides them.", s.buttonsOnArm) { v -> save { it.copy(buttonsOnArm = v) } }
        Text("Button side", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = s.buttonsLeft, onClick = { save { it.copy(buttonsLeft = true) } }, label = { Text("Left") })
            FilterChip(selected = !s.buttonsLeft, onClick = { save { it.copy(buttonsLeft = false) } }, label = { Text("Right") })
        }
        Text("Button style", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !s.symbolButtons, onClick = { save { it.copy(symbolButtons = false) } }, label = { Text("Circles") })
            FilterChip(selected = s.symbolButtons, onClick = { save { it.copy(symbolButtons = true) } }, label = { Text("Symbols") })
        }
        SwitchRow("Match all colours", "Use one colour for the buttons, cursor and app.", s.matchColors) { v -> save { it.copy(matchColors = v) } }
        if (s.matchColors) {
            ColorRow("Colour", s.buttonColor) { v -> save { it.copy(buttonColor = v) } }
        } else {
            ColorRow("Button colour", s.buttonColor) { v -> save { it.copy(buttonColor = v) } }
            ColorRow("Cursor colour", s.cursorColor) { v -> save { it.copy(cursorColor = v) } }
            ColorRow("App colour", s.themeColor) { v -> save { it.copy(themeColor = v) } }
        }
        SwitchRow("Hand preview", "Small live hand outline in the corner of the screen.", s.handBubble) { v -> save { it.copy(handBubble = v) } }
        HorizontalDivider()
        OutlinedButton(onClick = { confirmReset = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Reset all settings")
        }
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Reset all settings?") },
            text = { Text("Every setting goes back to its default.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    scope.launch { repo.reset() }
                }) { Text("Reset") }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SectionHeading(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
}

/** How far "opens" stays above "closes": three slider steps. */
private const val PINCH_GAP = 0.06f

@Composable
private fun SettingSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    format: String,
    help: String,
    step: Float,
    onCommit: (Float) -> Unit,
) {
    var local by remember { mutableFloatStateOf(value) }
    LaunchedEffect(value) { local = value }
    Column {
        Row {
            Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(format.format(local), style = MaterialTheme.typography.titleSmall)
        }
        // Snaps by rounding: the slider's own steps would draw dots on the track.
        Slider(value = local.coerceIn(range),
            onValueChange = { local = (it / step).roundToInt() * step }, valueRange = range,
            onValueChangeFinished = { onCommit(local) })
        Text(help, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Like [SettingSlider], but over [IDLE_STOP_CHOICES], whose last one is "Never". */
@Composable
private fun IdleStopSlider(minutes: Int, onCommit: (Int) -> Unit) {
    val saved = IDLE_STOP_CHOICES.indexOf(minutes).coerceAtLeast(0).toFloat()
    var local by remember { mutableFloatStateOf(saved) }
    LaunchedEffect(saved) { local = saved }
    val shown = IDLE_STOP_CHOICES[local.roundToInt()]
    Column {
        Row {
            Text("Turn off when idle", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(if (shown == 0) "Never" else "$shown min", style = MaterialTheme.typography.titleSmall)
        }
        Slider(value = local, onValueChange = { local = it.roundToInt().toFloat() },
            valueRange = 0f..IDLE_STOP_CHOICES.lastIndex.toFloat(), onValueChangeFinished = { onCommit(shown) })
        Text("Stops AirM after this long without seeing a hand. Never keeps the camera on and uses more battery.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SwitchRow(label: String, help: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            Text(help, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
