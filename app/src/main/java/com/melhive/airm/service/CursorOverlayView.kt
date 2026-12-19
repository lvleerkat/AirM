package com.melhive.airm.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import androidx.core.content.ContextCompat
import com.melhive.airm.R
import com.melhive.airm.engine.EngineSnapshot
import com.melhive.airm.engine.EngineState

/**
 * Full-screen, non-touchable view that draws the air cursor and its feedback:
 *  - disarmed: white ring with a dark halo (+ white arc while a fist hold is in progress)
 *  - status message at the top and a small live hand outline in the corner
 *  - armed: red ring that fills as your fingers approach a pinch; solid while pinching
 *  - fingertip ghost dots and pose progress with a label
 */
private val BONES = listOf(
    0 to 1, 1 to 2, 2 to 3, 3 to 4, 0 to 5, 5 to 6, 6 to 7, 7 to 8, 5 to 9, 9 to 10, 10 to 11, 11 to 12,
    9 to 13, 13 to 14, 14 to 15, 15 to 16, 13 to 17, 0 to 17, 17 to 18, 18 to 19, 19 to 20,
)

@SuppressLint("ViewConstructor")
class CursorOverlayView(context: Context) : View(context) {
    private val d = resources.displayMetrics.density
    private var snap = EngineSnapshot()
    private var xPx = 0f
    private var yPx = 0f
    private var tips: FloatArray = FloatArray(0)
    private var shown = false
    private var showBubble = true
    private val loc = IntArray(2)
    private val arc = RectF()
    private val tmp = RectF()

