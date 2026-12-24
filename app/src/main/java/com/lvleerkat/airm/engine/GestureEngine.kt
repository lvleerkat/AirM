package com.lvleerkat.airm.engine

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sign

/**
 * Turns a stream of hand frames into a cursor and gesture events. Pure Kotlin, no Android,
 * single-threaded: call [process] from one thread only.
 *
 * Safety: no input event is ever emitted while disarmed, except [GestureEvent.DragEnd] and
 * [GestureEvent.PinchEnd], which release something already held, and [GestureEvent.ArmChanged].
 */
class GestureEngine(config: EngineConfig = EngineConfig()) {

    var config: EngineConfig = config.sanitized()
        set(value) {
            field = value.sanitized()
            applyFilterParams()
        }

    private val fx = OneEuroFilter()
    private val fy = OneEuroFilter()

    // Arming
    private var armed = false
    private var lastArmChangeMs = Long.MIN_VALUE / 4
    private var lastHandMs: Long? = null
    private var armHoldStartMs: Long? = null
    private var armLatched = false
    private var lastPinchMs = Long.MIN_VALUE / 4

    // Pinch / tap / long press / drag
    private var pinched = false
    private var pinchStartMs = 0L
    private var pinchX = 0.5f
    private var pinchY = 0.5f
    private var pinchBaseX = 0.5f
    private var pinchBaseY = 0.5f
    private var pinchCountsAsInput = false
    private var dragging = false
    private var longPressed = false
    private var lastTapMs = Long.MIN_VALUE / 4

    // Poses (Back/Home/Recents/on-screen buttons)
    private var holdPose: HandPose? = null
    private var poseHoldStartMs = 0L
    private var poseLatched = false
    private var poseCooldownUntil = 0L

    private var cursorX = 0.5f
    private var cursorY = 0.5f
    private val history = ArrayDeque<Sample>()

    private class Sample(val t: Long, val x: Float, val y: Float)

    init {
        applyFilterParams()
    }

    val isArmed: Boolean get() = armed

    private fun applyFilterParams() {
        for (f in listOf(fx, fy)) {
            f.minCutoff = config.minCutoff.toDouble()
            f.beta = config.beta.toDouble()
        }
    }

    /** External kill switch (notification Stop, screen off, …). */
    fun disarm(reason: String, nowMs: Long): List<GestureEvent> {
        val events = ArrayList<GestureEvent>(2)
        cancelPinch(events)
        resetPose()
        if (armed) {
            armed = false
            lastArmChangeMs = nowMs
            events += GestureEvent.ArmChanged(false, reason)
        }
        return events
    }

