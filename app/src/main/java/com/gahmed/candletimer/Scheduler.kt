package com.gahmed.candletimer

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * The one place that keeps everything outside the app screen up to date: posts alerts that are
 * due, redraws the widget and the always-on notification, and books the next two alarms:
 * - the alert alarm, which wakes the phone even when asleep;
 * - the refresh alarm at the next close (and every hour), which restarts the self-ticking
 *   countdowns. It doesn't wake the phone – it runs as soon as the screen comes on.
 */
object Scheduler {

    const val ACTION_ALERT = "com.gahmed.candletimer.ALERT"
    const val ACTION_REFRESH = "com.gahmed.candletimer.REFRESH"
    private const val REQUEST_ALERT = 1
    private const val REQUEST_REFRESH = 2

    /** Call after anything changes: settings, timeframe switches, a reboot, an alarm going off. */
    fun update(context: Context) {
        val now = Instant.now()
        postDueAlerts(context, now)
        CandleWidget.refreshAll(context, now)
        OngoingNotifier.update(context, now)
        schedule(context, now)
    }

    fun exactAlarmsAllowed(context: Context): Boolean =
        Build.VERSION.SDK_INT < 31 || context.systemService<AlarmManager>().canScheduleExactAlarms()

    /**
     * Rings if any timeframe closing at that moment is set to ⏰, otherwise posts a notification.
     * During quiet hours nothing rings or makes a sound; the alert just appears in the shade.
     */
    private fun postDueAlerts(context: Context, now: Instant) {
        val prefs = Prefs(context)
        val due = AlertPlan.due(prefs.alertTimeframes(), prefs.alertMinutes, now, prefs.brokerClock(), prefs::lastAlertedClose)
        if (due.isEmpty()) return
        prefs.markAlerted(due)
        val quiet = prefs.isQuietNow()
        val alarmTimeframes = prefs.alarmTimeframes()
        due.forEach { (close, timeframes) ->
            val ring = !quiet && timeframes.any { it in alarmTimeframes }
            if (!ring || !AlarmService.ring(context, timeframes, close)) {
                Notifier.postAlert(context, timeframes, close, now, quiet = quiet)
            }
        }
    }

    private fun schedule(context: Context, now: Instant) {
        val prefs = Prefs(context)
        val clock = prefs.brokerClock()
        val am = context.systemService<AlarmManager>()

        val alertIntent = pendingIntent(context, REQUEST_ALERT, ACTION_ALERT)
        val alertAt = AlertPlan.next(prefs.alertTimeframes(), prefs.alertMinutes, now, clock, prefs::lastAlertedClose)
        if (alertAt == null) {
            am.cancel(alertIntent)
        } else {
            setAlarm(context, am, alertAt.toEpochMilli(), alertIntent, wakeUp = true)
        }

        val refreshIntent = pendingIntent(context, REQUEST_REFRESH, ACTION_REFRESH)
        val shown = prefs.shownTimeframes()
        val displayed = CandleWidget.isOnHomeScreen(context) || OngoingNotifier.isShowing(context)
        if (shown.isEmpty() || !displayed) {
            am.cancel(refreshIntent)
        } else {
            val nextClose = shown.minOf { CandleClock.nextClose(it, now, clock) }
            val nextHour = now.truncatedTo(ChronoUnit.HOURS).plus(1, ChronoUnit.HOURS)
            setAlarm(context, am, minOf(nextClose, nextHour).toEpochMilli(), refreshIntent, wakeUp = false)
        }
    }

    private fun setAlarm(context: Context, am: AlarmManager, at: Long, intent: PendingIntent, wakeUp: Boolean) {
        val type = if (wakeUp) AlarmManager.RTC_WAKEUP else AlarmManager.RTC
        try {
            when {
                exactAlarmsAllowed(context) && wakeUp -> am.setExactAndAllowWhileIdle(type, at, intent)
                exactAlarmsAllowed(context) -> am.setExact(type, at, intent)
                wakeUp -> am.setAndAllowWhileIdle(type, at, intent)
                else -> am.set(type, at, intent)
            }
        } catch (e: SecurityException) {
            am.set(type, at, intent)
        }
    }

    private fun pendingIntent(context: Context, requestCode: Int, action: String): PendingIntent =
        PendingIntent.getBroadcast(
            context, requestCode,
            Intent(context, AlarmReceiver::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
}
