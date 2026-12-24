package com.lvleerkat.airm.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.lvleerkat.airm.engine.CameraZone
import com.lvleerkat.airm.engine.EngineConfig
import com.lvleerkat.airm.engine.HandPreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.math.pow

/** Choices for [AppSettings.idleStopMin], in slider order; 0 = never. */
val IDLE_STOP_CHOICES = listOf(15, 30, 45, 60, 0)

/** What the side buttons do. The mode button cycles in this order. */
enum class ControlMode {
    SCROLL, MEDIA, ZOOM;

    fun next() = entries[(ordinal + 1) % entries.size]
}

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** Fire engine red, the same as R.color.airm_accent. */
const val DEFAULT_BUTTON_COLOR: Int = 0xFFCE2029.toInt()

data class AppSettings(
    val zone: CameraZone = CameraZone.FULL,
    val sensitivityX: Float = 1.5f,
    val sensitivityY: Float = 1.5f,
    /** 0.5 = light smoothing (fast, jittery), 1.5 = heavy smoothing (steady, laggy). */
    val smoothing: Float = 1f,
    val pinchOn: Float = 0.30f,
    val pinchOff: Float = 0.40f,
    val hand: HandPreference = HandPreference.ANY,
    /** Remembered between uses. */
    val mode: ControlMode = ControlMode.SCROLL,
    /** Small live hand skeleton in the screen corner while running. */
    val handBubble: Boolean = false,
    /** Side of the screen for the up / mode / down buttons. */
    val buttonsLeft: Boolean = false,
    /** Draw the buttons as bare symbols, without the dark circle and ring. */
    val symbolButtons: Boolean = false,
    /** Bring the buttons up as soon as AirM is armed. */
    val buttonsOnArm: Boolean = false,
    /** ARGB colours. With [matchColors] on, [buttonColor] is used for everything. */
    val buttonColor: Int = DEFAULT_BUTTON_COLOR,
    val cursorColor: Int = DEFAULT_BUTTON_COLOR,
    val themeColor: Int = DEFAULT_BUTTON_COLOR,
    val matchColors: Boolean = false,
    /** Words drawn over other apps: the status at the top and the labels by the cursor. */
    val statusText: Boolean = true,
    /** How far each pinch on a scroll arrow moves. */
    val scrollSpeed: Float = 1f,
    /** Seconds without seeing a hand before AirM disarms itself. */
    val autoDisarmSec: Int = 10,
    /** Minutes without seeing a hand before AirM turns itself off; 0 = never. */
    val idleStopMin: Int = 15,
) {
    val shownCursorColor: Int get() = if (matchColors) buttonColor else cursorColor
    val shownThemeColor: Int get() = if (matchColors) buttonColor else themeColor

    fun toEngineConfig() = EngineConfig(
        regionLeft = zone.x(BOX_MIN),
        regionTop = zone.y(BOX_MIN),
        regionRight = zone.x(BOX_MAX),
        regionBottom = zone.y(BOX_MAX),
        sensitivityX = sensitivityX,
        sensitivityY = sensitivityY,
        // Log scale: 0.5 → ~0.95 Hz, 1 → 0.3 Hz, 1.5 → ~0.095 Hz.
        minCutoff = (3.0 * 0.1.pow(smoothing.toDouble())).toFloat(),
        beta = 4f,
        pinchOn = pinchOn,
        pinchOff = pinchOff,
        handPreference = hand,
        autoDisarmMs = autoDisarmSec * 1000L,
    )
}

/** The movement box within a zone at 1.0× sensitivity: the middle 30%. */
private const val BOX_MIN = 0.35f
private const val BOX_MAX = 0.65f

class SettingsRepository(context: Context) {
    private val store = context.applicationContext.settingsStore