    fun process(frame: HandFrame?, nowMs: Long): EngineOutput {
        val events = ArrayList<GestureEvent>(2)
        val c = config
        val hand = frame?.takeIf { it.landmarks.size >= 21 && matchesPreference(it) }
            ?: return noHand(nowMs, events)
        val aspect = hand.aspect
        val lm = if (c.mirrorX) hand.landmarks.map { p -> p.copy(x = 1f - p.x) } else hand.landmarks
        if (lm.dist(Lm.WRIST, Lm.MIDDLE_MCP, aspect) < 1e-4f) return noHand(nowMs, events)

        val prevHandMs = lastHandMs
        if (prevHandMs != null && nowMs - prevHandMs >= c.handLostResetMs) resetSmoothing()
        lastHandMs = nowMs

        val size = lm.dist(Lm.WRIST, Lm.MIDDLE_MCP, aspect)
        val ratio = lm.dist(Lm.THUMB_TIP, Lm.INDEX_TIP, aspect) / size
        val pose = PoseClassifier.classify(lm, aspect)
        val anchor = lm[Lm.INDEX_MCP] // the knuckle barely moves when you pinch
        val (mx, my) = mapToScreen(anchor.x, anchor.y, c)

        val tSec = nowMs / 1000.0
        val sx = fx.filter(mx.toDouble(), tSec).toFloat()
        val sy = fy.filter(my.toDouble(), tSec).toFloat()
        history.addLast(Sample(nowMs, sx, sy))
        while (history.size > 2 && nowMs - history.first().t > 500) history.removeFirst()

        // ---- Pinch: tap, long press, drag (a curled hand can still pinch, e.g. seen end-on) ----
        val wasPinched = pinched
        when {
            !pinched && ratio < c.pinchOn && pinchConfirmed(hand.world, c) -> pinched = true
            pinched && ratio > c.pinchOff -> pinched = false
        }
        if (!wasPinched && pinched) {
            pinchStartMs = nowMs
            val p = positionAt(nowMs - c.pinchRewindMs, sx, sy)
            pinchX = p.first
            pinchY = p.second
            pinchBaseX = sx
            pinchBaseY = sy
            pinchCountsAsInput = armed && nowMs - lastArmChangeMs >= c.armGraceMs
            dragging = false
            longPressed = false
        }
        if (pinched && wasPinched && pinchCountsAsInput && armed) {
            val dx = sx - pinchBaseX
            val dy = sy - pinchBaseY
            if (!dragging && hypot(dx, dy) > c.dragStartDist) {
                dragging = true
                events += GestureEvent.DragStart(pinchX, pinchY)
            }
            if (dragging) {
                cursorX = (pinchX + dx).coerceIn(0f, 1f)
                cursorY = (pinchY + dy).coerceIn(0f, 1f)
                events += GestureEvent.DragMove(cursorX, cursorY)
            } else if (!longPressed && nowMs - pinchStartMs >= c.longPressMs) {
                longPressed = true
                events += GestureEvent.LongPress(pinchX, pinchY)
            }
        }
        if (wasPinched && !pinched) {
            val dur = nowMs - pinchStartMs
            if (dragging) {
                events += GestureEvent.DragEnd(cursorX, cursorY)
            } else if (!longPressed && armed && pinchCountsAsInput && dur >= c.tapMinMs &&
                nowMs - lastTapMs >= c.tapDebounceMs
            ) {
                events += GestureEvent.Tap(pinchX, pinchY)
                lastTapMs = nowMs
            }
            if (pinchCountsAsInput) events += GestureEvent.PinchEnd
            dragging = false
            longPressed = false
        }

        if (!pinched) {
            cursorX = sx
            cursorY = sy
        } else if (!dragging) {
            cursorX = pinchX
            cursorY = pinchY
        }

        // ---- Arm / disarm: horns held, latched until the pose changes ----
        // Not while pinching or just after: the hand changing shape must not toggle it.
        if (pinched) lastPinchMs = nowMs
        var armProgress = 0f
        if (pose == HandPose.HORNS && !pinched && nowMs - lastPinchMs >= c.armAfterPinchMs) {
            if (!armLatched) {
                val start = armHoldStartMs ?: nowMs.also { armHoldStartMs = it }
                val held = nowMs - start
                armProgress = (held.toFloat() / c.armHoldMs).coerceIn(0f, 1f)
                if (held >= c.armHoldMs) {
                    armed = !armed
                    lastArmChangeMs = nowMs
                    armLatched = true
                    armHoldStartMs = null
                    armProgress = 0f
                    resetPose()
                    events += GestureEvent.ArmChanged(armed, "horns hold")
                }
            }
        } else {
            armHoldStartMs = null
            armLatched = false
        }

        // ---- Navigation and button-toggle poses (armed, not pinching) ----
        var poseProgress = 0f
        var poseLabel: String? = null
        val action = if (armed && !pinched && nowMs - lastArmChangeMs >= c.armGraceMs) poseAction(pose) else null
        if (action != null && nowMs >= poseCooldownUntil) {
            if (holdPose != pose) {
                holdPose = pose
                poseHoldStartMs = nowMs
                poseLatched = false
            }
            if (!poseLatched) {
                val need = if (action == PoseAction.HOME) c.palmHoldMs else c.poseHoldMs
                val held = nowMs - poseHoldStartMs
                poseProgress = (held.toFloat() / need).coerceIn(0f, 1f)
                poseLabel = action.label
                if (held >= need) {
                    poseLatched = true
                    poseProgress = 0f
                    poseLabel = null
                    poseCooldownUntil = nowMs + c.poseCooldownMs
                    events += action.event
                }
            }
        } else if (holdPose != pose) {
            resetPose()
        }

        val snapshot = EngineSnapshot(
            handPresent = true,
            armed = armed,
            state = stateOf(),
            cursorX = cursorX,
            cursorY = cursorY,
            pinchRatio = ratio,
            // An unconfirmed pinch leaves the ring empty rather than looking complete.
            pinchProgress = if (!pinched && ratio < c.pinchOn) 0f else pinchProgress(ratio, c),
            pose = pose,
            armProgress = armProgress,
            handedness = hand.handedness,
            landmarks = lm,
            poseProgress = poseProgress,
            poseLabel = poseLabel,
        )
        return EngineOutput(snapshot, events)
    }

