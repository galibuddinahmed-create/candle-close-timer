package com.gahmed.candletimer

import android.app.Activity
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import android.text.format.DateFormat
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import java.time.Duration
import java.time.Instant

class SettingsActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var widgetStatusView: TextView
    private lateinit var brokerNowView: TextView
    private lateinit var quietSwitch: Switch
    private lateinit var quietStartButton: Button
    private lateinit var quietEndButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        findViewById<View>(R.id.root).padForSystemBars()
        prefs = Prefs(this)

        setUpSpinner(
            findViewById(R.id.spAlertMinutes),
            Prefs.ALERT_MINUTES.map { if (it == 1) "1 minute before the close" else "$it minutes before the close" },
            Prefs.ALERT_MINUTES.indexOf(prefs.alertMinutes).coerceAtLeast(0),
        ) { position ->
            prefs.alertMinutes = Prefs.ALERT_MINUTES[position]
        }
        findViewById<Switch>(R.id.swAlarms).apply {
            isChecked = prefs.alarmsEnabled
            setOnCheckedChangeListener { _, checked ->
                prefs.alarmsEnabled = checked
                Scheduler.update(this@SettingsActivity)
            }
        }
        findViewById<Button>(R.id.btnTestAlert).setOnClickListener { sendTestAlert(alarm = false) }
        findViewById<Button>(R.id.btnTestAlarm).setOnClickListener { sendTestAlert(alarm = true) }

        quietSwitch = findViewById(R.id.swQuiet)
        quietStartButton = findViewById(R.id.btnQuietStart)
        quietEndButton = findViewById(R.id.btnQuietEnd)
        quietSwitch.isChecked = prefs.quietEnabled
        quietSwitch.setOnCheckedChangeListener { _, checked ->
            prefs.quietEnabled = checked
            renderQuietHours()
        }
        quietStartButton.setOnClickListener {
            pickTime(prefs.quietStart) {
                prefs.quietStart = it
                renderQuietHours()
            }
        }
        quietEndButton.setOnClickListener {
            pickTime(prefs.quietEnd) {
                prefs.quietEnd = it
                renderQuietHours()
            }
        }
        renderQuietHours()

        findViewById<Switch>(R.id.swOngoing).apply {
            isChecked = prefs.ongoingEnabled
            setOnCheckedChangeListener { _, checked ->
                prefs.ongoingEnabled = checked
                Scheduler.update(this@SettingsActivity)
                if (checked && !Notifier.notificationsAllowed(this@SettingsActivity)) {
                    toast("Notifications are turned off for this app. Please allow them first.")
                    startActivity(Intent(this@SettingsActivity, SetupActivity::class.java))
                }
            }
        }

        widgetStatusView = findViewById(R.id.tvWidgetStatus)
        findViewById<Button>(R.id.btnAddWidget).setOnClickListener { addWidget() }

        brokerNowView = findViewById(R.id.tvBrokerNow)
        val clockLabels = listOf("GMT+2 winter / GMT+3 summer (New York close)") +
            Prefs.FIXED_OFFSETS.map { "Always " + BrokerClock.Fixed(it).label(Instant.now()) }
        val clockIndex = prefs.fixedOffsetHours?.let { 1 + Prefs.FIXED_OFFSETS.indexOf(it) } ?: 0
        setUpSpinner(findViewById(R.id.spBrokerClock), clockLabels, clockIndex) { position ->
            prefs.fixedOffsetHours = if (position == 0) null else Prefs.FIXED_OFFSETS[position - 1]
            renderBrokerNow()
        }

        findViewById<Button>(R.id.btnSetup).setOnClickListener {
            startActivity(Intent(this, SetupActivity::class.java))
        }
        renderBrokerNow()
    }

    override fun onResume() {
        super.onResume()
        // Coming back from the home screen after adding (or removing) the widget.
        widgetStatusView.text = if (CandleWidget.isOnHomeScreen(this)) {
            "The widget is on your home screen ✓"
        } else {
            "The widget isn't on your home screen."
        }
    }

    /** Calls [onChange] only when the user picks something different, then updates alerts and displays. */
    private fun setUpSpinner(spinner: Spinner, labels: List<String>, selected: Int, onChange: (Int) -> Unit) {
        spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, labels).also {
            it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spinner.setSelection(selected)
        var current = selected
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (position == current) return
                current = position
                onChange(position)
                Scheduler.update(this@SettingsActivity)
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
    }

    /** Goes through the same notification (or alarm) as a real alert, ignoring quiet hours. */
    private fun sendTestAlert(alarm: Boolean) {
        if (!Notifier.notificationsAllowed(this)) {
            toast("Notifications are turned off for this app. Please allow them first.")
            startActivity(Intent(this, SetupActivity::class.java))
            return
        }
        val now = Instant.now()
        val close = now.plus(Duration.ofMinutes(prefs.alertMinutes.toLong()))
        val timeframes = listOf(Timeframe.H4)
        if (!alarm) {
            Notifier.postAlert(this, timeframes, close, now, test = true)
        } else if (AlarmService.alarmVolumeIsOff(this)) {
            toast("Your alarm volume is at zero, so the alarm would be silent. Turn it up in your phone's Sound settings.")
        } else if (AlarmService.ring(this, timeframes, close, test = true)) {
            toast("Test alarm ringing – press “Stop alarm” on the notification to silence it.")
        } else {
            toast("Android wouldn't start the alarm. Try the Phone setup guide.")
        }
    }

    private fun pickTime(current: Int, onPicked: (Int) -> Unit) {
        TimePickerDialog(
            this,
            { _, hour, minute -> onPicked(hour * 60 + minute) },
            current / 60,
            current % 60,
            DateFormat.is24HourFormat(this),
        ).show()
    }

    private fun renderQuietHours() {
        val enabled = prefs.quietEnabled
        quietStartButton.text = "From ${Times.ofDay(this, prefs.quietStart)}"
        quietEndButton.text = "Until ${Times.ofDay(this, prefs.quietEnd)}"
        quietStartButton.isEnabled = enabled
        quietEndButton.isEnabled = enabled
    }

    private fun addWidget() {
        val manager = AppWidgetManager.getInstance(this)
        val asked = try {
            manager.isRequestPinAppWidgetSupported &&
                manager.requestPinAppWidget(CandleWidget.component(this), null, null)
        } catch (e: Exception) {
            false
        }
        if (asked) {
            toast("Confirm on the pop-up to place the widget.")
        } else {
            AlertDialog.Builder(this)
                .setTitle("Add the widget yourself")
                .setMessage(
                    "1. Go to your home screen.\n" +
                        "2. Press and hold an empty spot (or pinch two fingers together).\n" +
                        "3. Tap “Widgets”.\n" +
                        "4. Find “Candle Close Timer”, then press and hold it and drag it onto the home screen."
                )
                .setPositiveButton("OK", null)
                .show()
        }
    }

    private fun renderBrokerNow() {
        val now = Instant.now()
        val clock = prefs.brokerClock()
        brokerNowView.text = "Broker time now: ${Times.brokerClock(clock, now)} (${clock.label(now)}). " +
            "It should match the clock at the top of MT5's Market Watch."
    }
}
