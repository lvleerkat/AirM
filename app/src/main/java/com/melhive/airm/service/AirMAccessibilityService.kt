package com.melhive.airm.service

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.Build
import android.util.DisplayMetrics
import android.view.Display
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import com.melhive.airm.bus.GestureBus
import com.melhive.airm.data.AppSettings
import com.melhive.airm.data.SettingsRepository
import com.melhive.airm.engine.EngineSnapshot
import com.melhive.airm.engine.GestureEvent
import com.melhive.airm.engine.HandPose
import com.melhive.airm.engine.NavAction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Draws the cursor and on-screen buttons, and turns engine events into real input:
 * dispatchGesture (tap, long press, drag, scroll), performGlobalAction (Back/Home/Recents)
 * and media/volume control. It does not read the content of other apps.
 */
class AirMAccessibilityService : AccessibilityService() {

    private var scope: CoroutineScope? = null
    private var wm: WindowManager? = null
    private var overlay: CursorOverlayView? = null
    private var params: WindowManager.LayoutParams? = null
    private var keepScreenOn = false
    private val metrics = DisplayMetrics()

    private lateinit var injector: InputInjector
    private lateinit var media: MediaControls
    private lateinit var repo: SettingsRepository
    private var settings = AppSettings()

    private var sideBar: ControlBar? = null
    private var mediaBar: ControlBar? = null
    private var controlsShown = false
    private var mediaMode = false

    /** Set while a pinch that started on a button has moved: it is not passed to the app below. */
    private var dragFrom: Control? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        GestureBus.accessibilityConnected.value = true
        val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        wm = windowManager
        injector = InputInjector(this)
        media = MediaControls(this)
        repo = SettingsRepository(this)
        addOverlay()

        sideBar = ControlBar(
            this, windowManager, listOf(Control.UP, Control.MODE, Control.DOWN),
            vertical = true, gravity = Gravity.END or Gravity.CENTER_VERTICAL, yOffsetDp = 0, onFingerTap = ::activate,
        )
        mediaBar = ControlBar(
            this, windowManager, listOf(Control.REWIND, Control.PLAY_PAUSE, Control.FORWARD),
            vertical = false, gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL, yOffsetDp = 64, onFingerTap = ::activate,
        )

