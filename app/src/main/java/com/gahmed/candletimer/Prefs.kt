package com.gahmed.candletimer

import android.content.Context
import android.content.SharedPreferences
import java.time.Instant
import java.time.LocalTime

/** Everything the app remembers between launches. */
class Prefs(context: Context) {

    val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("candle_timer", Context.MODE_PRIVATE)

    // --- Timeframes ---------------------------------------------------------------------

    fun isShown(timeframe: Timeframe): Boolean = sp.getBoolean(K_SHOW + timeframe.name, timeframe.shownByDefault)

    fun setShown(timeframe: Timeframe, shown: Boolean) = sp.edit().putBoolean(K_SHOW + timeframe.name, shown).apply()

    fun alertMode(timeframe: Timeframe): AlertMode {
        val stored = sp.getInt(K_MODE + timeframe.name, -1)
        if (stored in AlertMode.entries.indices) return AlertMode.entries[stored]
        // Before alarms existed a timeframe's bell was simply on or off; a bell that was on now rings.
        val bellOn = sp.getBoolean(K_ALERT + timeframe.name, timeframe.alertByDefault)
        return if (bellOn) AlertMode.ALARM else AlertMode.OFF
    }

    fun setAlertMode(timeframe: Timeframe, mode: AlertMode) =
        sp.edit().putInt(K_MODE + timeframe.name, mode.ordinal).apply()

    fun shownTimeframes(): List<Timeframe> = Timeframe.entries.filter { isShown(it) }

    /** Timeframes that are switched on and alert before they close. */
    fun alertTimeframes(): List<Timeframe> = Timeframe.entries.filter { isShown(it) && alertMode(it) != AlertMode.OFF }

    /** Timeframes that would ring right now, given the master switch. */
    fun alarmTimeframes(): List<Timeframe> =
        if (alarmsEnabled) alertTimeframes().filter { alertMode(it) == AlertMode.ALARM } else emptyList()

    // --- Settings -----------------------------------------------------------------------

    var alertMinutes: Int
        get() = sp.getInt(K_ALERT_MINUTES, 10)
        set(value) = sp.edit().putInt(K_ALERT_MINUTES, value).apply()
    /** Master switch: when off, ⏰ timeframes get a notification instead. */
    var alarmsEnabled: Boolean
        get() = sp.getBoolean(K_ALARMS, true)
        set(value) = sp.edit().putBoolean(K_ALARMS, value).apply()
    var quietEnabled: Boolean
        get() = sp.getBoolean(K_QUIET, true)
        set(value) = sp.edit().putBoolean(K_QUIET, value).apply()
    /** Minutes after midnight, on the phone's clock. */
    var quietStart: Int
        get() = sp.getInt(K_QUIET_START, 22 * 60)
        set(value) = sp.edit().putInt(K_QUIET_START, value).apply()
    var quietEnd: Int
        get() = sp.getInt(K_QUIET_END, 7 * 60)
        set(value) = sp.edit().putInt(K_QUIET_END, value).apply()
    var ongoingEnabled: Boolean
        get() = sp.getBoolean(K_ONGOING, true)
        set(value) = sp.edit().putBoolean(K_ONGOING, value).apply()
    /** null = New York close (GMT+2 in winter, GMT+3 in summer); otherwise a fixed GMT offset in hours. */
    var fixedOffsetHours: Int?
        get() = if (sp.contains(K_FIXED_OFFSET)) sp.getInt(K_FIXED_OFFSET, 3) else null
        set(value) {
            if (value == null) sp.edit().remove(K_FIXED_OFFSET).apply() else sp.edit().putInt(K_FIXED_OFFSET, value).apply()
        }
    var setupDone: Boolean
        get() = sp.getBoolean(K_SETUP_DONE, false)
        set(value) = sp.edit().putBoolean(K_SETUP_DONE, value).apply()
    var notificationPermissionAsked: Boolean
        get() = sp.getBoolean(K_NOTIF_ASKED, false)
        set(value) = sp.edit().putBoolean(K_NOTIF_ASKED, value).apply()

    fun brokerClock(): BrokerClock = fixedOffsetHours?.let { BrokerClock.Fixed(it) } ?: BrokerClock.NewYorkClose

    fun isQuietNow(now: LocalTime = LocalTime.now()): Boolean =
        quietEnabled && AlertPlan.inQuietHours(quietStart, quietEnd, now)

    // --- Alerts already sent ------------------------------------------------------------

    /** Close time (epoch ms) of the last alert for [timeframe], so an alert never repeats. */
    fun lastAlertedClose(timeframe: Timeframe): Long = sp.getLong(K_ALERTED + timeframe.name, 0L)

    /** Written to disk before the notifications go out. */
    fun markAlerted(alerts: Map<Instant, List<Timeframe>>) {
        val editor = sp.edit()
        alerts.forEach { (close, timeframes) ->
            timeframes.forEach { editor.putLong(K_ALERTED + it.name, close.toEpochMilli()) }
        }
        editor.commit()
    }

    companion object {
        val ALERT_MINUTES = listOf(1, 2, 3, 5, 10, 15, 30)
        val FIXED_OFFSETS = (-12..14).toList()

        private const val K_SHOW = "show_"
        private const val K_ALERT = "alert_"
        private const val K_MODE = "mode_"
        private const val K_ALERTED = "alerted_"
        private const val K_ALERT_MINUTES = "alert_minutes"
        private const val K_ALARMS = "alarms_enabled"
        private const val K_QUIET = "quiet_enabled"
        private const val K_QUIET_START = "quiet_start"
        private const val K_QUIET_END = "quiet_end"
        private const val K_ONGOING = "ongoing_enabled"
        private const val K_FIXED_OFFSET = "fixed_offset_hours"
        private const val K_SETUP_DONE = "setup_done"
        private const val K_NOTIF_ASKED = "notification_permission_asked"
    }
}
