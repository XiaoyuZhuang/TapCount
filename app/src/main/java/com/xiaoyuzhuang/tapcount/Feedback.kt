package com.xiaoyuzhuang.tapcount

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.Toast
import kotlin.math.abs

object Feedback {
    private const val TOTAL = "tapcount_total_v1"
    private const val TOTAL_ID = 502
    private const val LEGACY_TOTAL_ID = 501

    /** The ongoing notification opens the home page, including an existing Activity. */
    private fun homeIntent(ctx: Context): PendingIntent {
        val intent = Intent(ctx, MainActivity::class.java).apply {
            putExtra("open_home", true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        return PendingIntent.getActivity(
            ctx, 701, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun canNotify(ctx: Context) =
        Build.VERSION.SDK_INT < 33 ||
        ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    private fun deviceVibrator(ctx: Context): Vibrator? = try {
        val manager = if (Build.VERSION.SDK_INT >= 31)
            ctx.getSystemService(VibratorManager::class.java) else null
        manager?.defaultVibrator
            ?: (ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)
    } catch (error: Exception) {
        Log.w("TapCount", "Unable to access device vibrator", error)
        null
    }

    private fun playVibration(ctx: Context, effect: VibrationEffect, force: Boolean = false) {
        if (!force && !UiPrefs.bool(ctx, "vibration", true)) return
        try {
            val vibrator = deviceVibrator(ctx)
            if (vibrator?.hasVibrator() == true) {
                vibrator.vibrate(effect)
            } else {
                Log.w("TapCount", "Vibration requested but no vibrator is available")
            }
        } catch (error: Exception) {
            Log.w("TapCount", "Vibration feedback failed", error)
        }
    }

    /** Short tactile pulse for tabs, buttons, project rows and other UI controls. */
    fun uiTap(
        ctx: Context,
        durationMs: Long = 26L,
        amplitude: Int = 160,
        force: Boolean = false
    ) {
        val duration = durationMs.coerceIn(12L, 100L)
        val level = if (amplitude == VibrationEffect.DEFAULT_AMPLITUDE)
            VibrationEffect.DEFAULT_AMPLITUDE else amplitude.coerceIn(1, 255)
        playVibration(ctx, VibrationEffect.createOneShot(duration, level), force)
    }

    /** Add tactile feedback to all clickable controls in the currently rendered page. */
    fun attachUiHaptics(root: View) {
        val slop = ViewConfiguration.get(root.context).scaledTouchSlop

        fun attach(view: View) {
            // Switches are handled by their checked-change listener so enabling the
            // vibration preference itself can also produce a first pulse.
            if (view !is CompoundButton && (view.isClickable || view.isLongClickable)) {
                var downX = 0f
                var downY = 0f
                var tracking = false
                view.setOnTouchListener { target, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            downX = event.x
                            downY = event.y
                            tracking = true
                        }
                        MotionEvent.ACTION_UP -> {
                            if (tracking && target.isEnabled &&
                                abs(event.x - downX) <= slop &&
                                abs(event.y - downY) <= slop) {
                                uiTap(target.context)
                            }
                            tracking = false
                        }
                        MotionEvent.ACTION_CANCEL -> tracking = false
                    }
                    // Preserve the view's original click, long-click and accessibility behavior.
                    false
                }
            }
            if (view is ViewGroup) {
                for (index in 0 until view.childCount) attach(view.getChildAt(index))
            }
        }

        attach(root)
    }

    /** Stronger confirmation pulse for manual count adjustments. */
    fun countAdjusted(ctx: Context) {
        uiTap(ctx, durationMs = 48L, amplitude = 190)
    }

    fun refreshPersistent(ctx: Context, count: Int) {
        // Keep the launcher widget refreshed even when notification permission is absent.
        TapWidgetProvider.refresh(ctx, count)
        val nm = ctx.getSystemService(NotificationManager::class.java)

        // Remove the old notification object so Android cannot keep showing its cached icon.
        nm.cancel(LEGACY_TOTAL_ID)
        if (!canNotify(ctx)) return

        if (!UiPrefs.bool(ctx, "persistent_notification", true)) {
            nm.cancel(TOTAL_ID)
            return
        }
        nm.createNotificationChannel(NotificationChannel(TOTAL,
            ctx.getString(R.string.total_channel), NotificationManager.IMPORTANCE_LOW).apply {
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        })
        val n = Notification.Builder(ctx, TOTAL)
            .setSmallIcon(R.drawable.ic_stat_tapcount)
            .setLargeIcon(Icon.createWithResource(ctx, R.mipmap.ic_launcher))
            .setColor(Color.rgb(43, 91, 66))
            .setContentTitle(ctx.getString(R.string.app_name))
            .setContentText(ctx.getString(R.string.persistent_count, count))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(homeIntent(ctx))
            .setCategory(Notification.CATEGORY_STATUS)
            .build()
        nm.notify(TOTAL_ID, n)
    }

    fun counted(ctx: Context, result: TapOutcome) {
        val rewarded = result.rewarded
        val effect = if (rewarded) {
            // Two distinct pulses for a reward.
            VibrationEffect.createWaveform(
                longArrayOf(0L, 100L, 150L, 100L),
                intArrayOf(0, 220, 0, 220),
                -1
            )
        } else {
            VibrationEffect.createOneShot(72L, VibrationEffect.DEFAULT_AMPLITUDE)
        }
        playVibration(ctx, effect)

        if (UiPrefs.bool(ctx, "sound", false)) {
            try {
                val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 65)
                tone.startTone(if (rewarded) ToneGenerator.TONE_PROP_ACK
                    else ToneGenerator.TONE_PROP_BEEP, if (rewarded) 210 else 90)
                Handler(Looper.getMainLooper()).postDelayed({ tone.release() }, 350)
            } catch (error: Exception) {
                Log.w("TapCount", "Sound feedback failed", error)
            }
        }
        try {
            refreshPersistent(ctx, result.project.count)
        } catch (error: Exception) {
            Log.w("TapCount", "Persistent notification refresh failed", error)
        }
        if (!rewarded && !UiPrefs.bool(ctx, "notification", true)) return

        // Use a system text toast so launcher and widget taps also get brief feedback,
        // without posting a heads-up notification or requiring notification permission.
        val text = if (rewarded)
            ctx.getString(R.string.bonus_notification, result.points, result.project.count)
        else ctx.getString(R.string.count_added, result.points, result.project.count)
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(ctx.applicationContext, text,
                if (rewarded) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
        }
    }
}
