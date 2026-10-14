package com.gahmed.candletimer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import java.time.Instant

object Notifier {

    const val CHANNEL_ALERTS = "candle_alerts"
    const val CHANNEL_COUNTDOWN = "countdown"

    const val ID_ONGOING = 1
    private const val TAG_ALERT = "alert"

    /** Alerts tidy themselves away a few minutes after the candle has closed. */
    private const val KEEP_AFTER_CLOSE_MS = 5 * 60_000L

    fun manager(context: Context): NotificationManager = context.systemService<NotificationManager>()

    fun ensureChannels(context: Context) {
        val nm = manager(context)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ALERTS, "Candle close alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "A pop-up with sound shortly before a candle closes"
                enableVibration(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_COUNTDOWN, "Always-on countdown", NotificationManager.IMPORTANCE_LOW).apply {
                description = "The permanent notification with live candle countdowns"
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        )
    }

    fun notificationsAllowed(context: Context): Boolean {
        val nm = manager(context)
        if (!nm.areNotificationsEnabled()) return false
        val channel = nm.getNotificationChannel(CHANNEL_ALERTS)
        return channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
    }

    /** One notification for every timeframe closing at [close], with a live countdown to it. */
    fun postAlert(context: Context, timeframes: List<Timeframe>, close: Instant, now: Instant, test: Boolean = false) {
        val clock = Prefs(context).brokerClock()
        val leftMs = close.toEpochMilli() - now.toEpochMilli()
        val minutesLeft = ((leftMs + 59_999L) / 60_000L).coerceAtLeast(1L)
        val names = timeframes.joinToString(", ") { it.label }
        val verb = if (timeframes.size == 1) "closes" else "close"
        val title = (if (test) "Test: " else "") + "$names $verb in $minutesLeft min"
        val text = "At ${Times.broker(clock, close, now)} broker · ${Times.local(context, close, now)} your time"

        val notification = Notification.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_stat_candle)
            .setColor(context.getColor(R.color.brand))
            .setContentTitle(title)
            .setContentText(text)
            .setWhen(close.toEpochMilli())
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(openAppIntent(context))
            .setAutoCancel(true)
            .setTimeoutAfter(leftMs.coerceAtLeast(0L) + KEEP_AFTER_CLOSE_MS)
            .build()
        manager(context).notify(TAG_ALERT, (close.epochSecond / 60L).toInt(), notification)
    }

    fun openAppIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(
            context, 10, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
