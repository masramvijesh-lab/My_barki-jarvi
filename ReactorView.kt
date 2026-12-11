package com.jarvis.personalassistant

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.min
import kotlin.math.sin

/** Animated arc-reactor style centerpiece for the dashboard. */
class ReactorView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    enum class Mode { IDLE, LISTENING, SPEAKING }

    var mode: Mode = Mode.IDLE

    private var angle = 0f
    private var pulse = 0f
    private val rect = RectF()
    private var animator: ValueAnimator? = null

    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1000L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                val speed = when (mode) {
                    Mode.IDLE -> 0.6f
                    Mode.LISTENING -> 2.4f
                    Mode.SPEAKING -> 1.5f
                }
                angle = (angle + speed) % 360f
                pulse += speed * 0.08f
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }

    private fun arcs(canvas: Canvas, cx: Float, cy: Float, r: Float, start: Float, count: Int, sweep: Float) {
        rect.set(cx - r, cy - r, cx + r, cy + r)
        val gap = 360f / count
        for (i in 0 until count) {
            canvas.drawArc(rect, start + i * gap, sweep, false, stroke)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val d = resources.displayMetrics.density
        val cx = width / 2f
        val cy = height / 2f
        val maxR = min(width, height) / 2f * 0.95f

        val color = when (mode) {
            Mode.IDLE -> 0xFF00E5FF.toInt()
            Mode.LISTENING -> 0xFFFFB300.toInt()
            Mode.SPEAKING -> 0xFF7CF5FF.toInt()
        }
        val breathe = 0.5f + 0.5f * sin(pulse)

        // Glow and core
        fill.color = color
        fill.alpha = (25 + 35 * breathe).toInt()
        canvas.drawCircle(cx, cy, maxR * 0.58f, fill)
        fill.alpha = (45 + 60 * breathe).toInt()
        canvas.drawCircle(cx, cy, maxR * 0.40f, fill)
        fill.alpha = 255
        canvas.drawCircle(cx, cy, maxR * 0.16f * (0.9f + 0.2f * breathe), fill)

        // Tick ring
        stroke.color = color
        stroke.alpha = 130
        stroke.strokeWidth = 1.2f * d
        canvas.save()
        canvas.rotate(angle * 0.3f, cx, cy)
        for (i in 0 until 60) {
            val len = if (i % 5 == 0) 10f * d else 5f * d
            canvas.drawLine(cx, cy - maxR, cx, cy - maxR + len, stroke)
            canvas.rotate(6f, cx, cy)
        }
        canvas.restore()

        // Rotating arc rings
        stroke.alpha = 255
        stroke.strokeWidth = 3f * d
        arcs(canvas, cx, cy, maxR * 0.88f, angle, 4, 60f)

        stroke.alpha = 200
        stroke.strokeWidth = 2f * d
        arcs(canvas, cx, cy, maxR * 0.74f, -angle * 1.5f, 6, 30f)

        stroke.alpha = 230
        stroke.strokeWidth = 5f * d
        arcs(canvas, cx, cy, maxR * 0.60f, angle * 2f, 3, 80f)
    }
}
