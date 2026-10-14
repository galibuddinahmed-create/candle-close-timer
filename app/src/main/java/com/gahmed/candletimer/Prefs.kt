package com.gahmed.candletimer

import android.content.Context
import android.content.SharedPreferences
import java.time.Instant

/** Everything the app remembers between launches. */
class Prefs(context: Context) {

    val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("candle_timer", Context.MODE_PRIVATE)

    // --- Timeframes ---------------------------------------------------------------------

    fun isShown(timeframe: Timeframe): Boolean = sp.getBoolean(K_SHOW + timeframe.name, timeframe.shownByDefault)

    fun setShown(timeframe: Timeframe, shown: Boolean) = sp.edit().putBoolean(K_SHOW + timeframe.name, shown).apply()

    fun isAlertOn(timeframe: Timeframe): Boolean = sp.getBoolean(K_ALERT + timeframe.name, timeframe.alertByDefault)

    fun setAlertOn(timeframe: Timeframe, on: Boolean) = sp.edit().putBoolean(K_ALERT + timeframe.name, on).apply()

    fun shownTimeframes(): List<Timeframe> = Timeframe.entries.filter { isShown(it) }

    /** Timeframes that are switched on and have their bell on. */
    fun alertTimeframes(): List<Timeframe> = Timeframe.entries.filter { isShown(it) && isAlertOn(it) }

    // --- Settings -----------------------------------------------------------------------

    var alertMinutes: Int
        get() = sp.getInt(K_ALERT_MINUTES, 5)
        set(value) = sp.edit().putInt(K_ALERT_MINUTES, value).apply()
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
        private const val K_ALERTED = "alerted_"
        private const val K_ALERT_MINUTES = "alert_minutes"
        private const val K_ONGOING = "ongoing_enabled"
        private const val K_FIXED_OFFSET = "fixed_offset_hours"
        private const val K_SETUP_DONE = "setup_done"
        private const val K_NOTIF_ASKED = "notification_permission_asked"
    }
}
