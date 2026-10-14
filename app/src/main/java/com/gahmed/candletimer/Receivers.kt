package com.gahmed.candletimer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** The alert and refresh alarms booked by [Scheduler]. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Scheduler.update(context)
}

/** Books the alarms again after a reboot, an app update, or a change to the phone's clock or time zone. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Scheduler.update(context)
}
