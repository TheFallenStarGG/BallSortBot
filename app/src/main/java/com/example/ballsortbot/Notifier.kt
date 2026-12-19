package com.example.ballsortbot

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build

object Notifier {
    const val CHANNEL_STATUS = "bot_status"
    const val CHANNEL_ALERT = "bot_alert"
    const val ID_STATUS = 4101
    const val ID_ALERT = 4102

    fun ensureChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val status = NotificationChannel(CHANNEL_STATUS, "Nova is playing", NotificationManager.IMPORTANCE_LOW)
        status.setShowBadge(false)
        nm.createNotificationChannel(status)
        val alert = NotificationChannel(CHANNEL_ALERT, "Nova needs you", NotificationManager.IMPORTANCE_HIGH)
        nm.createNotificationChannel(alert)
    }

    fun allowed(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        return ctx.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
    }

    private fun openApp(ctx: Context): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java)
        return PendingIntent.getActivity(
            ctx, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun serviceAction(ctx: Context, act: String, code: Int): PendingIntent {
        val i = Intent(ctx, BotForegroundService::class.java)
        i.action = act
        return PendingIntent.getService(
            ctx, code, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun act(ctx: Context, label: String, act: String, code: Int): Notification.Action {
        val icon = Icon.createWithResource(ctx, R.drawable.ic_star_notify)
        return Notification.Action.Builder(icon, label, serviceAction(ctx, act, code)).build()
    }

    fun status(ctx: Context, text: String): Notification {
        val b = Notification.Builder(ctx, CHANNEL_STATUS)
            .setSmallIcon(R.drawable.ic_star_notify)
            .setColor(0xFFFFB02E.toInt())
            .setContentTitle("BallSort Bot")
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp(ctx))
            .addAction(act(ctx, "SOLVE", BotForegroundService.ACTION_SOLVE, 1))
            .addAction(act(ctx, "AUTO", BotForegroundService.ACTION_AUTO, 2))
            .addAction(act(ctx, "STOP", BotForegroundService.ACTION_STOP, 3))
        if (Build.VERSION.SDK_INT >= 31) {
            b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }
        return b.build()
    }

    fun alert(ctx: Context, title: String, text: String) {
        if (!allowed(ctx)) return
        ensureChannels(ctx)
        val n = Notification.Builder(ctx, CHANNEL_ALERT)
            .setSmallIcon(R.drawable.ic_star_notify)
            .setColor(0xFFFF5C7A.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(openApp(ctx))
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(ID_ALERT, n)
    }

    fun updateStatus(ctx: Context, text: String) {
        if (!allowed(ctx)) return
        ctx.getSystemService(NotificationManager::class.java).notify(ID_STATUS, status(ctx, text))
    }
}
