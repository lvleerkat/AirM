package com.melhive.airm.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.melhive.airm.R

private data class Help(@DrawableRes val icon: Int, val name: String, val what: String)

private val GESTURES = listOf(
    Help(R.drawable.ic_fist, "Fist", "Arm / disarm. Nothing is clicked while disarmed (dim cursor)."),
    Help(R.drawable.ic_point, "Point and move", "Moves the cursor. The ring fills as you pinch."),
    Help(R.drawable.ic_pinch, "Quick pinch", "Tap"),
    Help(R.drawable.ic_pinch, "Pinch and hold", "Long press"),
    Help(R.drawable.ic_pinch, "Pinch and move", "Drag, scroll a page or swipe"),
    Help(R.drawable.ic_two, "Two fingers", "Back"),
    Help(R.drawable.ic_three, "Three fingers", "Home"),
    Help(R.drawable.ic_four, "Four fingers (thumb folded)", "Recents"),
    Help(R.drawable.ic_palm, "Open palm", "Toggle scroll controls. Pinch the mode button to switch between scroll and media controls"),
)

private val CONTROLS = listOf(
    Help(R.drawable.ic_up, "Pinch the up arrow", "Scroll up in scroll mode, volume up in media mode"),
    Help(R.drawable.ic_down, "Pinching the down arrow", "Scroll down in scroll mode, volume down in media mode"),
    Help(R.drawable.ic_rewind, "Pinch rewind icon", "Rewind/previous track in media mode"),
    Help(R.drawable.ic_play_pause, "Pinch play/pause icon", "Pause or play music/video"),
    Help(R.drawable.ic_fast_forward, "Pinch fast forward icon", "Fast forward/next track"),
)

@Composable
fun HowToScreen() {
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Heading("Setup")
        Text(
            "1. Prop the phone up (stand, books) with the front camera facing you.\n" +
                "2. Keep your hand 40–70 cm away, palm towards the camera, in good light.\n" +
                "3. Run Calibrate once.\n" +
                "4. Press Start, then make a fist to arm.",
        )
        HorizontalDivider()
        Heading("Gestures")
        GESTURES.forEach { Item(it) }
        HorizontalDivider()
        Heading("Scroll or media control mode")
        CONTROLS.forEach { Item(it) }
        Text(
            "Not all media apps are supported.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        HorizontalDivider()
        Heading("Stopping")
        Text(
            "• Make a fist to disarm.\n" +
                "• The notification's Stop button turns the camera off.\n" +
                "• AirM disarms by itself after 10 s without seeing a hand, and when the screen turns off.\n" +
                "• Quick Settings tile: add \"AirM\" to your quick settings to turn it on/off from anywhere.",
        )
    }
}

@Composable
private fun Heading(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
}

@Composable
private fun Item(help: Help) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Image(painterResource(help.icon), contentDescription = null, modifier = Modifier.size(32.dp))
        Column {
            Text(help.name, style = MaterialTheme.typography.titleSmall)
            Text(help.what, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
