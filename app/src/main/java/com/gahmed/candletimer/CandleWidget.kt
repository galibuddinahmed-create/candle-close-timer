package com.gahmed.candletimer

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import java.time.Instant
import java.util.Locale

/** Home-screen widget: broker clock plus a live countdown for every switched-on timeframe. */
class CandleWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) =
        Scheduler.update(context)

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle?,
    ) = Scheduler.update(context)

    /** The last widget was removed: stop the refresh alarm if nothing else needs it. */
    override fun onDisabled(context: Context) = Scheduler.update(context)

    companion object {

        fun component(context: Context) = ComponentName(context, CandleWidget::class.java)

        fun isOnHomeScreen(context: Context): Boolean =
            AppWidgetManager.getInstance(context).getAppWidgetIds(component(context)).isNotEmpty()

        fun refreshAll(context: Context, now: Instant) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(component(context))
            if (ids.isEmpty()) return
            manager.updateAppWidget(ids, build(context, now))
        }

        private fun build(context: Context, now: Instant): RemoteViews {
            val prefs = Prefs(context)
            val clock = prefs.brokerClock()
            val views = RemoteViews(context.packageName, R.layout.widget_candles)

            // The header clock ticks by itself in the broker's current offset (re-set every hour).
            views.setString(R.id.brokerClock, "setTimeZone", timeZoneId(clock.offsetHours(now)))
            views.setTextViewText(R.id.brokerZone, clock.label(now))

            if (Market.isOpen(now)) {
                views.setViewVisibility(R.id.status, View.GONE)
            } else {
                views.setTextViewText(R.id.status, "Market closed · opens ${Times.broker(clock, Market.nextOpen(now), now)}")
                views.setViewVisibility(R.id.status, View.VISIBLE)
            }

            val shown = prefs.shownTimeframes()
            views.setViewVisibility(R.id.empty, if (shown.isEmpty()) View.VISIBLE else View.GONE)
            views.removeAllViews(R.id.rows)
            shown.forEach { timeframe ->
                val close = CandleClock.nextClose(timeframe, now, clock)
                views.addView(R.id.rows, CountdownViews.row(context, R.layout.widget_row, timeframe, close, now, clock))
            }
            views.setOnClickPendingIntent(R.id.widgetRoot, Notifier.openAppIntent(context))
            return views
        }

        /** "GMT+03:00" – a time zone id TextClock understands. */
        private fun timeZoneId(offsetHours: Int): String = String.format(Locale.US, "GMT%+03d:00", offsetHours)
    }
}