    /**
     * Second opinion before a pinch starts. Pointing at the camera can put the thumb and index
     * tips on top of each other on screen while they are apart in depth, or while the thumb is
     * tucked under the hand. Releasing a pinch does not use this.
     */
    private fun pinchConfirmed(world: List<Landmark>, c: EngineConfig): Boolean {
        if (world.size < 21) return true
        val size = world.dist3(Lm.WRIST, Lm.MIDDLE_MCP)
        if (size < 1e-4f) return true
        val tipsTouch = world.dist3(Lm.THUMB_TIP, Lm.INDEX_TIP) / size < c.pinchOn * c.pinchDepthSlack
        val thumbTucked = minOf(
            world.dist3(Lm.THUMB_TIP, Lm.MIDDLE_MCP),
            world.dist3(Lm.THUMB_TIP, Lm.RING_MCP),
        ) / size < c.thumbTuckedDist
        return tipsTouch && !thumbTucked
    }

    private fun pinchProgress(ratio: Float, c: EngineConfig): Float {
        if (pinched) return 1f
        val approachStart = c.pinchOff + (c.pinchOff - c.pinchOn)
        return ((approachStart - ratio) / (approachStart - c.pinchOn)).coerceIn(0f, 1f)
    }

    private fun noHand(nowMs: Long, events: MutableList<GestureEvent>): EngineOutput {
        cancelPinch(events)
        armHoldStartMs = null
        armLatched = false
        resetPose()
        val last = lastHandMs
        if (armed && last != null && nowMs - last >= config.autoDisarmMs) {
            armed = false
            lastArmChangeMs = nowMs
            events += GestureEvent.ArmChanged(false, "no hand for ${config.autoDisarmMs / 1000}s")
        }
        val snapshot = EngineSnapshot(
            handPresent = false,
            armed = armed,
            state = stateOf(),
            cursorX = cursorX,
            cursorY = cursorY,
        )
        return EngineOutput(snapshot, events)
    }

    private fun stateOf() = when {
        !armed -> EngineState.DISARMED
        dragging -> EngineState.DRAGGING
        pinched -> EngineState.PINCHING
        else -> EngineState.HOVER
    }

    /** Ends any pinch without a tap. A drag in progress is always ended so no finger stays down. */
    private fun cancelPinch(events: MutableList<GestureEvent>) {
        if (dragging) events += GestureEvent.DragEnd(cursorX, cursorY)
        if (pinched && pinchCountsAsInput) events += GestureEvent.PinchEnd
        pinched = false
        pinchCountsAsInput = false
        dragging = false
        longPressed = false
    }

    private fun resetPose() {
        holdPose = null
        poseLatched = false
    }

    private fun resetSmoothing() {
        fx.reset()
        fy.reset()
        history.clear()
    }

    private fun matchesPreference(f: HandFrame) = when (config.handPreference) {
        HandPreference.ANY -> true
        HandPreference.LEFT -> f.handedness != Handedness.RIGHT
        HandPreference.RIGHT -> f.handedness != Handedness.LEFT
    }

    /** Cursor position at time [t] (latest sample not after t), for pinch rewind. */
    private fun positionAt(t: Long, fallbackX: Float, fallbackY: Float): Pair<Float, Float> {
        var best: Sample? = null
        for (s in history) if (s.t <= t) best = s else break
        val b = best ?: history.firstOrNull() ?: return fallbackX to fallbackY
        return b.x to b.y
    }

    private enum class PoseAction(val label: String, val event: GestureEvent) {
        BACK("Back", GestureEvent.GlobalAction(NavAction.BACK)),
        HOME("Home", GestureEvent.GlobalAction(NavAction.HOME)),
        RECENTS("Recents", GestureEvent.GlobalAction(NavAction.RECENTS)),
        BUTTONS("Buttons", GestureEvent.ToggleControls),
    }

    private fun poseAction(p: HandPose) = when (p) {
        HandPose.TWO -> PoseAction.BACK
        HandPose.THREE -> PoseAction.BUTTONS
        HandPose.FOUR -> PoseAction.RECENTS
        HandPose.OPEN_PALM -> PoseAction.HOME
        else -> null
    }

    companion object {
        /** Maps a point in the camera image to normalized screen coordinates via the active region. */
        fun mapToScreen(x: Float, y: Float, c: EngineConfig): Pair<Float, Float> {
            val cx = (c.regionLeft + c.regionRight) / 2f
            val cy = (c.regionTop + c.regionBottom) / 2f
            val w = ((c.regionRight - c.regionLeft) / c.sensitivityX).coerceAtLeast(0.02f)
            val h = ((c.regionBottom - c.regionTop) / c.sensitivityY).coerceAtLeast(0.02f)
            val nx = ((x - cx) / w + 0.5f).coerceIn(0f, 1f)
            val ny = ((y - cy) / h + 0.5f).coerceIn(0f, 1f)
            return nx to ny
        }
    }
}
