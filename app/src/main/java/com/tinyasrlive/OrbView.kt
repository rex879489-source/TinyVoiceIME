package com.tinyasrlive

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.*

/** The hold-to-talk button: waves move with the voice, an arc turns while the last words are read. */
internal class OrbView(context: Context) : View(context) {
    enum class State { IDLE, LISTENING, WORKING }

    var onPress: () -> Unit = {}
    var onRelease: () -> Unit = {}
    var state = State.IDLE
        set(value) {
            field = value
            invalidate()
        }
    var level = 0f

    private var smooth = 0f
    private val accent = Ui.accent(context)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    init {
        contentDescription = "Hold to talk"
        isClickable = true
    }

    override fun onDraw(canvas: Canvas) {
        val x = width / 2f
        val y = height / 2f
        val base = min(width, height) * 0.26f
        val time = (System.nanoTime() % 1_000_000_000_000L) / 1e9f
        // Jumps up fast with the voice and falls slowly, so every word shows.
        val target = min(1f, sqrt(level) * 3.2f)
        smooth += (target - smooth) * if (target > smooth) 0.5f else 0.12f
        val loud = max(smooth, 0.18f + 0.08f * sin(time * 4))
        if (state == State.LISTENING) {
            for (layer in 3 downTo 1) {
                path.reset()
                val r = base * (1.05f + layer * (0.06f + loud * 0.14f))
                val stretch = 1f + loud * layer * 0.3f
                for (i in 0..90) {
                    val a = i / 90f * 2f * PI.toFloat()
                    val wave = sin(a * (2 + layer) + time * (3 + layer)) + sin(a * 5 - time * 5)
                    val d = r + wave * base * (0.03f + loud * 0.07f)
                    val px = x + d * cos(a) * stretch
                    val py = y + d * sin(a)
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
                paint.color = accent
                paint.style = Paint.Style.FILL
                paint.alpha = 150 - layer * 35
                canvas.drawPath(path, paint)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = base * 0.05f
                paint.alpha = 255 - layer * 45
                canvas.drawPath(path, paint)
            }
        }
        paint.style = Paint.Style.FILL
        paint.color = if (state == State.IDLE) Ui.SURFACE else accent
        canvas.drawCircle(x, y, base * if (state == State.LISTENING) 1f + smooth * 0.18f else 1f, paint)

        // The microphone.
        val s = base / 10f
        paint.color = if (state == State.IDLE) accent else Color.BLACK
        canvas.drawRoundRect(x - 2 * s, y - 5 * s, x + 2 * s, y + s, 2 * s, 2 * s, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = s * 0.9f
        paint.strokeCap = Paint.Cap.ROUND
        canvas.drawArc(x - 3.6f * s, y - 4 * s, x + 3.6f * s, y + 3 * s, 0f, 180f, false, paint)
        canvas.drawLine(x, y + 3 * s, x, y + 5 * s, paint)
        if (state == State.WORKING) {
            paint.color = accent
            paint.strokeWidth = s * 1.4f
            val r = base * 1.35f
            canvas.drawArc(x - r, y - r, x + r, y + r, time * 360f % 360f, 110f, false, paint)
        }
        if (state != State.IDLE) postInvalidateOnAnimation()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent.requestDisallowInterceptTouchEvent(true)
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                onPress()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> onRelease()
        }
        return true
    }

    /** For screen readers: one click starts, the next one stops. */
    override fun performClick(): Boolean {
        super.performClick()
        if (state == State.LISTENING) onRelease() else onPress()
        return true
    }
}
