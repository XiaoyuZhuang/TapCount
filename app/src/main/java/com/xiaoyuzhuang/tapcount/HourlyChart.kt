package com.xiaoyuzhuang.tapcount

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View

/** A compact, readable hourly chart shared by the home and history screens. */
class HourlyChart(
    ctx: Context,
    private val scores: List<HourScore>,
    private val dark: Boolean,
    private val showPoints: Boolean = false
) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private fun dp(x: Float) = x * resources.displayMetrics.density

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), dp(154f).toInt())
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        if (scores.isEmpty()) return

        val left = dp(10f)
        val right = width - dp(10f)
        val top = dp(32f)
        val bottom = height - dp(28f)
        val maximum = scores.maxOf { if (showPoints) it.points else it.taps }.coerceAtLeast(1)
        val slot = (right - left) / scores.size

        p.strokeWidth = dp(1f)
        p.color = if (dark) Color.rgb(52, 68, 56) else Color.rgb(229, 234, 224)
        for (step in 1..3) {
            val y = bottom - (bottom - top) * step / 4f
            c.drawLine(left, y, right, y, p)
        }
        p.color = if (dark) Color.rgb(79, 99, 81) else Color.rgb(211, 220, 207)
        c.drawLine(left, bottom, right, bottom, p)

        for ((i, h) in scores.withIndex()) {
            val barWidth = slot * 0.58f
            val x = left + i * slot + (slot - barWidth) / 2f
            val value = if (showPoints) h.points else h.taps
            val barHeight = (bottom - top) * value.toFloat() / maximum
            val barTop = bottom - barHeight

            p.color = if (dark) Color.rgb(143, 178, 123) else Color.rgb(43, 91, 66)
            if (value > 0) {
                c.drawRoundRect(x, barTop, x + barWidth, bottom,
                    dp(4f), dp(4f), p)
            }

            p.color = if (dark) Color.rgb(239, 244, 236) else Color.rgb(31, 43, 35)
            p.textAlign = Paint.Align.CENTER
            p.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            p.textSize = dp(10f)
            val countLabel = when {
                value >= 1000000 -> (value / 1000000).toString() + "m+"
                value >= 10000 -> (value / 1000).toString() + "k+"
                else -> value.toString()
            }
            val numberY = if (value > 0) barTop - dp(8f) else bottom - dp(8f)
            c.drawText(countLabel, x + barWidth / 2f,
                numberY.coerceAtLeast(dp(15f)), p)

            p.color = if (dark) Color.rgb(158, 174, 161) else Color.rgb(119, 132, 120)
            p.typeface = Typeface.DEFAULT
            p.textSize = dp(9f)
            c.drawText(h.hour.toString(), x + barWidth / 2f, bottom + dp(17f), p)
        }
    }
}
