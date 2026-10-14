package com.gahmed.candletimer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import java.time.Instant

object Notifier {

    const val CHANNEL_ALERTS = "candle_alerts"
    const val CHANNEL_ALARMS = "candle_alarms"
    const val CHANNEL_QUIET = "quiet_alerts"
    const val CHANNEL_COUNTDOWN = "countdown"

    const val ID_ONGOING = 1
    const val ID_RINGING = 2
    private const val TAG_ALERT = "alert"

    /** Alerts tidy themselves away a few minutes after the candle has closed. */
    private const val KEEP_AFTER_CLOSE_MS = 5 * 60_000L

    fun manager(context: Context): NotificationManager = context.systemService<NotificationManager>()

    fun ensureChannels(context: Context) {
        val nm = manager(context)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ALERTS, "Candle close alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "A pop-up with sound shortly before a candle closes (timeframes set to 🔔)"
                enableVibration(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ALARMS, "Candle alarms", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "The pop-up with “Stop alarm” while an alarm rings (timeframes set to ⏰). " +
                    "The alarm sound is played by the app itself, at your alarm volume."
                setSound(null, null)
                enableVibration(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_QUIET, "Quiet alerts", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Alerts during quiet hours, and alarms you have stopped – no sound or pop-up"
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

    /** One notification for every timeframe closing at [close], with sound or ([quiet]) without. */
    fun postAlert(
        context: Context,
        timeframes: List<Timeframe>,
        close: Instant,
        now: Instant,
        quiet: Boolean = false,
        test: Boolean = false,
    ) {
        val leftMs = close.toEpochMilli() - now.toEpochMilli()
        val notification = alert(context, if (quiet) CHANNEL_QUIET else CHANNEL_ALERTS, timeframes, close, now, test, alarm = false)
            .setAutoCancel(true)
            .setTimeoutAfter(leftMs.coerceAtLeast(0L) + KEEP_AFTER_CLOSE_MS)
            .build()
        manager(context).notify(TAG_ALERT, (close.epochSecond / 60L).toInt(), notification)
    }

    /** Shown while an alarm rings: “Stop alarm” (or swiping it away) silences it. */
    fun ringing(
        context: Context,
        timeframes: List<Timeframe>,
        close: Instant,
        now: Instant,
        test: Boolean,
        stop: PendingIntent,
    ): Notification {
        val stopAction = Notification.Action.Builder(
            Icon.createWithResource(context, R.drawable.ic_stat_candle), "Stop alarm", stop,
        ).build()
        return alert(context, CHANNEL_ALARMS, timeframes, close, now, test, alarm = true)
            .addAction(stopAction)
            .setDeleteIntent(stop)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_ALARM)
            .build()
    }

    private fun alert(
        context: Context,
        channel: String,
        timeframes: List<Timeframe>,
        close: Instant,
        now: Instant,
        test: Boolean,
        alarm: Boolean,
    ): Notification.Builder {
        val clock = Prefs(context).brokerClock()
        val leftMs = close.toEpochMilli() - now.toEpochMilli()
        val minutesLeft = ((leftMs + 59_999L) / 60_000L).coerceAtLeast(1L)
        val names = timeframes.joinToString(", ") { it.label }
        val verb = if (timeframes.size == 1) "closes" else "close"
        val title = (if (test) "Test: " else "") + (if (alarm) "⏰ " else "") + "$names $verb in $minutesLeft min"
        val text = "At ${Times.broker(clock, close, now)} broker · ${Times.local(context, close, now)} your time"

        return Notification.Builder(context, channel)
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
    }

    /** Opening the app also stops a ringing alarm. */
    fun openAppIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(
            context, 10, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
