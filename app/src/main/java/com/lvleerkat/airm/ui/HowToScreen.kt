package com.lvleerkat.airm.ui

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
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lvleerkat.airm.R

private data class Help(@DrawableRes val icon: Int, val name: String, val what: String)

private val GESTURES = listOf(
    Help(R.drawable.ic_horns, "Horns (hold 1 second)", "Arm / disarm: index and little finger up, middle and ring fingers down. Nothing is clicked while disarmed."),
    Help(R.drawable.ic_point, "Point and move", "Moves the cursor. The ring fills as you pinch."),
    Help(R.drawable.ic_pinch, "Quick pinch", "Tap"),
    Help(R.drawable.ic_pinch, "Pinch and hold", "Long press"),
    Help(R.drawable.ic_pinch, "Pinch and move", "Drag, scroll a page or swipe"),
    Help(R.drawable.ic_two, "Two fingers", "Back"),
    Help(R.drawable.ic_three, "Three fingers", "Show or hide the on-screen buttons. Pinch the mode button to cycle through scroll, media and zoom"),
    Help(R.drawable.ic_four, "Four fingers (thumb folded)", "Recents"),
    Help(R.drawable.ic_palm, "Open palm (hold 1 second)", "Home"),
)

private val SCROLL_CONTROLS = listOf(
    Help(R.drawable.ic_up, "Pinch the up arrow", "Scroll up"),
    Help(R.drawable.ic_down, "Pinch the down arrow", "Scroll down"),
)

private val MEDIA_CONTROLS = listOf(
    Help(R.drawable.ic_plus, "Pinch the plus", "Volume up"),
    Help(R.drawable.ic_minus, "Pinch the minus", "Volume down"),
    Help(R.drawable.ic_rewind, "Pinch the rewind icon", "Rewind / previous track"),
    Help(R.drawable.ic_play_pause, "Pinch the play/pause icon", "Pause or play music/video"),
    Help(R.drawable.ic_fast_forward, "Pinch the fast forward icon", "Fast forward / next track"),
)

private val ZOOM_CONTROLS = listOf(
    Help(R.drawable.ic_zoom_in, "Pinch the magnifier with a plus", "Zoom in at the centre of the screen"),
    Help(R.drawable.ic_zoom_out, "Pinch the magnifier with a minus", "Zoom out at the centre of the screen"),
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
                "3. Press Start, then hold up horns to arm.",
        )
        HorizontalDivider()
        Heading("Gestures")
        GESTURES.forEach { Item(it) }
        Text(
            "Angle your hand slightly to the side if you get accidental taps.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        HorizontalDivider()
        Heading("Scroll mode")
        SCROLL_CONTROLS.forEach { Item(it) }
        HorizontalDivider()
        Heading("Media mode")
        MEDIA_CONTROLS.forEach { Item(it) }
        Text(
            "Not all media apps are supported.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        HorizontalDivider()
        Heading("Zoom mode")
        ZOOM_CONTROLS.forEach { Item(it) }
        HorizontalDivider()
        Heading("Make it comfortable (Settings)")
        Text(
            "• Camera zone: Full uses the middle of the camera view. The Bottom zones let you keep your hand lower; " +
                "Bottom left and Bottom right also shift it to that side. Smaller zones need less movement.\n" +
                "• Sensitivity: separate sliders for left/right and up/down. Higher means less hand movement.\n" +
                "• Smoothing: higher is steadier, lower is quicker.\n" +
                "• Buttons can sit on the left or right, and you can change the colours.\n" +
                "• Turn off Status text to see only the cursor and buttons.",
        )
        HorizontalDivider()
        Heading("Stopping")
        Text(
            "• Hold up horns to disarm.\n" +
                "• The notification's Stop button turns the camera off.\n" +
                "• AirM disarms by itself when it has not seen a hand for a while (10 s unless you change Auto-disarm in Settings), and when the screen turns off.\n" +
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
        Image(painterResource(help.icon), contentDescription = null, modifier = Modifier.size(32.dp),
            colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.primary))
        Column {
            Text(help.name, style = MaterialTheme.typography.titleSmall)
            Text(help.what, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
