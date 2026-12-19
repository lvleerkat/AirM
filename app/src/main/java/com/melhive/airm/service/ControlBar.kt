package com.melhive.airm.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.core.content.ContextCompat
import com.melhive.airm.R

/** The on-screen buttons shown by an open palm. */
enum class Control { UP, MODE, DOWN, REWIND, PLAY_PAUSE, FORWARD }

/**
 * A row or column of round buttons in its own small accessibility overlay. Air pinches are
 * routed here by the accessibility service; real finger taps work too.
 */
@SuppressLint("ViewConstructor")
class ControlBar(
    context: Context,
    private val wm: WindowManager,
    private val controls: List<Control>,
    private val vertical: Boolean,
    private val gravity: Int,
    private val yOffsetDp: Int,
    private val onFingerTap: (Control) -> Unit,
) : View(context) {
    private val d = resources.displayMetrics.density
    private val size = 64 * d
    private val gap = 14 * d
    private val loc = IntArray(2)
    private var icons: List<Drawable> = emptyList()
    private var hovered = -1
    var shown = false
        private set

    private val accent = ContextCompat.getColor(context, R.color.airm_accent)
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(225, 14, 17, 22) }
    private val hoverBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(245, 58, 22, 28) }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = accent }

    init {
        setMediaMode(false)
    }

    /** Swaps the icons: arrows in scroll mode, plus and minus in media mode. */
    fun setMediaMode(media: Boolean) {
        icons = controls.map { c ->
            val res = when (c) {
                Control.UP -> if (media) R.drawable.ic_plus else R.drawable.ic_up
                Control.DOWN -> if (media) R.drawable.ic_minus else R.drawable.ic_down
                // The mode button shows the mode you would switch to.
                Control.MODE -> if (media) R.drawable.ic_scroll else R.drawable.ic_music
                Control.REWIND -> R.drawable.ic_rewind
                Control.PLAY_PAUSE -> R.drawable.ic_play_pause
                Control.FORWARD -> R.drawable.ic_fast_forward
            }
            requireNotNull(ContextCompat.getDrawable(context, res))
        }
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val long = (controls.size * size + (controls.size - 1) * gap + 2 * gap).toInt()
        val short = (size + gap).toInt()
        if (vertical) setMeasuredDimension(short, long) else setMeasuredDimension(long, short)
    }

    private fun centerAlong(i: Int) = gap + size / 2 + i * (size + gap)

    override fun onDraw(canvas: Canvas) {
        for ((i, icon) in icons.withIndex()) {
            val cx = if (vertical) width / 2f else centerAlong(i)
            val cy = if (vertical) centerAlong(i) else height / 2f
            canvas.drawCircle(cx, cy, size / 2, if (i == hovered) hoverBg else bg)
            ring.strokeWidth = (if (i == hovered) 4 else 2) * d
            canvas.drawCircle(cx, cy, size / 2 - ring.strokeWidth / 2, ring)
            val half = (size * 0.27f).toInt()
            icon.setBounds(cx.toInt() - half, cy.toInt() - half, cx.toInt() + half, cy.toInt() + half)
            icon.draw(canvas)
        }
    }

    private fun indexAt(localX: Float, localY: Float): Int {
        if (localX < 0 || localY < 0 || localX >= width || localY >= height) return -1
        val along = if (vertical) localY else localX
        return ((along - gap / 2) / (size + gap)).toInt().coerceIn(0, controls.size - 1)
    }

    /** The button at a screen position, or null if it is not over this bar. */
    fun controlAt(x: Float, y: Float): Control? {
        if (!shown) return null
        getLocationOnScreen(loc)
        return controls.getOrNull(indexAt(x - loc[0], y - loc[1]))
    }

    fun hover(x: Float, y: Float) {
        val i = controlAt(x, y)?.let { controls.indexOf(it) } ?: -1
        if (i != hovered) {
            hovered = i
            invalidate()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_UP) {
            controls.getOrNull(indexAt(event.x, event.y))?.let(onFingerTap)
        }
        return true
    }

    fun show() {
        if (shown) return
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = this@ControlBar.gravity
            y = (yOffsetDp * d).toInt()
            title = "AirM buttons"
        }
        runCatching {
            wm.addView(this, p)
            shown = true
        }
    }

    fun hide() {
        if (!shown) return
        runCatching { wm.removeView(this) }
        shown = false
        hovered = -1
    }
}
