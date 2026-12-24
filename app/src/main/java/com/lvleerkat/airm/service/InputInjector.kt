package com.lvleerkat.airm.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.PointF
import kotlin.math.abs

/**
 * Real touch input via dispatchGesture. Coordinates are screen pixels. Main thread only.
 *
 * Holds and drags use continued strokes: one finger stays down while short segments are
 * chained, each dispatched when the previous completes. It stays down until told to lift.
 */
class InputInjector(private val service: AccessibilityService) {

    fun tap(x: Float, y: Float) = dispatch(stroke(point(x, y), 0, TAP_MS))

    fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long) {
        val p = Path().apply { moveTo(x1, y1); lineTo(x2, y2) }
        dispatch(stroke(p, 0, durationMs))
    }

    /** Two fingers on a vertical line through ([x], [y]), their spacing going from [fromGap] to [toGap]. */
    fun pinchZoom(x: Float, y: Float, fromGap: Float, toGap: Float) {
        if (isDragging) resetDrag()
        val gesture = GestureDescription.Builder()
        for (side in floatArrayOf(-0.5f, 0.5f)) {
            val p = Path().apply { moveTo(x, y + side * fromGap); lineTo(x, y + side * toGap) }
            gesture.addStroke(stroke(p, 0, ZOOM_MS))
        }
        service.dispatchGesture(gesture.build(), null, null)
    }

    // ---- Drag ----
    private var dragStroke: GestureDescription.StrokeDescription? = null
    private val dragLast = PointF()
    private var dragPending: PointF? = null
    private var dragEndPending = false
    private var inFlight = false
    val isDragging: Boolean get() = dragStroke != null

    fun dragStart(x: Float, y: Float) {
        resetDrag()
        dragLast.set(x + 1f, y)
        val p = Path().apply { moveTo(x, y); lineTo(x + 1f, y) }
        val s = GestureDescription.StrokeDescription(p, 0, SEGMENT_MS, true)
        dragStroke = s
        sendSegment(s)
    }

    fun dragMove(x: Float, y: Float) {
        if (dragStroke == null) return
        dragPending = PointF(x, y)
        pump()
    }

    fun dragEnd(x: Float, y: Float) {
        if (dragStroke == null) return
        dragPending = PointF(x, y)
        release()
    }

    /** Lifts the held finger, if there is one. */
    fun release() {
        if (dragStroke == null) return
        dragEndPending = true
        pump()
    }

    private fun pump() {
        val prev = dragStroke ?: return
        if (inFlight) return
        // With nothing new to send, no segment goes out and the finger simply stays down.
        val target = dragPending ?: if (dragEndPending) PointF(dragLast.x, dragLast.y) else return
        dragPending = null
        val still = abs(target.x - dragLast.x) < MIN_MOVE_PX && abs(target.y - dragLast.y) < MIN_MOVE_PX
        // A resting hand creeps by fractions of a pixel; strokes that short can break the drag.
        if (still && !dragEndPending) return
        // The last segment still needs a length.
        val tx = if (still) dragLast.x + 1f else target.x
        val ty = if (still) dragLast.y else target.y
        val path = Path().apply { moveTo(dragLast.x, dragLast.y); lineTo(tx, ty) }
        val last = dragEndPending
        val next = try {
            prev.continueStroke(path, 0, SEGMENT_MS, !last)
        } catch (_: Exception) {
            resetDrag()
            return
        }
        dragLast.set(tx, ty)
        if (last) {
            dragStroke = null
            dragEndPending = false
        } else {
            dragStroke = next
        }
        sendSegment(next)
    }

    private fun sendSegment(s: GestureDescription.StrokeDescription) {
        inFlight = true
        val ok = service.dispatchGesture(
            GestureDescription.Builder().addStroke(s).build(),
            object : AccessibilityService.GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    inFlight = false
                    pump()
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    inFlight = false
                    resetDrag()
                }
            },
            null,
        )
        if (!ok) {
            inFlight = false
            resetDrag()
        }
    }

    private fun resetDrag() {
        dragStroke = null
        dragPending = null
        dragEndPending = false
    }

    // ---- helpers ----
    private fun point(x: Float, y: Float) = Path().apply { moveTo(x, y) }

    private fun stroke(p: Path, start: Long, duration: Long) = GestureDescription.StrokeDescription(p, start, duration)

    private fun dispatch(s: GestureDescription.StrokeDescription): Boolean {
        if (isDragging) resetDrag() // a new gesture cancels any drag
        return service.dispatchGesture(GestureDescription.Builder().addStroke(s).build(), null, null)
    }

    companion object {
        private const val TAP_MS = 50L
        private const val ZOOM_MS = 300L
        private const val SEGMENT_MS = 24L
        private const val MIN_MOVE_PX = 2f
    }
}
