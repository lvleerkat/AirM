package com.lvleerkat.airm.ui

import android.graphics.Color.colorToHSV
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.lvleerkat.airm.data.DEFAULT_BUTTON_COLOR

/** Settings row showing a colour, with a small pop-up to change it. */
@Composable
fun ColorRow(label: String, color: Int, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Swatch(color)
        TextButton(onClick = { open = true }) { Text("Change") }
    }
    if (open) ColorDialog(label, color, onDismiss = { open = false }) { open = false; onPick(it) }
}

@Composable
private fun Swatch(color: Int) {
    Box(Modifier.size(32.dp).background(Color(0xFF0E1116), CircleShape).border(4.dp, Color(color), CircleShape))
}

/**
 * Two sliders: hue, and shade (-1 white, 0 pure colour, 1 dark). Dark stops at 45% brightness
 * so the buttons stay visible on their near-black background.
 */
@Composable
private fun ColorDialog(title: String, initial: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val hsv = remember { FloatArray(3).also { colorToHSV(initial, it) } }
    var color by remember { mutableStateOf(initial) }
    var hue by remember { mutableStateOf(hsv[0]) }
    var shade by remember { mutableStateOf(if (hsv[2] < 0.999f) (1f - hsv[2]) / 0.55f else hsv[1] - 1f) }

    fun update() {
        color = android.graphics.Color.HSVToColor(
            floatArrayOf(hue, 1f + shade.coerceAtMost(0f), 1f - 0.55f * shade.coerceAtLeast(0f)),
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Swatch(color)
                Text("Colour")
                Box(
                    Modifier.fillMaxWidth().height(12.dp)
                        .background(Brush.horizontalGradient(List(7) { Color.hsv(it * 60f, 1f, 1f) })),
                )
                Slider(value = hue, onValueChange = { hue = it; update() }, valueRange = 0f..360f)
                Text("Shade (light to dark)")
                Slider(value = shade.coerceIn(-1f, 1f), onValueChange = { shade = it; update() }, valueRange = -1f..1f)
                OutlinedButton(onClick = {
                    FloatArray(3).also { colorToHSV(DEFAULT_BUTTON_COLOR, it) }.let {
                        hue = it[0]
                        shade = (1f - it[2]) / 0.55f
                    }
                    color = DEFAULT_BUTTON_COLOR
                }) { Text("Default red") }
            }
        },
        confirmButton = { TextButton(onClick = { onPick(color) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
