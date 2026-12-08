package com.xiaoyuzhuang.tapcount

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import java.time.LocalDate

/** A compact, theme-aware chart for daily progress. */
class BarChart(ctx: Context, private val scores: List<DayScore>, private val dark: Boolean) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private fun dp(v: Float): Float = v * resources.displayMetrics.density

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), dp(166f).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (scores.isEmpty()) return

        val left = dp(10f)
        val right = width - dp(10f)
        val top = dp(28f)
        val bottom = height - dp(38f)
        val maximum = (scores.maxOfOrNull { it.count } ?: 0).coerceAtLeast(1)

        p.strokeWidth = dp(1f)
        p.color = if (dark) Color.rgb(45, 57, 77) else Color.rgb(232, 236, 245)
        for (step in 1..3) {
            val y = bottom - (bottom - top) * step / 4f
            canvas.drawLine(left, y, right, y, p)
        }
        p.color = if (dark) Color.rgb(68, 81, 103) else Color.rgb(220, 225, 236)
        canvas.drawLine(left, bottom, right, bottom, p)

        val slot = (right - left) / scores.size
        val barWidth = slot * if (scores.size <= 7) 0.56f else 0.72f
        scores.forEachIndexed { index, record ->
            val x = left + slot * index + (slot - barWidth) / 2f
            val heightFraction = record.count.toFloat() / maximum
            val barHeight = (bottom - top) * heightFraction
            val barTop = bottom - barHeight
            p.color = when {
                index == scores.lastIndex && dark -> Color.rgb(170, 188, 255)
                index == scores.lastIndex -> Color.rgb(79, 96, 230)
                dark -> Color.rgb(105, 131, 204)
                else -> Color.rgb(145, 160, 224)
            }
            if (record.count > 0) {
                canvas.drawRoundRect(x, barTop, x + barWidth, bottom,
                    dp(4f), dp(4f), p)
            }

            if (scores.size <= 7 || index == 0 || index == scores.lastIndex || index % 5 == 0) {
                p.color = if (dark) Color.rgb(174, 185, 204) else Color.rgb(116, 126, 146)
                p.textSize = dp(10f)
                p.typeface = android.graphics.Typeface.create(
                    "sans-serif-medium", android.graphics.Typeface.NORMAL)
                p.textAlign = Paint.Align.CENTER
                val date = LocalDate.parse(record.day)
                canvas.drawText(date.dayOfMonth.toString(), x + barWidth / 2,
                    bottom + dp(19f), p)
                if (scores.size <= 7 && record.count > 0) {
                    canvas.drawText(record.count.toString(), x + barWidth / 2,
                        (barTop - dp(8f)).coerceAtLeast(dp(14f)), p)
                }
            }
        }
    }
}
