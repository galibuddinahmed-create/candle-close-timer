package com.gahmed.candletimer

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import java.time.Instant

class MainActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var brokerTimeView: TextView
    private lateinit var localTimeView: TextView
    private lateinit var marketView: TextView
    private lateinit var quietView: TextView
    private lateinit var warningView: TextView
    private lateinit var stopAlarmButton: Button
    private lateinit var hintView: TextView
    private val rows = mutableListOf<Row>()

    private class Row(
        val timeframe: Timeframe,
        val label: TextView,
        val countdown: TextView,
        val info: TextView,
        val mode: TextView,
    )

    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            tick()
            // Tick just after each whole second, so the countdowns change together with the clock.
            handler.postDelayed(this, 1000L - System.currentTimeMillis() % 1000L + 5L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        findViewById<View>(R.id.root).padForSystemBars()
        prefs = Prefs(this)

        brokerTimeView = findViewById(R.id.tvBrokerTime)
        localTimeView = findViewById(R.id.tvLocalTime)
        marketView = findViewById(R.id.tvMarket)
        quietView = findViewById(R.id.tvQuiet)
        warningView = findViewById(R.id.tvWarning)
        stopAlarmButton = findViewById(R.id.btnStopAlarm)
        hintView = findViewById(R.id.tvHint)
        buildRows(findViewById(R.id.rows))

        stopAlarmButton.setOnClickListener { AlarmService.stop(this) }
        findViewById<Button>(R.id.btnSettings).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        findViewById<Button>(R.id.btnSetup).setOnClickListener {
            startActivity(Intent(this, SetupActivity::class.java))
        }

        if (!prefs.setupDone && savedInstanceState == null) {
            startActivity(Intent(this, SetupActivity::class.java))
        }
    }

    override fun onResume() {
        super.onResume()
        // Opening the app counts as "I've seen it".
        AlarmService.stop(this)
        Scheduler.update(this)
        render()
        handler.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
    }

    private fun buildRows(container: LinearLayout) {
        for (timeframe in Timeframe.entries) {
            val label = TextView(this).apply {
                text = timeframe.label
                textSize = 20f
                setTypeface(typeface, Typeface.BOLD)
                minWidth = dp(60)
            }
            val countdown = TextView(this).apply {
                textSize = 20f
                fontFeatureSettings = "tnum"
            }
            val info = TextView(this).apply {
                textSize = 13f
                alpha = 0.75f
            }
            val middle = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                addView(countdown)
                addView(info)
            }
            val mode = TextView(this).apply {
                textSize = 22f
                gravity = Gravity.CENTER
                minWidth = dp(48)
                minHeight = dp(48)
                setOnClickListener { cycleAlertMode(timeframe) }
            }
            val toggle = Switch(this).apply {
                isChecked = prefs.isShown(timeframe)
                contentDescription = "Show ${timeframe.label}"
                setOnCheckedChangeListener { _, checked ->
                    prefs.setShown(timeframe, checked)
                    render()
                    Scheduler.update(this@MainActivity)
                }
            }
            val line = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(6), 0, dp(6))
                addView(label)
                addView(middle, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(mode)
                addView(toggle)
            }
            container.addView(line)
            rows += Row(timeframe, label, countdown, info, mode)
        }
    }

    /** 🔕 off → 🔔 notification → ⏰ alarm → 🔕 off. */
    private fun cycleAlertMode(timeframe: Timeframe) {
        val mode = prefs.alertMode(timeframe).next()
        prefs.setAlertMode(timeframe, mode)
        render()
        Scheduler.update(this)
        if (mode != AlertMode.OFF && !Notifier.notificationsAllowed(this)) {
            toast("Notifications are turned off for this app. Please allow them first.")
            startActivity(Intent(this, SetupActivity::class.java))
            return
        }
        val minutes = prefs.alertMinutes
        toast(
            when (mode) {
                AlertMode.OFF -> "${timeframe.label}: no alerts"
                AlertMode.NOTIFY -> "${timeframe.label}: notification $minutes min before each close"
                AlertMode.ALARM -> if (prefs.alarmsEnabled) {
                    "${timeframe.label}: alarm $minutes min before each close"
                } else {
                    "${timeframe.label}: alarm – but alarms are switched off in Settings, so you'll get a notification"
                }
            }
        )
    }

    /** The parts that only change when a setting changes. */
    private fun render() {
        hintView.text = "Use the switch to show or hide a timeframe. Tap the bell to choose what happens " +
            "${prefs.alertMinutes} min before that candle closes: 🔕 nothing, 🔔 a notification, ⏰ an alarm." +
            if (prefs.alarmsEnabled) "" else "\nAlarms are switched off in Settings, so ⏰ sends a notification."
        for (row in rows) {
            val shown = prefs.isShown(row.timeframe)
            val mode = prefs.alertMode(row.timeframe)
            row.label.alpha = if (shown) 1f else 0.4f
            row.countdown.alpha = if (shown) 1f else 0.4f
            row.info.visibility = if (shown) View.VISIBLE else View.GONE
            row.mode.visibility = if (shown) View.VISIBLE else View.INVISIBLE
            row.mode.text = mode.icon
            row.mode.alpha = if (mode == AlertMode.OFF) 0.5f else 1f
            row.mode.contentDescription = "${row.timeframe.label}: " + when (mode) {
                AlertMode.OFF -> "no alerts"
                AlertMode.NOTIFY -> "notification"
                AlertMode.ALARM -> "alarm"
            }
        }

        val alerts = prefs.alertTimeframes().isNotEmpty()
        val warning = when {
            alerts && !Notifier.notificationsAllowed(this) ->
                "Notifications are turned off, so candle alerts can't appear. Tap “Phone setup guide” below."
            alerts && !Scheduler.exactAlarmsAllowed(this) ->
                "Alerts may arrive late because exact alarms aren't allowed. Tap “Phone setup guide” below."
            prefs.alarmTimeframes().isNotEmpty() && AlarmService.alarmVolumeIsOff(this) ->
                "Your phone's alarm volume is at zero, so alarms will be silent. Turn it up in your phone's Sound settings."
            else -> null
        }
        warningView.text = warning.orEmpty()
        warningView.visibility = if (warning == null) View.GONE else View.VISIBLE
        tick()
    }

    /** The parts that change every second. */
    private fun tick() {
        val now = Instant.now()
        val clock = prefs.brokerClock()
        brokerTimeView.text = "Broker  ${Times.brokerClock(clock, now)}  (${clock.label(now)})"
        localTimeView.text = "Your time  ${Times.localClock(this, now)}"
        marketView.text = if (Market.isOpen(now)) {
            "Market open"
        } else {
            val open = Market.nextOpen(now)
            "Market closed – opens in ${Countdown.full(open.toEpochMilli() - now.toEpochMilli())} " +
                "(${Times.broker(clock, open, now)} broker)"
        }
        if (prefs.isQuietNow()) {
            quietView.text = "🌙 Quiet hours until ${Times.ofDay(this, prefs.quietEnd)} – alerts arrive silently"
            quietView.visibility = View.VISIBLE
        } else {
            quietView.visibility = View.GONE
        }
        stopAlarmButton.visibility = if (AlarmService.isRinging) View.VISIBLE else View.GONE

        for (row in rows) {
            if (!prefs.isShown(row.timeframe)) {
                row.countdown.text = "Off"
                continue
            }
            val close = CandleClock.nextClose(row.timeframe, now, clock)
            row.countdown.text = Countdown.full(close.toEpochMilli() - now.toEpochMilli())
            row.info.text = "closes ${Times.broker(clock, close, now)} broker · ${Times.local(this, close, now)} your time"
        }
    }
}
