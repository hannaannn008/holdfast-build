package com.lockin.app

import android.graphics.Color
import android.graphics.PathMeasure
import android.graphics.Path
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/** Opening animation: a padlock holding a book appears, then unlocks. */
class LockSplashOverlay(context: Context, private val onFinished: () -> Unit) : FrameLayout(context) {
    private val mark = MarkView(context)
    private val title = label("Holdfast", 32f, Color.parseColor("#F4F8FC"), true)
    private val caption = label("FOCUS WITHOUT COMPROMISE", 11f, Color.parseColor("#7F93AD"), false)

    init {
        setBackgroundColor(Color.parseColor("#0B1220"))
        isClickable = true
        isFocusable = true
        val stack = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val size = UiTheme.dp(context, 160)
        stack.addView(mark, LinearLayout.LayoutParams(size, size))
        val wide = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        stack.addView(title, wide)
        stack.addView(caption, LinearLayout.LayoutParams(wide))
        caption.letterSpacing = 0.18f
        addView(stack, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
    }

    private fun label(value: String, sp: Float, color: Int, bold: Boolean) = TextView(context).apply {
        text = value
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        setTextColor(color)
        typeface = UiTheme.typeface(context, bold)
        gravity = Gravity.CENTER
        alpha = 0f
        setPadding(UiTheme.dp(context, 24), UiTheme.dp(context, 10), UiTheme.dp(context, 24), 0)
    }

    fun play() {
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1500L
            addUpdateListener {
                mark.progress = it.animatedValue as Float
                mark.invalidate()
            }
            start()
        }
        title.animate().alpha(1f).setStartDelay(500L).setDuration(400L).start()
        caption.animate().alpha(1f).setStartDelay(700L).setDuration(400L).start()
        animate().alpha(0f).setStartDelay(1650L).setDuration(350L)
            .setListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    onFinished()
                }
            })
            .start()
    }

    /** Same geometry as the launcher icon (108-unit grid). */
    private class MarkView(context: Context) : View(context) {
        var progress = 0f
        private fun paint(hex: String) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor(hex) }
        private val shackle = paint("#F4F8FC").apply {
            style = Paint.Style.STROKE; strokeWidth = 6f; strokeCap = Paint.Cap.ROUND
        }
        private val body = paint("#35D0F2")
        private val ink = paint("#0B1220")
        private val arch = Path().apply {
            moveTo(41f, 50f); lineTo(41f, 40f)
            arcTo(41f, 27f, 67f, 53f, 180f, 180f, false)
            lineTo(67f, 50f)
        }
        private val pages = Path().apply {
            moveTo(39f, 57f); quadTo(46f, 55f, 52.8f, 59f); lineTo(52.8f, 73f); quadTo(46f, 69.5f, 39f, 71f); close()
            moveTo(69f, 57f); quadTo(62f, 55f, 55.2f, 59f); lineTo(55.2f, 73f); quadTo(62f, 69.5f, 69f, 71f); close()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            // 0-0.3 appear, 0.45-0.65 shackle lifts, 0.65-0.9 shackle swings open
            val appear = (progress / 0.3f).coerceIn(0f, 1f)
            val lift = ((progress - 0.45f) / 0.2f).coerceIn(0f, 1f)
            val swing = ((progress - 0.65f) / 0.25f).coerceIn(0f, 1f)
            val unit = width / 84f * (0.85f + 0.15f * appear)
            canvas.translate(width / 2f, height / 2f)
            canvas.scale(unit, unit)
            canvas.translate(-54f, -54f)
            shackle.alpha = (appear * 255).toInt()
            body.alpha = shackle.alpha
            ink.alpha = shackle.alpha
            canvas.save()
            canvas.translate(0f, -8f * lift)
            canvas.rotate(25f * swing, 67f, 50f)
            canvas.drawPath(arch, shackle)
            canvas.restore()
            canvas.drawRoundRect(33f, 49f, 75f, 80f, 6f, 6f, body)
            canvas.drawPath(pages, ink)
        }
    }
}