    private object K {
        val zone = stringPreferencesKey("zone")
        val sensitivityX = floatPreferencesKey("sensitivity_x")
        val sensitivityY = floatPreferencesKey("sensitivity_y")
        val smoothing = floatPreferencesKey("smoothing")
        val pinchOn = floatPreferencesKey("pinch_on")
        val pinchOff = floatPreferencesKey("pinch_off")
        val hand = stringPreferencesKey("hand")
        val mode = stringPreferencesKey("control_mode")
        val handBubble = booleanPreferencesKey("hand_bubble")
        val buttonsLeft = booleanPreferencesKey("buttons_left")
        val symbolButtons = booleanPreferencesKey("symbol_buttons")
        val buttonsOnArm = booleanPreferencesKey("buttons_on_arm")
        val buttonColor = intPreferencesKey("button_color")
        val cursorColor = intPreferencesKey("cursor_color")
        val themeColor = intPreferencesKey("theme_color")
        val matchColors = booleanPreferencesKey("match_colors")
        val statusText = booleanPreferencesKey("status_text")
        val scrollSpeed = floatPreferencesKey("scroll_speed")
        val autoDisarmSec = intPreferencesKey("auto_disarm_sec")
        val idleStopMin = intPreferencesKey("idle_stop_min")
    }

    private fun read(p: Preferences): AppSettings {
        val d = AppSettings()
        return AppSettings(
            zone = p[K.zone]?.let { runCatching { CameraZone.valueOf(it) }.getOrNull() } ?: d.zone,
            sensitivityX = p[K.sensitivityX] ?: d.sensitivityX,
            sensitivityY = p[K.sensitivityY] ?: d.sensitivityY,
            smoothing = (p[K.smoothing] ?: d.smoothing).coerceIn(0.5f, 1.5f),
            pinchOn = p[K.pinchOn] ?: d.pinchOn,
            pinchOff = p[K.pinchOff] ?: d.pinchOff,
            hand = p[K.hand]?.let { runCatching { HandPreference.valueOf(it) }.getOrNull() } ?: d.hand,
            mode = p[K.mode]?.let { runCatching { ControlMode.valueOf(it) }.getOrNull() } ?: d.mode,
            handBubble = p[K.handBubble] ?: d.handBubble,
            buttonsLeft = p[K.buttonsLeft] ?: d.buttonsLeft,
            symbolButtons = p[K.symbolButtons] ?: d.symbolButtons,
            buttonsOnArm = p[K.buttonsOnArm] ?: d.buttonsOnArm,
            buttonColor = p[K.buttonColor] ?: d.buttonColor,
            cursorColor = p[K.cursorColor] ?: d.cursorColor,
            themeColor = p[K.themeColor] ?: d.themeColor,
            matchColors = p[K.matchColors] ?: d.matchColors,
            statusText = p[K.statusText] ?: d.statusText,
            scrollSpeed = p[K.scrollSpeed] ?: d.scrollSpeed,
            idleStopMin = p[K.idleStopMin]?.takeIf { it in IDLE_STOP_CHOICES } ?: d.idleStopMin,
            autoDisarmSec = (p[K.autoDisarmSec] ?: d.autoDisarmSec).coerceIn(5, 120),
        )
    }

    val flow: Flow<AppSettings> = store.data.map { read(it) }

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        store.edit { p ->
            val n = transform(read(p))
            p[K.zone] = n.zone.name
            p[K.sensitivityX] = n.sensitivityX
            p[K.sensitivityY] = n.sensitivityY
            p[K.smoothing] = n.smoothing
            p[K.pinchOn] = n.pinchOn
            p[K.pinchOff] = n.pinchOff
            p[K.hand] = n.hand.name
            p[K.mode] = n.mode.name
            p[K.handBubble] = n.handBubble
            p[K.buttonsLeft] = n.buttonsLeft
            p[K.symbolButtons] = n.symbolButtons
            p[K.buttonsOnArm] = n.buttonsOnArm
            p[K.buttonColor] = n.buttonColor
            p[K.cursorColor] = n.cursorColor
            p[K.themeColor] = n.themeColor
            p[K.matchColors] = n.matchColors
            p[K.statusText] = n.statusText
            p[K.scrollSpeed] = n.scrollSpeed
            p[K.autoDisarmSec] = n.autoDisarmSec
            p[K.idleStopMin] = n.idleStopMin
        }
    }

    suspend fun reset() {
        store.edit { it.clear() }
    }
}
