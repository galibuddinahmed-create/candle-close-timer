package com.gahmed.candletimer

import android.content.Context
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import java.time.Instant

/** Countdown rows for the widget and the always-on notification. */
object CountdownViews {

    private const val DAY_MS = 86_400_000L

    /**
     * One timeframe: its name, a countdown that ticks by itself (or "3d 4h" when a day or more
     * away), and the close time on the broker's clock. [layout] must have the ids
     * label, chrono, longText and closeAt.
     */
    fun row(
        context: Context,
        layout: Int,
        timeframe: Timeframe,
        close: Instant,
        now: Instant,
        clock: BrokerClock,
    ): RemoteViews {
        val views = RemoteViews(context.packageName, layout)
        val left = close.toEpochMilli() - now.toEpochMilli()
        views.setTextViewText(R.id.label, timeframe.label)
        if (left < DAY_MS) {
            views.setChronometer(R.id.chrono, SystemClock.elapsedRealtime() + left, null, true)
            views.setChronometerCountDown(R.id.chrono, true)
            views.setViewVisibility(R.id.chrono, View.VISIBLE)
            views.setViewVisibility(R.id.longText, View.GONE)
        } else {
            views.setTextViewText(R.id.longText, Countdown.coarse(left))
            views.setViewVisibility(R.id.chrono, View.GONE)
            views.setViewVisibility(R.id.longText, View.VISIBLE)
        }
        views.setTextViewText(R.id.closeAt, Times.broker(clock, close, now))
        return views
    }
}
