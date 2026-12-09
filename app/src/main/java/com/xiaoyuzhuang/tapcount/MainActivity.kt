package com.xiaoyuzhuang.tapcount

import android.Manifest
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.app.NotificationManager
import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.util.Log
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.HorizontalScrollView
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class MainActivity : Activity() {
    private lateinit var store: CounterStore
    private lateinit var body: LinearLayout
    private var page = 0
    private var days = 7
    private var historyEnd: LocalDate = LocalDate.now()
    private var isDark = false
    private var pendingNotificationEntry = false
    private var pendingAutomaticUpdateTag: String? = null
    private var automaticUpdateDialogVisible = false
    private var automaticUpdateAttemptedDate: String? = null

    // Warm paper + deep pine palette shared by all four screens.
    private val bg get() = if (isDark) Color.rgb(15, 22, 18) else Color.rgb(245, 245, 238)
    private val surface get() = if (isDark) Color.rgb(27, 37, 31) else Color.WHITE
    private val primary get() = if (isDark) Color.rgb(190, 220, 145) else Color.rgb(43, 91, 66)
    private val fg get() = if (isDark) Color.rgb(239, 244, 236) else Color.rgb(31, 43, 35)
    private val muted get() = if (isDark) Color.rgb(158, 174, 161) else Color.rgb(119, 132, 120)
    private val subtle get() = if (isDark) Color.rgb(37, 51, 42) else Color.rgb(237, 241, 232)
    private val border get() = if (isDark) Color.rgb(48, 64, 52) else Color.rgb(228, 233, 222)
    private val heroStart get() = Color.rgb(24, 54, 39)
    private val heroEnd get() = Color.rgb(45, 91, 65)
    private val lime get() = Color.rgb(215, 240, 125)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(UiPrefs.localize(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        isDark = UiPrefs.dark(this)
        setTheme(if (isDark) R.style.AppThemeDark else R.style.AppTheme)
        super.onCreate(savedInstanceState)
        store = CounterStore(this)
        if (intent?.getBooleanExtra("open_settings", false) == true) page = 3
        @Suppress("DEPRECATION")
        window.statusBarColor = bg
        @Suppress("DEPRECATION")
        window.navigationBarColor = bg
        render()
        if (Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED) {
            Feedback.refreshPersistent(applicationContext,store.activeProject().count)
        }
        // Android 13+ permission can only be requested in visible management UI,
        // never from the invisible one-tap launcher activity.
        if (Build.VERSION.SDK_INT >= 33 && UiPrefs.bool(this, "notification", true) &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED &&
            !UiPrefs.bool(this, "notification_permission_asked")) {
            UiPrefs.setBool(this, "notification_permission_asked", true)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 100)
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        page = if (intent?.getBooleanExtra("open_settings", false) == true) 3 else 0
        render()
    }

    override fun onResume() {
        super.onResume()
        showPendingAutomaticUpdatePrompt()
        checkAutomaticUpdateOncePerDay()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) showPendingAutomaticUpdatePrompt()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 100 && grantResults.any { it == PackageManager.PERMISSION_GRANTED })
            Feedback.refreshPersistent(applicationContext,store.activeProject().count)
        if (requestCode == 101) {
            val granted = grantResults.isNotEmpty() &&
                grantResults[0] == PackageManager.PERMISSION_GRANTED
            if (pendingNotificationEntry && granted) {
                pendingNotificationEntry = false
                selectNotificationEntry()
            } else {
                pendingNotificationEntry = false
                toast(getString(R.string.notification_mode_permission_required))
            }
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun round(color: Int, radius: Int): GradientDrawable =
        GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }

    private fun column(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
    }
    private fun row(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    private fun txt(text: String, size: Float = 15f, bold: Boolean = false, color: Int = fg): TextView =
        TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER_VERTICAL
        }
    private fun space(height: Int): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(height))
    }

    private fun gradient(start: Int, end: Int, radius: Int): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(start, end)).apply {
            cornerRadius = dp(radius).toFloat()
        }

    private fun pageHeading(title: String, subtitle: String) {
        val block = column()
        block.addView(txt(title, 28f, true, fg).apply {
            includeFontPadding = false
            letterSpacing = -0.025f
        })
        block.addView(txt(subtitle, 13f, false, muted).apply {
            setPadding(0, dp(5), 0, 0)
        })
        body.addView(block, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(10)
            bottomMargin = dp(18)
        })
    }

    private fun badge(label: String, fill: Int = subtle, ink: Int = primary): TextView =
        txt(label, 11f, true, ink).apply {
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = round(fill, 30)
            includeFontPadding = false
        }

    private fun statTile(label: String, value: String, detail: String): LinearLayout =
        column().apply {
            setPadding(dp(15), dp(14), dp(15), dp(14))
            background = round(subtle, 19)
            addView(txt(label, 11f, true, muted))
            addView(txt(value, 23f, true, fg).apply {
                includeFontPadding = false
                setPadding(0, dp(5), 0, dp(3))
            })
            addView(txt(detail, 11f, false, muted))
        }

    private fun sectionLabel(holder: LinearLayout, title: String, trailing: View? = null) {
        val header = row()
        header.addView(txt(title, 16f, true, fg),
            LinearLayout.LayoutParams(0, -2, 1f))
        if (trailing != null) header.addView(trailing)
        holder.addView(header, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(12)
        })
    }

    private fun divider(holder: LinearLayout, top: Int = 2, bottom: Int = 2) {
        val line = View(this).apply { setBackgroundColor(border) }
        holder.addView(line, LinearLayout.LayoutParams(-1, dp(1)).apply {
            topMargin = dp(top)
            bottomMargin = dp(bottom)
        })
    }

    private fun card(): LinearLayout = column().apply {
        setPadding(dp(19), dp(18), dp(19), dp(18))
        background = GradientDrawable().apply {
            setColor(surface)
            cornerRadius = dp(24).toFloat()
            setStroke(dp(1), border)
        }
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(15) }
        body.addView(this)
    }

    private fun action(label: String, onClick: () -> Unit, emphasized: Boolean = false): TextView =
        txt(label, 12f, true, if (emphasized) Color.WHITE else primary).apply {
            gravity = Gravity.CENTER
            minHeight = dp(42)
            setPadding(dp(14), dp(9), dp(14), dp(9))
            background = round(if (emphasized) primary else subtle, 30)
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }

    private fun addAction(holder: LinearLayout, label: String, emphasized: Boolean = false, onClick: () -> Unit) {
        holder.addView(action(label, onClick, emphasized),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(9) })
    }

    private fun line(holder: LinearLayout, title: String, value: String, clickable: (() -> Unit)? = null) {
        val r = row().apply {
            setPadding(dp(5), dp(12), dp(5), dp(12))
            minimumHeight = dp(50)
        }
        r.addView(txt(title, 14f, false, fg),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (value.isNotBlank()) r.addView(badge(value, subtle, primary))
        if (clickable != null) {
            r.addView(txt("›", 22f, false, muted).apply {
                gravity = Gravity.CENTER
                setPadding(dp(8), 0, 0, 0)
            })
            r.isClickable = true
            r.isFocusable = true
            r.setOnClickListener { clickable() }
        }
        holder.addView(r)
        divider(holder, 0, 0)
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()


    private fun render() {
        isDark = UiPrefs.dark(this)
        val tabs = intArrayOf(R.string.home, R.string.history, R.string.projects, R.string.settings)
        val outer = column().apply { setBackgroundColor(bg) }

        val header = row().apply {
            setPadding(dp(20), dp(15), dp(20), dp(13))
        }
        val mark = txt(getString(R.string.app_name).take(1), 17f, true, Color.WHITE).apply {
            gravity = Gravity.CENTER
            includeFontPadding = false
            background = round(primary, 15)
        }
        header.addView(mark, LinearLayout.LayoutParams(dp(43), dp(43)))

        val brand = column().apply { setPadding(dp(11), 0, 0, 0) }
        brand.addView(txt(getString(R.string.app_name), 18f, true, fg))
        brand.addView(txt(getString(R.string.slogan), 11f, false, muted))
        header.addView(brand, LinearLayout.LayoutParams(0, -2, 1f))

        val activeProject = txt(store.activeProject().name + "  ›", 12f, true, primary).apply {
            setPadding(dp(12), dp(9), dp(12), dp(9))
            background = round(surface, 30)
            maxLines = 1
            maxWidth = dp(145)
            ellipsize = android.text.TextUtils.TruncateAt.END
            isClickable = true
            isFocusable = true
            setOnClickListener { page = 2; render() }
        }
        header.addView(activeProject)
        outer.addView(header)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        body = column().apply {
            setPadding(dp(18), dp(4), dp(18), dp(22))
        }
        scroll.addView(body)
        outer.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val nav = row().apply {
            setPadding(dp(6), dp(6), dp(6), dp(6))
            background = round(surface, 25)
            elevation = dp(8).toFloat()
        }
        tabs.forEachIndexed { index, stringId ->
            val selected = index == page
            val item = txt(getString(stringId), 12f, selected,
                if (selected) Color.WHITE else muted).apply {
                gravity = Gravity.CENTER
                textAlignment = View.TEXT_ALIGNMENT_CENTER
                minHeight = dp(46)
                background = round(if (selected) primary else surface, 19)
                isClickable = true
                isFocusable = true
                setOnClickListener { page = index; render() }
            }
            nav.addView(item, LinearLayout.LayoutParams(0, -2, 1f).apply {
                leftMargin = dp(3)
                rightMargin = dp(3)
            })
        }
        outer.addView(nav, LinearLayout.LayoutParams(-1, -2).apply {
            leftMargin = dp(16)
            rightMargin = dp(16)
            topMargin = dp(5)
            bottomMargin = dp(10)
        })
        setContentView(outer)

        @Suppress("DEPRECATION")
        window.statusBarColor = bg
        @Suppress("DEPRECATION")
        window.navigationBarColor = bg
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = if (isDark) 0 else
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR

        when (page) {
            0 -> showHome()
            1 -> showHistory()
            2 -> showProjects()
            else -> showSettings()
        }
        // Add the same app-controlled haptic feedback to every clickable control
        // in the active page, without replacing its existing click behavior.
        Feedback.attachUiHaptics(outer)
    }


    private fun showHome() {
        val project = store.activeProject()
        val todayDate = LocalDate.now()
        val date = todayDate.toString()
        val hourly = store.hourly(project.id, date)
        val todayCount = store.dailyCount(project.id, date)
        val yesterday = store.dailyCount(project.id, todayDate.minusDays(1).toString())
        val difference = todayCount - yesterday
        val total = store.total(project.id)

        val heroFrame = FrameLayout(this).apply {
            background = gradient(heroStart, heroEnd, 28)
            clipToOutline = true
        }
        val orbit = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(25, 215, 240, 125))
            }
        }
        heroFrame.addView(orbit, FrameLayout.LayoutParams(dp(190), dp(190),
            Gravity.END or Gravity.TOP).apply {
            rightMargin = dp(-58)
            topMargin = dp(-70)
        })
        val ring = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.TRANSPARENT)
                setStroke(dp(1), Color.argb(55, 215, 240, 125))
            }
        }
        heroFrame.addView(ring, FrameLayout.LayoutParams(dp(138), dp(138),
            Gravity.END or Gravity.BOTTOM).apply {
            rightMargin = dp(18)
            bottomMargin = dp(-48)
        })

        val hero = column().apply { setPadding(dp(23), dp(22), dp(23), dp(21)) }
        val heroTop = row()
        heroTop.addView(txt(getString(R.string.current_count).uppercase(), 11f, true,
            Color.rgb(203, 220, 202)), LinearLayout.LayoutParams(0, -2, 1f))
        heroTop.addView(badge(todayDate.format(DateTimeFormatter.ofPattern("yyyy.MM.dd")),
            Color.argb(35, 255, 255, 255), Color.WHITE))
        hero.addView(heroTop)
        hero.addView(txt(project.count.toString(), 58f, true, Color.WHITE).apply {
            includeFontPadding = false
            letterSpacing = -0.045f
            setPadding(0, dp(13), 0, dp(1))
            maxLines = 1
        })
        hero.addView(txt(project.name, 14f, true, Color.rgb(220, 232, 216)))
        val heroBottom = row().apply { setPadding(0, dp(20), 0, 0) }
        val hint = column()
        hint.addView(txt(getString(R.string.ui_current_project), 11f, false,
            Color.rgb(185, 207, 186)))
        hint.addView(txt(getString(R.string.ui_hero_hint), 12f, true,
            Color.WHITE).apply { setPadding(0, dp(3), 0, 0) })
        heroBottom.addView(hint, LinearLayout.LayoutParams(0, -2, 1f))
        val edit = txt(getString(R.string.edit_count), 12f, true,
            Color.rgb(34, 58, 40)).apply {
            gravity = Gravity.CENTER
            minHeight = dp(40)
            setPadding(dp(15), dp(9), dp(15), dp(9))
            background = round(lime, 30)
            isClickable = true
            isFocusable = true
            setOnClickListener { editMenu() }
        }
        heroBottom.addView(edit)
        hero.addView(heroBottom)
        heroFrame.addView(hero, FrameLayout.LayoutParams(-1, -2))
        body.addView(heroFrame, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(15)
        })

        val stats = row()
        stats.addView(statTile(getString(R.string.today), todayCount.toString(),
            getString(R.string.compared_yesterday, difference)),
            LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(7) })
        stats.addView(statTile(getString(R.string.all_time),
            java.text.NumberFormat.getIntegerInstance().format(total),
            getString(R.string.ui_total_accumulated)),
            LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(7) })
        body.addView(stats, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(15)
        })

        val chart = card()
        sectionLabel(chart, getString(R.string.today_hour_points), badge("24H", subtle, primary))
        if (hourly.isEmpty()) {
            val empty = column().apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(18), 0, dp(18))
            }
            empty.addView(txt("—", 28f, true, muted).apply { gravity = Gravity.CENTER })
            empty.addView(txt(getString(R.string.ui_activity_empty), 12f, false, muted).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(5), 0, 0)
            })
            chart.addView(empty)
        } else {
            val scroller = HorizontalScrollView(this).apply {
                isFillViewport = true
                isHorizontalScrollBarEnabled = hourly.size > 9
                overScrollMode = View.OVER_SCROLL_NEVER
            }
            scroller.addView(HourlyChart(this, hourly, isDark, true),
                FrameLayout.LayoutParams(dp((hourly.size * 39).coerceAtLeast(280)), dp(154)))
            chart.addView(scroller)
        }

        val events = store.events(project.id, date)
        val logCard = card()
        val logTitle = row()
        logTitle.addView(txt(getString(R.string.today_activity), 16f, true),
            LinearLayout.LayoutParams(0, -2, 1f))
        logTitle.addView(action(getString(R.string.edit_count), { editMenu() }))
        logTitle.addView(action(getString(R.string.delete_today), {
            StyledDialogs.confirm(this, getString(R.string.delete_today),
                getString(R.string.delete_today_warning)) { clearTodayData() }
        }), LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(7) })
        logCard.addView(logTitle, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(8)
        })

        if (events.isEmpty()) {
            val empty = column().apply {
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(22), dp(8), dp(22))
            }
            empty.addView(txt("✦", 24f, true, primary).apply { gravity = Gravity.CENTER })
            empty.addView(txt(getString(R.string.ui_activity_empty), 13f, false, muted).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(7), 0, 0)
            })
            logCard.addView(empty)
        } else {
            val fmt = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
            events.forEachIndexed { index, event ->
                val isBonus = event.kind == "bonus"
                val label = when (event.kind) {
                    "tap" -> getString(R.string.hour_log_tap)
                    "bonus" -> getString(R.string.hour_log_bonus)
                    "add" -> getString(R.string.hour_log_add)
                    "set" -> getString(R.string.hour_log_set)
                    else -> getString(R.string.hour_log_reset)
                }
                val record = row().apply { setPadding(0, dp(10), 0, dp(10)) }
                val marker = View(this).apply {
                    background = round(if (isBonus) lime else primary, 20)
                }
                record.addView(marker, LinearLayout.LayoutParams(dp(8), dp(8)).apply {
                    marginEnd = dp(12)
                })
                val details = column()
                details.addView(txt(label, 13f, true, if (isBonus) primary else fg))
                details.addView(txt(fmt.format(java.util.Date(event.at)) + "  ·  " +
                    getString(R.string.log_total, event.after), 11f, false, muted).apply {
                    setPadding(0, dp(3), 0, 0)
                })
                record.addView(details, LinearLayout.LayoutParams(0, -2, 1f))
                val deltaText = (if (event.delta >= 0) "+" else "") + event.delta
                record.addView(badge(deltaText,
                    if (isBonus) Color.rgb(239, 246, 218) else subtle,
                    if (isBonus) Color.rgb(70, 105, 44) else primary))
                logCard.addView(record)
                if (index != events.lastIndex) divider(logCard, 0, 0)
            }
        }
    }



    private fun showHistory() {
        try {
            showHistoryContent()
        } catch (error: Exception) {
            Log.e("TapCount", "History screen failed to render", error)
            body.removeAllViews()
            pageHeading(getString(R.string.history), getString(R.string.daily_history))
            val errorCard = card()
            errorCard.addView(txt(getString(R.string.history_load_failed), 14f, false, muted))
            addAction(errorCard, getString(R.string.history_retry), true) {
                render()
            }
        }
    }

    private fun showHistoryContent() {
        val project = store.activeProject()
        days = if (days == 30) 30 else 7
        if (historyEnd.isAfter(LocalDate.now())) historyEnd = LocalDate.now()
        val records = store.dayWindow(project.id, historyEnd, days)
        if (records.isEmpty()) {
            pageHeading(getString(R.string.history), getString(R.string.daily_history))
            val emptyCard = card()
            emptyCard.addView(txt(getString(R.string.history_empty), 14f, false, muted))
            return
        }
        val first = records.first().day
        val last = records.last().day
        pageHeading(getString(R.string.history), getString(R.string.daily_history))

        val selectorCard = card()
        val periodSelector = row().apply { setPadding(0,dp(3),0,dp(7)) }
        val seven = action(getString(R.string.recent_7), { days=7; render() }, days==7)
        val thirty = action(getString(R.string.recent_30), { days=30; render() }, days==30)
        periodSelector.addView(seven, LinearLayout.LayoutParams(0,-2,1f)
            .apply { rightMargin=dp(7) })
        periodSelector.addView(thirty, LinearLayout.LayoutParams(0,-2,1f))
        selectorCard.addView(periodSelector)
        val range = txt(getString(R.string.history_date_range,first,last), 13f, false, muted)
        range.gravity=Gravity.CENTER
        selectorCard.addView(range)

        val navigation=row().apply { setPadding(0,dp(6),0,dp(5)) }
        val prev=action("‹ "+getString(R.string.history_before), {
            historyEnd=historyEnd.minusDays(days.toLong()); render()
        })
        val jump=action(getString(R.string.history_jump), {
            StyledDialogs.input(this, getString(R.string.history_date_format),
                historyEnd.toString()) { typed ->
                val selected=try { LocalDate.parse(typed,DateTimeFormatter.ISO_LOCAL_DATE) }
                    catch (_: Exception) { null }
                if (selected == null || selected.isAfter(LocalDate.now())) {
                    toast(getString(R.string.history_bad_date)); false
                } else { historyEnd=selected; render(); true }
            }
        })
        val next=action(getString(R.string.history_after)+" ›", {
            historyEnd=historyEnd.plusDays(days.toLong()).coerceAtMost(LocalDate.now())
            render()
        })
        next.isEnabled=historyEnd.isBefore(LocalDate.now())
        next.alpha=if (next.isEnabled) 1f else 0.4f
        navigation.addView(prev,LinearLayout.LayoutParams(0,-2,1f)
            .apply { rightMargin=dp(6) })
        navigation.addView(jump,LinearLayout.LayoutParams(0,-2,1.1f)
            .apply { rightMargin=dp(6) })
        navigation.addView(next,LinearLayout.LayoutParams(0,-2,1f))
        selectorCard.addView(navigation)
        selectorCard.addView(BarChart(this,records,isDark))

        val listCard=card()
        listCard.addView(txt(getString(R.string.daily_history),16f,true))
        for (pair in records.reversed().chunked(2)) {
            val r=row().apply { setPadding(0,dp(2),0,dp(2)) }
            for ((index,record) in pair.withIndex()) {
                val item=row().apply {
                    setPadding(dp(11),dp(10),dp(11),dp(10))
                    background=round(subtle,12)
                }
                item.addView(txt(record.day,11f,false,muted),
                    LinearLayout.LayoutParams(0,-2,1f))
                item.addView(txt(record.count.toString(),14f,true))
                item.setOnClickListener { showDayDetails(project.id,record.day) }
                r.addView(item,LinearLayout.LayoutParams(0,-2,1f)
                    .apply { if(index==0) rightMargin=dp(8) })
            }
            if (pair.size==1) r.addView(View(this),
                LinearLayout.LayoutParams(0,dp(1),1f))
            listCard.addView(r)
        }
    }

    private fun showDayDetails(projectId: Long, date: String) {
        val events = store.events(projectId, date)
        val dayTotal = store.dailyCount(projectId, date)
        val eventDetails = if (events.isEmpty()) getString(R.string.no_records)
        else events.joinToString("\n") { event ->
            val time = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault())
                .format(java.util.Date(event.at))
            val kind = when (event.kind) {
                "tap" -> getString(R.string.log_tap)
                "bonus" -> getString(R.string.bonus_title)
                "add" -> getString(R.string.log_add)
                "set" -> getString(R.string.log_set)
                else -> getString(R.string.log_reset)
            }
            time + "  " + kind + "  " +
                (if (event.delta >= 0) "+" else "") + event.delta + "  → " + event.after
        }
        val activity = getString(R.string.history_day_total, dayTotal) +
            "\n\n" + eventDetails
        StyledDialogs.dayDetails(this, getString(R.string.activity_history, date),
            store.hourly(projectId, date), activity)
    }

    private fun askName(title: String, initial: String = "", onAccept: (String) -> Unit) {
        StyledDialogs.input(this,title,initial) { name ->
            if (name.isEmpty()) { toast(getString(R.string.empty_name)); false }
            else { onAccept(name); true }
        }
    }


    private fun showProjects() {
        val active = store.activeProject()
        val allProjects = store.projects()
        val folders = store.folders()

        pageHeading(getString(R.string.projects), getString(R.string.tap_to_activate))

        val activeHero = FrameLayout(this).apply {
            background = gradient(heroStart, heroEnd, 26)
            clipToOutline = true
        }
        val content = column().apply { setPadding(dp(21), dp(19), dp(21), dp(19)) }
        content.addView(badge(getString(R.string.ui_current_project),
            Color.argb(35, 255, 255, 255), lime))
        content.addView(txt(active.name, 23f, true, Color.WHITE).apply {
            setPadding(0, dp(12), 0, dp(5))
        })
        val currentRow = row()
        currentRow.addView(txt(active.count.toString(), 32f, true, lime).apply {
            includeFontPadding = false
        }, LinearLayout.LayoutParams(0, -2, 1f))
        currentRow.addView(txt(getString(R.string.current_count), 11f, false,
            Color.rgb(206, 224, 205)))
        content.addView(currentRow)
        activeHero.addView(content, FrameLayout.LayoutParams(-1, -2))
        body.addView(activeHero, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(16)
        })

        val folderAction = row()
        folderAction.addView(txt(getString(R.string.ui_project_library), 16f, true, fg),
            LinearLayout.LayoutParams(0, -2, 1f))
        folderAction.addView(action("+ " + getString(R.string.new_folder), {
            askName(getString(R.string.folder_name)) { name ->
                store.addFolder(name)
                render()
            }
        }, true))
        body.addView(folderAction, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(13)
        })

        folders.forEach { folder ->
            val projectsInFolder = allProjects.filter { it.folderId == folder.id }
            val group = card()
            val titleRow = row()
            titleRow.addView(txt(folder.name, 17f, true, fg),
                LinearLayout.LayoutParams(0, -2, 1f))
            titleRow.addView(badge(getString(R.string.ui_project_count, projectsInFolder.size),
                subtle, muted))
            group.addView(titleRow, LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(10)
            })

            projectsInFolder.forEachIndexed { index, project ->
                val isActive = project.id == active.id
                val item = row().apply {
                    setPadding(dp(11), dp(11), dp(11), dp(11))
                    background = round(if (isActive) subtle else surface, 17)
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        store.setActive(project.id)
                        Shortcuts.refresh(applicationContext, store.activeProject().count)
                        Feedback.refreshPersistent(applicationContext, store.activeProject().count)
                        page = 0
                        render()
                    }
                    setOnLongClickListener {
                        askName(getString(R.string.rename), project.name) { name ->
                            store.renameProject(project.id, name)
                            render()
                        }
                        true
                    }
                }
                val initial = txt(project.name.take(1), 15f, true,
                    if (isActive) Color.WHITE else primary).apply {
                    gravity = Gravity.CENTER
                    background = round(if (isActive) primary else subtle, 13)
                }
                item.addView(initial, LinearLayout.LayoutParams(dp(40), dp(40)).apply {
                    marginEnd = dp(11)
                })
                val info = column()
                info.addView(txt(project.name, 14f, true, fg))
                info.addView(txt(if (isActive) getString(R.string.ui_current_project)
                    else getString(R.string.tap_to_activate), 10f, false, muted).apply {
                    setPadding(0, dp(3), 0, 0)
                })
                item.addView(info, LinearLayout.LayoutParams(0, -2, 1f))
                item.addView(txt(project.count.toString(), 18f, true,
                    if (isActive) primary else fg))
                if (isActive) {
                    item.addView(txt("✓", 14f, true, primary).apply {
                        setPadding(dp(9), 0, dp(1), 0)
                    })
                }
                group.addView(item)
                if (index != projectsInFolder.lastIndex) divider(group, 5, 5)
            }

            addAction(group, "+ " + getString(R.string.new_project)) {
                askName(getString(R.string.project_name)) { name ->
                    val id = store.addProject(name, folder.id)
                    store.setActive(id)
                    Shortcuts.refresh(applicationContext, 0)
                    Feedback.refreshPersistent(applicationContext, 0)
                    page = 0
                    render()
                }
            }
        }
    }

    private fun clearTodayData() {
        try {
            val p = store.clearTodayActive()
            Shortcuts.refresh(applicationContext, p.count)
            Feedback.refreshPersistent(applicationContext, p.count)
            render()
            toast(getString(R.string.today_deleted))
        } catch (e: Exception) {
            toast(e.message ?: getString(R.string.backup_failed))
        }
    }

    private fun clearEverything() {
        try {
            val p = store.resetAllData()
            getSystemService(NotificationManager::class.java).cancelAll()
            Shortcuts.refresh(applicationContext, p.count)
            Feedback.refreshPersistent(applicationContext, p.count)
            days = 7
            historyEnd = LocalDate.now()
            page = 0
            intent?.removeExtra("open_settings")
            // Delay theme/language recreation until confirmation dialog has closed.
            window.decorView.post { recreate() }
            toast(getString(R.string.all_data_deleted))
        } catch (e: Exception) {
            toast(e.message ?: getString(R.string.backup_failed))
        }
    }

    private fun editMenu() {
        val labels = arrayOf(getString(R.string.add_amount),
            getString(R.string.subtract_amount),getString(R.string.set_count),
            getString(R.string.reset_count))
        StyledDialogs.options(this,getString(R.string.edit_count),labels) { option ->
            when (option) {
                0 -> askNumber(labels[0], "add")
                1 -> askNumber(labels[1], "subtract")
                2 -> askNumber(labels[2], "set")
                3 -> StyledDialogs.confirm(this,getString(R.string.reset_count),
                    getString(R.string.confirm_reset)) { commitCount("reset",0) }
            }
        }
    }

    private fun askNumber(title: String, kind: String) {
        StyledDialogs.input(this,title,numeric=true) { typed ->
            val value = typed.toLongOrNull()
            if (value == null || value < 0L || value > 1_000_000_000L) {
                toast(getString(R.string.invalid_number)); false
            } else {
                commitCount(if (kind=="subtract") "add" else kind,
                    if (kind=="subtract") -value.toInt() else value.toInt())
                true
            }
        }
    }

    private fun askSettingNumber(titleId: Int, key: String,
                                 min: Int, max: Int, fallback: Int) {
        val current = getSharedPreferences("tapcount", Context.MODE_PRIVATE)
            .getInt(key,fallback)
        StyledDialogs.input(this,getString(titleId),current.toString(),numeric=true) { typed ->
            val value = typed.toIntOrNull()
            if (value == null || value !in min..max) {
                toast(getString(R.string.range_error,min,max))
                false
            } else {
                UiPrefs.setInt(this,key,value)
                render()
                true
            }
        }
    }

    private fun commitCount(kind: String, value: Int) {
        try {
            val p = store.adjustActive(kind, value)
            Shortcuts.refresh(applicationContext, p.count)
            Feedback.refreshPersistent(applicationContext, p.count)
            Feedback.countAdjusted(applicationContext)
            render()
        } catch (e: Exception) { toast(e.message ?: getString(R.string.invalid_number)) }
    }


    private fun switchLine(parent: LinearLayout, title: String, checked: Boolean,
                           onToggle: (Boolean) -> Unit) {
        val r = row().apply {
            setPadding(dp(5), dp(10), dp(2), dp(10))
            minimumHeight = dp(52)
        }
        r.addView(txt(title, 14f, false, fg),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        val thumbColors = intArrayOf(primary, if (isDark) Color.rgb(101, 119, 104)
            else Color.rgb(213, 220, 210))
        val trackColors = intArrayOf(
            if (isDark) Color.rgb(104, 137, 94) else Color.rgb(195, 220, 161),
            if (isDark) Color.rgb(62, 76, 65) else Color.rgb(224, 229, 220)
        )
        val sw = Switch(this).apply {
            isChecked = checked
            thumbTintList = ColorStateList(states, thumbColors)
            trackTintList = ColorStateList(states, trackColors)
            setOnCheckedChangeListener { button, enabled ->
                Feedback.uiTap(button.context, durationMs = 32L, amplitude = 180,
                    force = title == getString(R.string.vibration))
                onToggle(enabled)
            }
        }
        r.addView(sw)
        parent.addView(r)
        divider(parent, 0, 0)
    }

    private fun notificationAvailable(): Boolean {
        val manager = getSystemService(NotificationManager::class.java)
        return manager.areNotificationsEnabled()
    }

    private fun selectNotificationEntry() {
        if (!notificationAvailable()) {
            StyledDialogs.message(this,getString(R.string.notification_mode),
                getString(R.string.notification_mode_disabled))
            return
        }
        // Notification-only mode must have a persistent, tappable way back
        // to the management screen even with transient feedback disabled.
        UiPrefs.setBool(this,"persistent_notification",true)
        UiPrefs.setText(this,"entry_mode","notification")
        getSharedPreferences("tapcount",Context.MODE_PRIVATE).edit()
            .putLong("last_launch_elapsed",0L).apply()
        Feedback.refreshPersistent(applicationContext,store.activeProject().count)
        render()
    }

    private fun choose(title: String, labels: Array<String>,
                       values: Array<String>, key: String) {
        StyledDialogs.options(this,title,labels) { index ->
            val selected = values[index]
            if (key=="entry_mode" && selected=="notification") {
                if (Build.VERSION.SDK_INT>=33 &&
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                        PackageManager.PERMISSION_GRANTED) {
                    pendingNotificationEntry=true
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS),101)
                } else {
                    selectNotificationEntry()
                }
            } else {
                UiPrefs.setText(this,key,selected)
                if (key=="entry_mode") {
                    getSharedPreferences("tapcount",Context.MODE_PRIVATE).edit()
                        .putLong("last_launch_elapsed",0L).apply()
                }
                if (key=="theme" || key=="language") recreate() else render()
            }
        }
    }

    private fun showSettings() {
        pageHeading(getString(R.string.settings), getString(R.string.ui_settings_subtitle))
        val p = store.activeProject()

        val counting = card()
        counting.addView(txt(getString(R.string.counting_settings), 17f, true))
        val tapIncrement = UiPrefs.int(this, "tap_increment", 1).coerceIn(1, 100000)
        line(counting, getString(R.string.tap_increment),
            getString(R.string.tap_increment_value, tapIncrement)) {
            askSettingNumber(R.string.tap_increment, "tap_increment", 1, 100000, 1)
        }
        counting.addView(txt(getString(R.string.tap_increment_desc), 12f, false, muted))

        val feedback = card()
        feedback.addView(txt(getString(R.string.feedback), 17f, true))
        switchLine(feedback, getString(R.string.vibration), UiPrefs.bool(this, "vibration", true)) {
            UiPrefs.setBool(this, "vibration", it)
        }
        switchLine(feedback, getString(R.string.sound), UiPrefs.bool(this, "sound")) {
            UiPrefs.setBool(this, "sound", it)
        }
        switchLine(feedback, getString(R.string.notification), UiPrefs.bool(this, "notification", true)) {
            UiPrefs.setBool(this, "notification", it)
            if (it && Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 100)
            }
        }
        switchLine(feedback, getString(R.string.auto_reset), p.resetDaily) {
            store.setDailyReset(p.id, it)
        }
        feedback.addView(txt(getString(R.string.auto_reset_desc), 12f, false, muted))
        switchLine(feedback,getString(R.string.persistent_notification),
            UiPrefs.bool(this,"persistent_notification",true)) {
            if (!it && UiPrefs.text(this,"entry_mode","open")=="notification") {
                toast(getString(R.string.notification_mode_requires_persistent))
                render()
            } else {
                UiPrefs.setBool(this,"persistent_notification",it)
                Feedback.refreshPersistent(applicationContext,store.activeProject().count)
                if (it && Build.VERSION.SDK_INT >= 33 &&
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                        PackageManager.PERMISSION_GRANTED)
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS),100)
            }
        }

        val mode = card()
        mode.addView(txt(getString(R.string.entry_settings),17f,true))
        val entryMode = UiPrefs.text(this,"entry_mode","open")
        val entryLabel = when (entryMode) {
            "double" -> R.string.double_mode
            "periodic" -> R.string.periodic_mode
            "notification" -> R.string.notification_mode
            else -> R.string.open_mode
        }
        line(mode,getString(R.string.entry_mode), getString(entryLabel)) {
            choose(getString(R.string.entry_mode),
                arrayOf(getString(R.string.open_mode),
                    getString(R.string.double_mode),
                    getString(R.string.periodic_mode),
                    getString(R.string.notification_mode)),
                arrayOf("open","double","periodic","notification"),"entry_mode")
        }
        if (entryMode=="double") {
            line(mode,getString(R.string.entry_interval),
                getString(R.string.seconds_unit,UiPrefs.int(this,"entry_interval_seconds",5))) {
                askSettingNumber(R.string.entry_interval,"entry_interval_seconds",1,60,5)
            }
        } else if (entryMode=="periodic") {
            line(mode,getString(R.string.periodic_interval),
                getString(R.string.taps_unit,UiPrefs.int(this,"periodic_interval",10))) {
                askSettingNumber(R.string.periodic_interval,"periodic_interval",2,1000,10)
            }
        }
        mode.addView(txt(getString(R.string.periodic_explainer),12f,false,muted))

        val bonus = card()
        bonus.addView(txt(getString(R.string.bonus_settings),17f,true))
        switchLine(bonus,getString(R.string.bonus_enabled),
            UiPrefs.bool(this,"bonus_enabled",false)) {
            UiPrefs.setBool(this,"bonus_enabled",it)
            render()
        }
        if (UiPrefs.bool(this,"bonus_enabled",false)) {
            line(bonus,getString(R.string.bonus_pity),
                getString(R.string.taps_unit,UiPrefs.int(this,"bonus_pity",10))) {
                askSettingNumber(R.string.bonus_pity,"bonus_pity",1,1000,10)
            }
            line(bonus,getString(R.string.bonus_amount),
                "+"+UiPrefs.int(this,"bonus_amount",10)) {
                askSettingNumber(R.string.bonus_amount,"bonus_amount",2,100000,10)
            }
            bonus.addView(txt(getString(R.string.bonus_description),12f,false,muted))
        }

        val appearance = card()
        appearance.addView(txt(getString(R.string.appearance), 17f, true))
        line(appearance, getString(R.string.theme), UiPrefs.text(this, "theme")) {
            choose(getString(R.string.theme),
                arrayOf(getString(R.string.system), getString(R.string.light), getString(R.string.dark)),
                arrayOf("system", "light", "dark"), "theme")
        }
        line(appearance, getString(R.string.language), UiPrefs.text(this, "language")) {
            choose(getString(R.string.language),
                arrayOf(getString(R.string.system), getString(R.string.chinese), getString(R.string.english)),
                arrayOf("system", "zh", "en"), "language")
        }

        // The widget is the recommended default numeric desktop button.
        // Android launchers must still ask the user to place it.
        val shortcut = card()
        shortcut.addView(txt(getString(R.string.shortcut), 17f, true))
        shortcut.addView(space(9))
        shortcut.addView(txt(getString(R.string.widget_explainer), 12f, false, muted))
        addAction(shortcut, getString(R.string.pin_widget), true) {
            val manager = getSystemService(AppWidgetManager::class.java)
            if (manager.isRequestPinAppWidgetSupported) {
                val component = ComponentName(this, TapWidgetProvider::class.java)
                try {
                    val accepted = manager.requestPinAppWidget(component, null, null)
                    toast(getString(if (accepted) R.string.widget_requested
                        else R.string.widget_manual))
                } catch (_: Exception) {
                    toast(getString(R.string.widget_manual))
                }
            } else {
                toast(getString(R.string.widget_manual))
            }
        }
        shortcut.addView(space(14))
        shortcut.addView(txt(getString(R.string.legacy_shortcut_label), 13f, true, muted))
        shortcut.addView(space(5))
        shortcut.addView(txt(getString(R.string.shortcut_explainer), 12f, false, muted))
        addAction(shortcut, getString(R.string.pin_shortcut)) {
            val ok = Shortcuts.pin(this, store.activeProject().count)
            toast(getString(if (ok) R.string.shortcut_requested else R.string.shortcut_unsupported))
        }
        addAction(shortcut, getString(R.string.refresh_shortcut)) {
            Shortcuts.refresh(applicationContext, store.activeProject().count)
            TapWidgetProvider.refresh(applicationContext, store.activeProject().count)
            toast(getString(R.string.shortcut_refreshing))
        }

        val data = card()
        data.addView(txt(getString(R.string.daily_history), 17f, true))
        addAction(data, getString(R.string.export_backup)) {
            val i = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/json"
                putExtra(Intent.EXTRA_TITLE, "tapcount-backup.json")
            }
            startActivityForResult(i, 201)
        }
        addAction(data,getString(R.string.import_backup)) {
            StyledDialogs.confirm(this,getString(R.string.import_backup),
                getString(R.string.import_warning)) {
                val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "application/json"
                }
                startActivityForResult(i,202)
            }
        }
        addAction(data, getString(R.string.clear_all_data)) {
            StyledDialogs.confirm(this, getString(R.string.clear_all_data),
                getString(R.string.clear_all_warning)) { clearEverything() }
        }

        val update = card()
        update.addView(txt(getString(R.string.updates), 17f, true))
        line(update, getString(R.string.version_label, BuildConfig.VERSION_NAME), "")
        addAction(update, getString(R.string.check_update)) { checkForUpdates() }
        addAction(update, getString(R.string.open_releases)) { openReleases() }
    }

    @Deprecated("Activity result API is sufficient for this small standalone app")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data?.data == null) return
        try {
            val uri = data.data!!
            when (requestCode) {
                201 -> {
                    val stream = contentResolver.openOutputStream(uri) ?: error("No output stream")
                    stream.bufferedWriter(Charsets.UTF_8).use { it.write(store.exportJson()) }
                    toast(getString(R.string.backup_success))
                }
                202 -> {
                    val stream = contentResolver.openInputStream(uri) ?: error("No input stream")
                    val json = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    store.importJson(json)
                    Shortcuts.refresh(applicationContext, store.activeProject().count)
                    Feedback.refreshPersistent(applicationContext, store.activeProject().count)
                    page = 0
                    render()
                    toast(getString(R.string.import_success))
                }
            }
        } catch (ex: Exception) {
            toast(getString(R.string.backup_failed))
        }
    }

    private fun newer(remote: String, local: String): Boolean {
        val a = remote.removePrefix("v").split(".").map { it.toIntOrNull() ?: 0 }
        val b = local.removePrefix("v").split(".").map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    private fun openReleases() {
        startActivity(Intent(Intent.ACTION_VIEW,
            Uri.parse("https://github.com/XiaoyuZhuang/TapCount/releases/latest")))
    }

    /**
     * Run one lightweight check on the first foreground entry of each local calendar day.
     * The date is committed before the network request, so timeouts and other failures
     * never cause repeated requests during the same day.
     */
    private fun checkAutomaticUpdateOncePerDay() {
        if (!this::store.isInitialized || isFinishing || isDestroyed) return

        val today = LocalDate.now().toString()
        if (automaticUpdateAttemptedDate == today) return

        val prefs = getSharedPreferences("tapcount", Context.MODE_PRIVATE)
        if (prefs.getString("auto_update_last_check_date", null) == today) {
            automaticUpdateAttemptedDate = today
            return
        }

        // Persist before starting the request: failure is still today's single attempt.
        if (!prefs.edit().putString("auto_update_last_check_date", today).commit()) {
            Log.w("TapCount", "Automatic update check skipped: unable to save daily attempt")
            automaticUpdateAttemptedDate = today
            return
        }
        automaticUpdateAttemptedDate = today

        Thread {
            var conn: HttpURLConnection? = null
            try {
                conn = URL("https://api.github.com/repos/XiaoyuZhuang/TapCount/releases/latest")
                    .openConnection() as HttpURLConnection
                conn.connectTimeout = 5000
                conn.readTimeout = 5000
                conn.setRequestProperty("Accept", "application/vnd.github+json")
                conn.setRequestProperty("User-Agent", "TapCount-Android")

                if (conn.responseCode != 200) error("HTTP " + conn.responseCode)
                val result = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                val tag = result.getString("tag_name")
                if (newer(tag, BuildConfig.VERSION_NAME)) {
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed) {
                            pendingAutomaticUpdateTag = tag
                            showPendingAutomaticUpdatePrompt()
                        }
                    }
                }
            } catch (error: Exception) {
                // Intentionally silent to the user and never retried until the next day.
                Log.i("TapCount", "Automatic update check failed; no retry today", error)
            } finally {
                conn?.disconnect()
            }
        }.start()
    }

    private fun showPendingAutomaticUpdatePrompt() {
        val tag = pendingAutomaticUpdateTag ?: return
        if (automaticUpdateDialogVisible || isFinishing || isDestroyed || !hasWindowFocus()) return

        pendingAutomaticUpdateTag = null
        automaticUpdateDialogVisible = true
        AlertDialog.Builder(this)
            .setTitle(R.string.auto_update_title)
            .setMessage(getString(R.string.auto_update_message, tag))
            .setPositiveButton(R.string.auto_update_positive) { _, _ ->
                openReleases()
            }
            .setNegativeButton(R.string.auto_update_negative) { dialog, _ ->
                dialog.dismiss()
            }
            .setOnDismissListener {
                automaticUpdateDialogVisible = false
            }
            .show()
    }

    private fun checkForUpdates() {
        toast(getString(R.string.checking))
        Thread {
            try {
                val conn = URL("https://api.github.com/repos/XiaoyuZhuang/TapCount/releases/latest")
                    .openConnection() as HttpURLConnection
                conn.connectTimeout = 7000
                conn.readTimeout = 7000
                conn.setRequestProperty("Accept", "application/vnd.github+json")
                conn.setRequestProperty("User-Agent", "TapCount-Android")
                try {
                    if (conn.responseCode != 200) error("HTTP " + conn.responseCode)
                    val result = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                    val tag = result.getString("tag_name")
                    runOnUiThread {
                        if (newer(tag, BuildConfig.VERSION_NAME)) {
                            toast(getString(R.string.new_version))
                            openReleases()
                        } else toast(getString(R.string.up_to_date))
                    }
                } finally { conn.disconnect() }
            } catch (_: Exception) {
                runOnUiThread {
                    StyledDialogs.confirm(this,getString(R.string.check_update),
                        getString(R.string.update_failed)) { openReleases() }
                }
            }
        }.start()
    }
}
