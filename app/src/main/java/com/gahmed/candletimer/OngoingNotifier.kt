package com.gahmed.candletimer

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.widget.RemoteViews
import java.time.Instant

/**
 * The permanent notification with live countdowns: the nearest two closes when folded,
 * up to eight when pulled open. It isn't tied to a running service, so on Android 14+ it can
 * be swiped away; it comes back at the next candle close while it is switched on.
 */
object OngoingNotifier {

    private const val FOLDED_COUNT = 2
    private const val OPEN_COUNT = 8

    fun isShowing(context: Context): Boolean {
        val prefs = Prefs(context)
        if (!prefs.ongoingEnabled || prefs.shownTimeframes().isEmpty()) return false
        val nm = Notifier.manager(context)
        if (!nm.areNotificationsEnabled()) return false
        val channel = nm.getNotificationChannel(Notifier.CHANNEL_COUNTDOWN)
        return channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun update(context: Context, now: Instant) {
        val nm = Notifier.manager(context)
        if (!isShowing(context)) {
            nm.cancel(Notifier.ID_ONGOING)
            return
        }
        val prefs = Prefs(context)
        val clock = prefs.brokerClock()
        // Soonest first; timeframes closing together stay in their usual order.
        val closes = prefs.shownTimeframes()
            .map { it to CandleClock.nextClose(it, now, clock) }
            .sortedBy { it.second }
        val (first, firstClose) = closes.first()
        val together = closes.filter { it.second == firstClose }.joinToString(", ") { it.first.label }
        val verb = if (closes.count { it.second == firstClose } == 1) "closes" else "close"

        val notification = Notification.Builder(context, Notifier.CHANNEL_COUNTDOWN)
            .setSmallIcon(R.drawable.ic_stat_candle)
            .setColor(context.getColor(R.color.brand))
            .setContentTitle("$together $verb at ${Times.broker(clock, firstClose, now)} broker")
            .setContentText("Next close: ${first.label}")
            .setCustomContentView(grid(context, closes.take(FOLDED_COUNT), now, clock))
            .setCustomBigContentView(grid(context, closes.take(OPEN_COUNT), now, clock))
            .setStyle(Notification.DecoratedCustomViewStyle())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_STATUS)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(Notifier.openAppIntent(context))
            .build()
        nm.notify(Notifier.ID_ONGOING, notification)
    }

    /** Two columns, filled row by row: soonest top-left, next top-right, and so on. */
    private fun grid(
        context: Context,
        closes: List<Pair<Timeframe, Instant>>,
        now: Instant,
        clock: BrokerClock,
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.notif_countdown)
        closes.forEachIndexed { index, (timeframe, close) ->
            val column = if (index % 2 == 0) R.id.columnLeft else R.id.columnRight
            views.addView(column, CountdownViews.row(context, R.layout.notif_slot, timeframe, close, now, clock))
        }
        return views
    }
}
