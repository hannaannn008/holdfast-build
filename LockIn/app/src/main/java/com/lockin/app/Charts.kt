package com.lockin.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View

/** Small bar or line chart. Tap a bar or point to pick it. */
class ChartView(context: Context) : View(context) {
    enum class Mode { BARS, LINE }

    var mode = Mode.BARS
    var color = UiTheme.accent(context)
    var onPick: ((Int) -> Unit)? = null
    private var values: List<Float> = emptyList()
    private var labels: List<String> = emptyList()
    private var picked = -1
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val d = context.resources.displayMetrics.density

    fun set(values: List<Float>, labels: List<String>, mode: Mode) {
        this.values = values
        this.labels = labels
        this.mode = mode
        picked = -1
        contentDescription = labels.zip(values).joinToString(", ") { "${it.first} ${it.second.toInt()}" }
        invalidate()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (values.isEmpty()) return false
        when (e.action) {
            MotionEvent.ACTION_DOWN -> return true
            MotionEvent.ACTION_UP -> {
                val left = 8 * d
                val step = (width - 16 * d) / values.size
                picked = ((e.x - left) / step).toInt().coerceIn(0, values.size - 1)
                invalidate()
                onPick?.invoke(picked)
                performClick()
                return true
            }
        }
        return super.onTouchEvent(e)
    }

    override fun performClick(): Boolean = super.performClick()

    override fun onDraw(canvas: Canvas) {
        if (values.isEmpty()) return
        val n = values.size
        val left = 8 * d
        val top = 18 * d
        val bottom = height - 22 * d
        val step = (width - 16 * d) / n
        val most = maxOf(1f, values.maxOrNull() ?: 0f)
        fun y(v: Float) = bottom - (bottom - top) * (v / most)

        paint.color = UiTheme.TEXT_TERTIARY
        paint.alpha = 90
        paint.strokeWidth = 1 * d
        canvas.drawLine(left, bottom, width - left, bottom, paint)
        paint.alpha = 255

        if (mode == Mode.BARS) {
            for (i in 0 until n) {
                val x = left + step * i
                paint.color = color
                paint.alpha = if (picked == -1 || picked == i) 255 else 110
                val barTop = minOf(y(values[i]), bottom - 2 * d)
                canvas.drawRoundRect(RectF(x + step * 0.18f, barTop, x + step * 0.82f, bottom), 3 * d, 3 * d, paint)
            }
        } else {
            val path = Path()
            for (i in 0 until n) {
                val x = left + step * (i + 0.5f)
                if (i == 0) path.moveTo(x, y(values[i])) else path.lineTo(x, y(values[i]))
            }
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2 * d
            paint.color = color
            paint.alpha = 255
            canvas.drawPath(path, paint)
            paint.style = Paint.Style.FILL
            for (i in 0 until n) {
                paint.alpha = if (picked == i) 255 else 140
                canvas.drawCircle(left + step * (i + 0.5f), y(values[i]), (if (picked == i) 4.5f else 2.5f) * d, paint)
            }
        }
        paint.alpha = 255

        paint.textSize = 10 * d
        paint.textAlign = Paint.Align.CENTER
        paint.color = UiTheme.TEXT_SECONDARY
        val every = maxOf(1, Math.ceil(n / 7.0).toInt())
        for (i in 0 until n) if (i % every == 0 || i == n - 1)
            canvas.drawText(labels.getOrElse(i) { "" }, left + step * (i + 0.5f), height - 6 * d, paint)
        if (picked in 0 until n)
            canvas.drawText(values[picked].toInt().toString(), left + step * (picked + 0.5f), maxOf(12 * d, y(values[picked]) - 6 * d), paint)
    }
}
