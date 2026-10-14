package com.gahmed.candletimer

import android.content.Context
import android.text.format.DateFormat
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object Countdown {
    private const val HOUR_MS = 3_600_000L

    /** "01:23:45", or "3d 04:12:09" when a day or more away. Rounds up, so it reads 00:00:00 only at the close. */
    fun full(millis: Long): String {
        val seconds = (millis.coerceAtLeast(0L) + 999L) / 1000L
        val days = seconds / 86_400L
        val hours = seconds % 86_400L / 3600L
        val minutes = seconds % 3600L / 60L
        val secs = seconds % 60L
        return if (days > 0) {
            String.format(Locale.US, "%dd %02d:%02d:%02d", days, hours, minutes, secs)
        } else {
            String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, secs)
        }
    }

    /** "3d 4h" – for the widget and notification, which only redraw these once an hour. */
    fun coarse(millis: Long): String {
        val hours = millis.coerceAtLeast(0L) / HOUR_MS
        return if (hours >= 24) "${hours / 24}d ${hours % 24}h" else "${hours}h"
    }
}

object Times {

    /** "16:00", or "Mon 04:00" when not today. Broker time is always 24-hour, like MT5. */
    fun broker(clock: BrokerClock, at: Instant, now: Instant = Instant.now()): String {
        val time = clock.toBroker(at)
        val sameDay = time.toLocalDate() == clock.toBroker(now).toLocalDate()
        return DateTimeFormatter.ofPattern(if (sameDay) "HH:mm" else "EEE HH:mm", Locale.getDefault()).format(time)
    }

    /** The same moment in the phone's own time zone and 12/24-hour setting. */
    fun local(context: Context, at: Instant, now: Instant = Instant.now()): String {
        val zone = ZoneId.systemDefault()
        val time = at.atZone(zone)
        val sameDay = time.toLocalDate() == now.atZone(zone).toLocalDate()
        val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
        return DateTimeFormatter.ofPattern(if (sameDay) pattern else "EEE $pattern", Locale.getDefault()).format(time)
    }

    /** A time of day given as minutes after midnight, in the phone's 12/24-hour style ("22:00" or "10:00 pm"). */
    fun ofDay(context: Context, minutes: Int): String {
        val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
        return DateTimeFormatter.ofPattern(pattern, Locale.getDefault()).format(LocalTime.of(minutes / 60, minutes % 60))
    }

    /** "Wed 15:34:12" on the broker's clock, for the main screen's ticking header. */
    fun brokerClock(clock: BrokerClock, at: Instant): String =
        DateTimeFormatter.ofPattern("EEE HH:mm:ss", Locale.getDefault()).format(clock.toBroker(at))

    /** "Wed 13:34:12" (or "Wed 1:34:12 pm") on the phone's own clock. */
    fun localClock(context: Context, at: Instant): String {
        val pattern = if (DateFormat.is24HourFormat(context)) "EEE HH:mm:ss" else "EEE h:mm:ss a"
        return DateTimeFormatter.ofPattern(pattern, Locale.getDefault()).format(at.atZone(ZoneId.systemDefault()))
    }
}
