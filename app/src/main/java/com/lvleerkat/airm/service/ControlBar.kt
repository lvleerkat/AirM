package com.lvleerkat.airm.service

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
import com.lvleerkat.airm.R
import com.lvleerkat.airm.data.ControlMode
import com.lvleerkat.airm.data.DEFAULT_BUTTON_COLOR

/** The on-screen buttons shown by holding up three fingers. */
enum class Control { UP, MODE, DOWN, REWIND, PLAY_PAUSE, FORWARD }

/**
 * A row or column of buttons in its own small accessibility overlay. Air pinches are
 * routed here by the accessibility service; real finger taps work too.
 */
@SuppressLint("ViewConstructor")
class ControlBar(
    context: Context,
    private val wm: WindowManager,
    private val controls: List<Control>,
    private val vertical: Boolean,
    private var gravity: Int,
    private val yOffsetDp: Int,
    private val onFingerTap: (Control) -> Unit,
) : View(context) {
    private val d = resources.displayMetrics.density
    private val size = 64 * d
    private val gap = 14 * d
    private val loc = IntArray(2)
    private var icons: List<Drawable> = emptyList()
    private var symbolsOnly = false
    private var hovered = -1
    var shown = false
        private set

    private var color = DEFAULT_BUTTON_COLOR
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(225, 14, 17, 22) }
    private val hoverBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = hoverColor(DEFAULT_BUTTON_COLOR) }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = DEFAULT_BUTTON_COLOR }

    init {
        setMode(ControlMode.SCROLL)
    }

    /** Swaps the icons to match the mode. */
    fun setMode(mode: ControlMode) {
        val ids = controls.map { c ->
            when (c) {
                Control.UP -> when (mode) {
                    ControlMode.SCROLL -> R.drawable.ic_up
                    ControlMode.MEDIA -> R.drawable.ic_plus
                    ControlMode.ZOOM -> R.drawable.ic_zoom_in
                }
                Control.DOWN -> when (mode) {
                    ControlMode.SCROLL -> R.drawable.ic_down
                    ControlMode.MEDIA -> R.drawable.ic_minus
                    ControlMode.ZOOM -> R.drawable.ic_zoom_out
                }
                // The mode button shows the current mode.
                Control.MODE -> when (mode) {
                    ControlMode.SCROLL -> R.drawable.ic_scroll
                    ControlMode.MEDIA -> R.drawable.ic_music
                    ControlMode.ZOOM -> R.drawable.ic_zoom
                }
                Control.REWIND -> R.drawable.ic_rewind
                Control.PLAY_PAUSE -> R.drawable.ic_play_pause
                Control.FORWARD -> R.drawable.ic_fast_forward
            }
        }
        icons = ids.map { tinted(it, color) }
        invalidate()
    }

    // mutate: tinting must not change the same icon elsewhere, such as the How To screen
    private fun tinted(res: Int, tint: Int): Drawable =
        requireNotNull(ContextCompat.getDrawable(context, res)).mutate().apply { setTint(tint) }

    fun setSymbolsOnly(on: Boolean) {
        if (on == symbolsOnly) return
        symbolsOnly = on
        invalidate()
    }

    /** Recolours the icons, borders and hover background. */
    fun setColor(newColor: Int) {
        if (newColor == color) return
        color = newColor
        ring.color = newColor
        hoverBg.color = hoverColor(newColor)
        icons.forEach { it.setTint(newColor) }
        invalidate()
    }

    /** A dark, slightly transparent shade of [c]: the button background blended 23% towards it. */
    private fun hoverColor(c: Int): Int {
        fun mix(base: Int, to: Int) = base + ((to - base) * 0.23f).toInt()
        return Color.argb(245, mix(14, Color.red(c)), mix(17, Color.green(c)), mix(22, Color.blue(c)))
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
            if (!symbolsOnly) {
                canvas.drawCircle(cx, cy, size / 2, if (i == hovered) hoverBg else bg)
                ring.strokeWidth = (if (i == hovered) 4 else 2) * d
                canvas.drawCircle(cx, cy, size / 2 - ring.strokeWidth / 2, ring)
            }
            val half = (size * 0.27f).toInt()
            icon.setBounds(cx.toInt() - half, cy.toInt() - half, cx.toInt() + half, cy.toInt() + half)
            if (symbolsOnly && i == hovered) drawBold(canvas, icon) else icon.draw(canvas)
        }
    }

    /** Thickens [icon] by also stamping it slightly off centre in eight directions. */
    private fun drawBold(canvas: Canvas, icon: Drawable) {
        val o = 1.25f * d
        for (dx in -1..1) for (dy in -1..1) {
            canvas.save()
            canvas.translate(dx * o, dy * o)
            icon.draw(canvas)
            canvas.restore()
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

    /** Moves the bar to another screen edge. True if it was on screen and had to be re-added. */
    fun moveTo(newGravity: Int): Boolean {
        if (newGravity == gravity) return false
        gravity = newGravity
        if (!shown) return false
        hide()
        show()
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