    private val accent = ContextCompat.getColor(context, R.color.airm_accent)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3 * d; color = accent }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = accent }
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 1.5f * d; color = Color.argb(150, 0, 0, 0)
    }
    private val tipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(150, 255, 255, 255) }
    private val progress = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 4 * d; color = Color.WHITE; strokeCap = Paint.Cap.ROUND
    }
    private val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 11 * d; textAlign = Paint.Align.CENTER }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textSize = 14 * d; textAlign = Paint.Align.CENTER; isFakeBoldText = true
    }
    private val labelBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(200, 0, 0, 0) }
    private val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3 * d; color = Color.WHITE }
    private val whiteFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val dark = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 6 * d; color = Color.argb(170, 0, 0, 0) }
    private val pillBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(215, 15, 18, 24) }
    private val pillText = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 14 * d; textAlign = Paint.Align.CENTER }
    private val bubbleBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(170, 0, 0, 0) }
    private val bubbleBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2 * d }
    private val bone = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent; strokeWidth = 2 * d; strokeCap = Paint.Cap.ROUND }
    private val amber = Color.rgb(0xFF, 0xC8, 0x57)
    private val green = Color.rgb(0x3F, 0xB9, 0x50)
    private val red = Color.rgb(0xF8, 0x51, 0x49)

    /** [tipsPx] = x0,y0,x1,y1,… in screen pixels. */
    fun update(
        snapshot: EngineSnapshot,
        x: Float,
        y: Float,
        tipsPx: FloatArray,
        visible: Boolean,
        bubble: Boolean,
    ) {
        showBubble = bubble
        snap = snapshot
        xPx = x
        yPx = y
        tips = tipsPx
        shown = visible
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        if (!shown) return
        getLocationOnScreen(loc)
        val ox = -loc[0].toFloat()
        val oy = -loc[1].toFloat()
        val x = xPx + ox
        val y = yPx + oy
        drawCursor(canvas, x, y, ox, oy)
        val r = 14 * d
        if (snap.armProgress > 0f) drawArc(canvas, x, y, r + 8 * d, snap.armProgress, progress)
        if (snap.poseProgress > 0f) {
            drawArc(canvas, x, y, r + 8 * d, snap.poseProgress, progress)
            snap.poseLabel?.let { drawLabel(canvas, it, x, y - r - 22 * d) }
        }
        if (!snap.armed && snap.armProgress > 0f) drawLabel(canvas, "Arm", x, y - r - 22 * d)
        drawStatusPill(canvas)
        if (showBubble) drawHandBubble(canvas)
    }

    /** Always-visible status at the top, so you know what AirM is waiting for. */
    private fun drawStatusPill(canvas: Canvas) {
        val text = when {
            !snap.handPresent -> "Show your hand to the camera"
            !snap.armed -> "Hand seen · make a fist to arm"
            else -> "Armed"
        }
        val armed = snap.handPresent && snap.armed
        val cx = width / 2f
        val cy = 64 * d
        val dot = if (armed) 7 * d else 0f // room for the red "armed" dot
        val w = pillText.measureText(text) / 2 + 14 * d + dot
        tmp.set(cx - w, cy - 18 * d, cx + w, cy + 10 * d)
        canvas.drawRoundRect(tmp, 14 * d, 14 * d, pillBg)
        if (armed) {
            fill.alpha = 255
            canvas.drawCircle(tmp.left + 14 * d, cy - 4 * d, 4 * d, fill)
        }
        canvas.drawText(text, cx + dot, cy, pillText)
    }

    /** Small live hand skeleton in the corner (no camera image), green when a hand is tracked. */
    private fun drawHandBubble(canvas: Canvas) {
        val bw = 66 * d
        val bh = 88 * d
        val left = width - bw - 12 * d
        val top = 88 * d
        tmp.set(left, top, left + bw, top + bh)
        canvas.drawRoundRect(tmp, 12 * d, 12 * d, bubbleBg)
        bubbleBorder.color = if (snap.handPresent) green else red
        canvas.drawRoundRect(tmp, 12 * d, 12 * d, bubbleBorder)
        val lm = snap.landmarks
        if (snap.handPresent && lm.size >= 21) {
            for ((a, b) in BONES) {
                canvas.drawLine(left + lm[a].x * bw, top + lm[a].y * bh, left + lm[b].x * bw, top + lm[b].y * bh, bone)
            }
            for (p in lm) canvas.drawCircle(left + p.x * bw, top + p.y * bh, 1.8f * d, whiteFill)
        } else {
            canvas.drawText("no hand", left + bw / 2, top + bh / 2 + 5 * d, small)
        }
    }

    private fun drawCursor(canvas: Canvas, x: Float, y: Float, ox: Float, oy: Float) {
        val r = 14 * d
        val alphaScale = if (snap.handPresent) 1f else 0.55f

        if (snap.handPresent && tips.size == 10) {
            tipPaint.alpha = if (snap.armed) 150 else 80
            for (i in 0 until 5) {
                if (i == 1) continue // the index dot is the cursor itself
                canvas.drawCircle(tips[i * 2] + ox, tips[i * 2 + 1] + oy, 4.5f * d, tipPaint)
            }
        }

        when {
            !snap.armed -> {
                // Clearly visible even while disarmed: white ring with a dark halo.
                val a = if (snap.handPresent) 255 else 140
                dark.alpha = (170 * a) / 255
                white.alpha = a
                whiteFill.alpha = a
                canvas.drawCircle(x, y, r * 0.8f, dark)
                canvas.drawCircle(x, y, r * 0.8f, white)
                canvas.drawCircle(x, y, 3 * d, whiteFill)
                whiteFill.alpha = 255
            }
            snap.state == EngineState.PINCHING || snap.state == EngineState.DRAGGING -> {
                fill.alpha = 255
                canvas.drawCircle(x, y, r * 0.8f, fill)
                canvas.drawCircle(x, y, r * 0.8f, outline)
            }
            else -> {
                ring.alpha = (255 * alphaScale).toInt()
                canvas.drawCircle(x, y, r + ring.strokeWidth / 2, outline)
                canvas.drawCircle(x, y, r, ring)
                if (snap.pinchProgress > 0f) {
                    fill.alpha = (200 * alphaScale).toInt()
                    canvas.drawCircle(x, y, r * 0.8f * snap.pinchProgress, fill)
                }
            }
        }
    }

    private fun drawArc(canvas: Canvas, x: Float, y: Float, radius: Float, p: Float, paint: Paint) {
        arc.set(x - radius, y - radius, x + radius, y + radius)
        canvas.drawArc(arc, -90f, 360f * p, false, paint)
    }

    private fun drawLabel(canvas: Canvas, text: String, x: Float, y: Float) {
        val w = label.measureText(text) / 2 + 8 * d
        tmp.set(x - w, y - 16 * d, x + w, y + 6 * d)
        canvas.drawRoundRect(tmp, 8 * d, 8 * d, labelBg)
        canvas.drawText(text, x, y, label)
    }
}
