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
    private lateinit var warningView: TextView
    private lateinit var hintView: TextView
    private val rows = mutableListOf<Row>()

    private class Row(
        val timeframe: Timeframe,
        val label: TextView,
        val countdown: TextView,
        val info: TextView,
        val bell: TextView,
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
        warningView = findViewById(R.id.tvWarning)
        hintView = findViewById(R.id.tvHint)
        buildRows(findViewById(R.id.rows))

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
            val bell = TextView(this).apply {
                textSize = 22f
                gravity = Gravity.CENTER
                minWidth = dp(48)
                minHeight = dp(48)
                setOnClickListener { toggleAlert(timeframe) }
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
                addView(bell)
                addView(toggle)
            }
            container.addView(line)
            rows += Row(timeframe, label, countdown, info, bell)
        }
    }

    private fun toggleAlert(timeframe: Timeframe) {
        val on = !prefs.isAlertOn(timeframe)
        prefs.setAlertOn(timeframe, on)
        render()
        Scheduler.update(this)
        if (on && !Notifier.notificationsAllowed(this)) {
            toast("Notifications are turned off for this app. Please allow them first.")
            startActivity(Intent(this, SetupActivity::class.java))
        } else {
            toast(
                if (on) "${timeframe.label}: notification ${prefs.alertMinutes} min before each close"
                else "${timeframe.label}: no notifications"
            )
        }
    }

    /** The parts that only change when a setting changes. */
    private fun render() {
        hintView.text = "Use the switch to show or hide a timeframe. Tap 🔔 to get a notification " +
            "${prefs.alertMinutes} min before that candle closes (🔕 = off)."
        for (row in rows) {
            val shown = prefs.isShown(row.timeframe)
            val alertOn = prefs.isAlertOn(row.timeframe)
            row.label.alpha = if (shown) 1f else 0.4f
            row.countdown.alpha = if (shown) 1f else 0.4f
            row.info.visibility = if (shown) View.VISIBLE else View.GONE
            row.bell.visibility = if (shown) View.VISIBLE else View.INVISIBLE
            row.bell.text = if (alertOn) "🔔" else "🔕"
            row.bell.alpha = if (alertOn) 1f else 0.5f
            row.bell.contentDescription = "${row.timeframe.label} alert ${if (alertOn) "on" else "off"}"
        }

        val warning = when {
            prefs.alertTimeframes().isNotEmpty() && !Notifier.notificationsAllowed(this) ->
                "Notifications are turned off, so candle alerts can't appear. Tap “Phone setup guide” below."
            prefs.alertTimeframes().isNotEmpty() && !Scheduler.exactAlarmsAllowed(this) ->
                "Alerts may arrive late because exact alarms aren't allowed. Tap “Phone setup guide” below."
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
