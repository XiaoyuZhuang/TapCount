package com.xiaoyuzhuang.tapcount

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Simple rounded, theme-aware dialogs without an external UI dependency. */
object StyledDialogs {
    private fun dp(ctx: Context, value: Int) = (value * ctx.resources.displayMetrics.density).toInt()
    private fun dark(ctx: Context) = UiPrefs.dark(ctx)
    private fun fg(ctx: Context) = if (dark(ctx)) Color.rgb(239, 244, 236) else Color.rgb(31, 43, 35)
    private fun muted(ctx: Context) = if (dark(ctx)) Color.rgb(158, 174, 161) else Color.rgb(119, 132, 120)
    private fun surface(ctx: Context) = if (dark(ctx)) Color.rgb(27, 37, 31) else Color.WHITE
    private fun accent(ctx: Context) = if (dark(ctx)) Color.rgb(190, 220, 145) else Color.rgb(43, 91, 66)
    private fun shape(ctx: Context, color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(ctx, radius).toFloat()
    }
    private fun text(ctx: Context, value: String, sp: Float, bold: Boolean = false): TextView =
        TextView(ctx).apply {
            text = value; textSize = sp; setTextColor(fg(ctx))
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }
    private fun base(ctx: Context, title: String): Pair<Dialog, LinearLayout> {
        val dialog = Dialog(ctx)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(ctx, 23), dp(ctx, 22), dp(ctx, 23), dp(ctx, 21))
            background = shape(ctx, surface(ctx), 26).apply {
                setStroke(dp(ctx, 1), if (dark(ctx)) Color.rgb(48, 64, 52)
                    else Color.rgb(228, 233, 222))
            }
            elevation = dp(ctx, 10).toFloat()
        }
        box.addView(text(ctx, title, 19f, true),
            LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(ctx, 13) })
        dialog.setContentView(box)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        return dialog to box
    }
    private fun open(ctx: Context, dialog: Dialog) {
        dialog.show()
        val w = (ctx.resources.displayMetrics.widthPixels * 0.91f).toInt()
            .coerceAtMost(dp(ctx, 440))
        dialog.window?.setLayout(w, WindowManager.LayoutParams.WRAP_CONTENT)
        dialog.window?.setDimAmount(0.48f)
    }
    private fun button(ctx: Context, value: String, main: Boolean, click: () -> Unit): TextView =
        text(ctx, value, 14f, true).apply {
            gravity = Gravity.CENTER
            setTextColor(if (main) Color.WHITE else accent(ctx))
            minHeight = dp(ctx, 48)
            setPadding(dp(ctx, 15), dp(ctx, 12), dp(ctx, 15), dp(ctx, 12))
            background = shape(ctx, if (main) accent(ctx) else
                if (dark(ctx)) Color.rgb(37, 51, 42) else Color.rgb(237, 241, 232), 30)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                Feedback.uiTap(ctx)
                click()
            }
        }
    private fun actions(ctx: Context, dialog: Dialog, holder: LinearLayout,
                        ok: String, onYes: () -> Unit) {
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(button(ctx, ctx.getString(R.string.cancel), false) { dialog.dismiss() },
            LinearLayout.LayoutParams(0,-2,1f).apply { marginEnd = dp(ctx,9) })
        row.addView(button(ctx, ok, true, onYes),
            LinearLayout.LayoutParams(0,-2,1f))
        holder.addView(row,LinearLayout.LayoutParams(-1,-2).apply { topMargin = dp(ctx,14) })
    }
    fun message(ctx: Context, title: String, description: String) {
        val (d, root) = base(ctx,title)
        root.addView(text(ctx,description,14f))
        root.addView(button(ctx,ctx.getString(R.string.confirm),true) { d.dismiss() },
            LinearLayout.LayoutParams(-1,-2).apply { topMargin = dp(ctx,15) })
        open(ctx,d)
    }
    fun confirm(ctx: Context, title: String, description: String, yes: () -> Unit) {
        val (d, root) = base(ctx,title)
        root.addView(text(ctx,description,14f))
        actions(ctx,d,root,ctx.getString(R.string.confirm)) { yes(); d.dismiss() }
        open(ctx,d)
    }
    fun options(ctx: Context, title: String, labels: Array<String>,
                onPick: (Int) -> Unit) {
        val (d, root) = base(ctx,title)
        for ((i,label) in labels.withIndex()) {
            val item = text(ctx,label,15f)
            item.setPadding(dp(ctx,14),dp(ctx,13),dp(ctx,14),dp(ctx,13))
            item.minHeight = dp(ctx, 48)
            item.background = shape(ctx,if (dark(ctx)) Color.rgb(37,51,42)
                else Color.rgb(237,241,232),15)
            item.setOnClickListener {
                Feedback.uiTap(ctx)
                d.dismiss()
                onPick(i)
            }
            root.addView(item, LinearLayout.LayoutParams(-1,-2)
                .apply { bottomMargin = dp(ctx,7) })
        }
        open(ctx,d)
    }
    fun input(ctx: Context, title: String, initial: String = "",
              numeric: Boolean = false, onSave: (String) -> Boolean) {
        val (d,root) = base(ctx,title)
        val entry = EditText(ctx).apply {
            setSingleLine(true)
            if (numeric) inputType = InputType.TYPE_CLASS_NUMBER
            setText(initial); setSelection(text.length)
            setTextColor(fg(ctx)); setHintTextColor(muted(ctx))
            minHeight = dp(ctx, 50)
            setPadding(dp(ctx,14),dp(ctx,12),dp(ctx,14),dp(ctx,12))
            background = shape(ctx, if (dark(ctx)) Color.rgb(37,51,42)
                else Color.rgb(237,241,232),15)
        }
        root.addView(entry,LinearLayout.LayoutParams(-1,-2))
        actions(ctx,d,root,ctx.getString(R.string.save)) {
            if (onSave(entry.text.toString().trim())) d.dismiss()
        }
        open(ctx,d)
    }
    fun dayDetails(ctx: Context, title: String, hourly: List<HourScore>,
                   activity: String) {
        val (d,root) = base(ctx,title)
        val scroll = ScrollView(ctx)
        val content = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        content.addView(text(ctx,ctx.getString(R.string.hourly_breakdown),16f,true),
            LinearLayout.LayoutParams(-1,-2).apply { bottomMargin = dp(ctx,8) })
        if (hourly.isEmpty()) content.addView(text(ctx,ctx.getString(R.string.no_records),14f))
        else {
            content.addView(HourlyChart(ctx,hourly,dark(ctx)))
            for (h in hourly) {
                val row = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(dp(ctx,5),dp(ctx,6),dp(ctx,5),dp(ctx,6))
                }
                val time = String.format(java.util.Locale.getDefault(),"%02d:00–%02d:00",
                    h.hour,(h.hour+1) % 24)
                row.addView(text(ctx,time,13f),LinearLayout.LayoutParams(0,-2,1f))
                row.addView(text(ctx,ctx.getString(R.string.hourly_values,h.taps,h.points),13f,true))
                content.addView(row)
            }
        }
        content.addView(text(ctx,ctx.getString(R.string.activity_details),16f,true),
            LinearLayout.LayoutParams(-1,-2).apply {
                topMargin = dp(ctx,14); bottomMargin = dp(ctx,8)
            })
        content.addView(text(ctx,activity,12f))
        scroll.addView(content)
        root.addView(scroll,LinearLayout.LayoutParams(-1,
            dp(ctx, (220 + hourly.size * 34).coerceIn(200,380))
                .coerceAtMost((ctx.resources.displayMetrics.heightPixels*0.53).toInt())))
        root.addView(button(ctx,ctx.getString(R.string.confirm),true) { d.dismiss() },
            LinearLayout.LayoutParams(-1,-2).apply { topMargin = dp(ctx,14) })
        open(ctx,d)
    }
}
