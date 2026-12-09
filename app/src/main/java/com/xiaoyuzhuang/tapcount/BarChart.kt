package com.xiaoyuzhuang.tapcount

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import java.time.LocalDate

/** A compact, theme-aware chart for daily progress. */
class BarChart(
    ctx: Context,
    private val scores: List<DayScore>,
    private val dark: Boolean,
    private val onDaySelected: ((DayScore) -> Unit)? = null
) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private fun dp(v: Float): Float = v * resources.displayMetrics.density

    init {
        isClickable = onDaySelected != null && scores.isNotEmpty()
        isFocusable = isClickable
        contentDescription = ctx.getString(R.string.day_chart)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredWidth = suggestedMinimumWidth
        val desiredHeight = dp(174f).toInt()
        setMeasuredDimension(
            resolveSize(desiredWidth, widthMeasureSpec),
            resolveSize(desiredHeight, heightMeasureSpec)
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (scores.isEmpty() || width <= dp(20f) || height <= dp(50f)) return

        val left = dp(10f)
        val right = width - dp(10f)
        val top = dp(28f)
        val bottom = height - dp(38f)
        if (right <= left || bottom <= top) return
        val maximum = (scores.maxOfOrNull { it.count.coerceAtLeast(0) } ?: 0)
            .coerceAtLeast(1)

        p.strokeWidth = dp(1f)
        p.color = if (dark) Color.rgb(52, 68, 56) else Color.rgb(229, 234, 224)
        for (step in 1..3) {
            val y = bottom - (bottom - top) * step / 4f
            canvas.drawLine(left, y, right, y, p)
        }
        p.color = if (dark) Color.rgb(79, 99, 81) else Color.rgb(211, 220, 207)
        canvas.drawLine(left, bottom, right, bottom, p)

        val slot = (right - left) / scores.size
        val barWidth = slot * if (scores.size <= 7) 0.56f else 0.72f
        scores.forEachIndexed { index, record ->
            val x = left + slot * index + (slot - barWidth) / 2f
            val heightFraction = record.count.coerceAtLeast(0).toFloat() / maximum
            val barHeight = (bottom - top) * heightFraction
            val barTop = bottom - barHeight
            p.color = when {
                index == scores.lastIndex && dark -> Color.rgb(215, 240, 125)
                index == scores.lastIndex -> Color.rgb(43, 91, 66)
                dark -> Color.rgb(116, 153, 105)
                else -> Color.rgb(164, 190, 144)
            }
            if (record.count > 0) {
                canvas.drawRoundRect(x, barTop, x + barWidth, bottom,
                    dp(4f), dp(4f), p)
            }

            if (scores.size <= 7 || index == 0 || index == scores.lastIndex || index % 5 == 0) {
                p.color = if (dark) Color.rgb(178, 193, 178) else Color.rgb(119, 132, 120)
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

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isClickable || scores.isEmpty()) return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> return true
            MotionEvent.ACTION_UP -> {
                val left = dp(10f)
                val right = width - dp(10f)
                val chartWidth = right - left
                if (chartWidth > 0f && event.x in left..right) {
                    val slot = chartWidth / scores.size
                    if (slot > 0f) {
                        val index = ((event.x - left) / slot).toInt()
                            .coerceIn(0, scores.lastIndex)
                        performClick()
                        onDaySelected?.invoke(scores[index])
                    }
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> return true
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}