        val s = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope = s
        s.launch {
            repo.flow.collect {
                settings = it
                applyMediaMode(it.mediaMode)
            }
        }
        s.launch {
            combine(GestureBus.snapshot, GestureBus.engineRunning) { snap, running -> snap to running }
                .collect { (snap, running) -> render(snap, running) }
        }
        s.launch { GestureBus.events.collect(::handle) }
        s.launch {
            combine(GestureBus.engineRunning, GestureBus.snapshot.map { it.armed }) { r, a -> r && a }
                .distinctUntilChanged()
                .collect { active -> if (!active) hideControls() }
        }
    }

    // ---------------------------------------------------------------- overlay

    private fun addOverlay() {
        val view = CursorOverlayView(this)
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            title = "AirM cursor"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        try {
            wm?.addView(view, p)
            overlay = view
            params = p
        } catch (e: Exception) {
            Toast.makeText(this, "AirM could not draw the cursor", Toast.LENGTH_LONG).show()
        }
    }

    /** Buttons are added after the cursor; re-add the cursor so it stays on top. */
    private fun bringCursorToFront() {
        val v = overlay ?: return
        val p = params ?: return
        runCatching {
            wm?.removeViewImmediate(v)
            wm?.addView(v, p)
        }
    }

    private var sizeW = 0f
    private var sizeH = 0f

    /** Cached: re-read only when the display changes (rotation, fold), not on every frame. */
    private fun screenSize(): Pair<Float, Float> {
        if (sizeW == 0f) refreshScreenSize()
        return sizeW to sizeH
    }

    private fun refreshScreenSize() {
        val display = getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        @Suppress("DEPRECATION")
        display?.getRealMetrics(metrics)
        sizeW = metrics.widthPixels.toFloat()
        sizeH = metrics.heightPixels.toFloat()
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        sizeW = 0f // re-read on next use
    }

    private fun render(snap: EngineSnapshot, running: Boolean) {
        val view = overlay ?: return
        val (w, h) = screenSize()
        val x = snap.cursorX * w
        val y = snap.cursorY * h
        val tips = if (settings.fingertipDots && snap.fingertips.size == 5) {
            FloatArray(10) { i -> if (i % 2 == 0) snap.fingertips[i / 2].x * w else snap.fingertips[i / 2].y * h }
        } else FloatArray(0)

        sideBar?.hover(x, y)
        mediaBar?.hover(x, y)
        view.update(snap, x, y, tips, running, settings.handBubble)
        setKeepScreenOn(running && snap.armed)
    }

    /** While armed, keep the screen awake: you are not touching it, so it would time out. */
    private fun setKeepScreenOn(on: Boolean) {
        if (on == keepScreenOn) return
        val p = params ?: return
        val view = overlay ?: return
        keepScreenOn = on
        p.flags = if (on) p.flags or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        else p.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON.inv()
        runCatching { wm?.updateViewLayout(view, p) }
    }

    // ---------------------------------------------------------------- events

    private fun handle(event: GestureEvent) {
        val (w, h) = screenSize()
        when (event) {
            is GestureEvent.ArmChanged -> return
            // Always allowed: these release something that is already held.
            is GestureEvent.PinchEnd -> {
                media.stopSeek()
                return
            }
            is GestureEvent.DragEnd -> {
                val from = dragFrom
                if (from == null) {
                    injector.dragEnd(event.x * w, event.y * h)
                } else {
                    dragFrom = null
                    // A slightly shaky pinch still counts if it ends on the same button.
                    val snap = GestureBus.snapshot.value
                    if (snap.armed && snap.handPresent && snap.pose != HandPose.FIST &&
                        controlAt(event.x * w, event.y * h) == from
                    ) {
                        activate(from)
                    }
                }
                return
            }
            else -> Unit
        }
        // Safety: never inject input unless the engine is running, armed and not suppressed.
        if (!GestureBus.engineRunning.value || !GestureBus.snapshot.value.armed || GestureBus.inputSuppressed.value) return
        when (event) {
            is GestureEvent.Tap -> {
                val x = event.x * w
                val y = event.y * h
                val control = controlAt(x, y)
                if (control != null) activate(control) else injector.tap(x, y)
            }
            is GestureEvent.LongPress -> {
                val x = event.x * w
                val y = event.y * h
                when (val control = controlAt(x, y)) {
                    null -> injector.longPress(x, y)
                    Control.REWIND -> media.startSeek(forward = false)
                    Control.FORWARD -> media.startSeek(forward = true)
                    else -> activate(control) // once: holding never repeats
                }
            }
            is GestureEvent.DragStart -> {
                val x = event.x * w
                val y = event.y * h
                dragFrom = controlAt(x, y)
                if (dragFrom == null) injector.dragStart(x, y)
            }
            is GestureEvent.DragMove -> if (dragFrom == null) injector.dragMove(event.x * w, event.y * h)
            is GestureEvent.GlobalAction -> handleGlobal(event.action)
            GestureEvent.ToggleControls -> toggleControls()
            else -> Unit
        }
    }

    private fun handleGlobal(action: NavAction) {
        performGlobalAction(
            when (action) {
                NavAction.BACK -> GLOBAL_ACTION_BACK
                NavAction.HOME -> GLOBAL_ACTION_HOME
                NavAction.RECENTS -> GLOBAL_ACTION_RECENTS
            }
        )
    }

    // ---------------------------------------------------------------- on-screen buttons

    private fun controlAt(x: Float, y: Float): Control? = sideBar?.controlAt(x, y) ?: mediaBar?.controlAt(x, y)

    private fun activate(control: Control) {
        when (control) {
            Control.MODE -> {
                applyMediaMode(!mediaMode)
                val media = mediaMode
                scope?.launch { repo.update { it.copy(mediaMode = media) } }
            }
            Control.UP -> if (mediaMode) media.volumeUp() else scroll(up = true)
            Control.DOWN -> if (mediaMode) media.volumeDown() else scroll(up = false)
            Control.REWIND -> media.previousTrack()
            Control.PLAY_PAUSE -> media.playPause()
            Control.FORWARD -> media.nextTrack()
        }
    }

    /** Scrolling up reveals content above, so the injected finger moves down (and vice versa). */
    private fun scroll(up: Boolean) {
        val (w, h) = screenSize()
        val x = w / 2f
        val dist = (h * 0.3f * settings.scrollSpeed).coerceAtMost(h * 0.5f)
        if (up) injector.swipe(x, h * 0.3f, x, h * 0.3f + dist, 260)
        else injector.swipe(x, h * 0.7f, x, h * 0.7f - dist, 260)
    }

    private fun toggleControls() {
        if (controlsShown) {
            hideControls()
            return
        }
        controlsShown = true
        sideBar?.show()
        if (mediaMode) mediaBar?.show()
        bringCursorToFront()
    }

    private fun applyMediaMode(media: Boolean) {
        if (media == mediaMode) return
        mediaMode = media
        sideBar?.setMediaMode(media)
        if (!media) {
            this.media.stopSeek()
            mediaBar?.hide()
        } else if (controlsShown) {
            mediaBar?.show()
            bringCursorToFront()
        }
    }

    private fun hideControls() {
        controlsShown = false
        dragFrom = null
        if (::media.isInitialized) media.stopSeek()
        sideBar?.hide()
        mediaBar?.hide()
    }

    // ---------------------------------------------------------------- service callbacks

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        GestureBus.accessibilityConnected.value = false
        scope?.cancel()
        scope = null
        hideControls()
        overlay?.let { runCatching { wm?.removeView(it) } }
        overlay = null
        super.onDestroy()
    }
}
