package com.xiaoyuzhuang.tapcount

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.widget.Toast

object Feedback {
    private const val TOTAL = "tapcount_total_v1"
    private const val TOTAL_ID = 501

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

    fun refreshPersistent(ctx: Context, count: Int) {
        // A launcher widget can display the count even without notification permission.
        TapWidgetProvider.refresh(ctx, count)
        if (!canNotify(ctx)) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (!UiPrefs.bool(ctx, "persistent_notification", true)) {
            nm.cancel(TOTAL_ID)
            return
        }
        nm.createNotificationChannel(NotificationChannel(TOTAL,
            ctx.getString(R.string.total_channel), NotificationManager.IMPORTANCE_LOW).apply {
            setSound(null, null); enableVibration(false); setShowBadge(false)
        })
        val n = Notification.Builder(ctx, TOTAL)
            .setSmallIcon(android.R.drawable.ic_input_add)
            .setContentTitle(ctx.getString(R.string.app_name))
            .setContentText(ctx.getString(R.string.persistent_count, count))
            .setOngoing(true).setOnlyAlertOnce(true)
            .setContentIntent(homeIntent(ctx))
            .setCategory(Notification.CATEGORY_STATUS)
            .build()
        nm.notify(TOTAL_ID, n)
    }

    fun counted(ctx: Context, result: TapOutcome) {
        val rewarded = result.rewarded
        if (UiPrefs.bool(ctx, "vibration", true)) {
            try {
                val vibrator = if (Build.VERSION.SDK_INT >= 31)
                    ctx.getSystemService(VibratorManager::class.java).defaultVibrator
                else {
                    @Suppress("DEPRECATION")
                    (ctx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator)
                }
                if (vibrator.hasVibrator()) {
                    val effect = if (rewarded)
                        // Two distinct pulses: vibrate 100 ms, pause 180 ms, vibrate 100 ms.
                        VibrationEffect.createWaveform(longArrayOf(0L, 100L, 180L, 100L), -1)
                    else VibrationEffect.createOneShot(60L, VibrationEffect.DEFAULT_AMPLITUDE)
                    vibrator.vibrate(effect)
                }
            } catch (_: Exception) {}
        }
        if (UiPrefs.bool(ctx, "sound", false)) {
            try {
                val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 65)
                tone.startTone(if (rewarded) ToneGenerator.TONE_PROP_ACK
                    else ToneGenerator.TONE_PROP_BEEP, if (rewarded) 210 else 90)
                Handler(Looper.getMainLooper()).postDelayed({ tone.release() }, 350)
            } catch (_: Exception) {}
        }
        try { refreshPersistent(ctx, result.project.count) } catch (_: Exception) {}
        if (!rewarded && !UiPrefs.bool(ctx, "notification", true)) return
        // Use a system text toast so launcher and widget taps also get brief feedback,
        // without posting a heads-up notification or requiring notification permission.
        val text = if (rewarded)
            ctx.getString(R.string.bonus_notification, result.points, result.project.count)
        else ctx.getString(R.string.count_added, result.project.count)
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(ctx.applicationContext, text,
                if (rewarded) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
        }
    }
}
