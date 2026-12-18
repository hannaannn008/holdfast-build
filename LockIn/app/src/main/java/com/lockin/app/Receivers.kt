package com.lockin.app

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast

class QuestionReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        Alarms.scheduleQuestion(c)
        if (Prefs.isVacationActive(c)) {
            (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(Notifier.ASK_ID)
            return
        }
        Notifier.askToday(c)
        GuardService.start(c)
    }
}

class AnswerReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val hol = i.getBooleanExtra("holiday", false)
        if (Prefs.setDay(c, hol)) {
            EventLog.add(c, if (hol) "Morning check: Holiday" else "Morning check: School Day")
            Toast.makeText(c, if (hol) "Today set to Holiday" else "Today set to School Day", Toast.LENGTH_SHORT).show()
        }
        (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(Notifier.ASK_ID)
        LockInTileService.requestUpdate(c)
        GuardService.start(c)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        TrustedClock.calendar() // checks time and zone as soon as a broadcast arrives
        Alarms.scheduleQuestion(c)
        Alarms.scheduleWatchdog(c)
        if (i.action == Intent.ACTION_BOOT_COMPLETED || i.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            GuardService.start(c)
            val n = Schedule.minutesNow()
            if (!Prefs.isAnswered(c) && !Prefs.isVacationActive(c) && n >= 285 && n < 1365) {
                Notifier.askToday(c)
            }
        }
    }
}

/** Handles the +15 min button on the end-of-profile notification. */
class ProfileReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val mins = i.getIntExtra("extend", 0)
        if (mins > 0) Profiles.extend(c, mins)
        (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(Notifier.PROFILE_END_ID)
    }
}

/** Periodic check that something is still able to enforce focus; see ServiceHealth. */
class WatchdogReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        TrustedClock.calendar()
        ServiceHealth.watchdog(c)
        Alarms.scheduleWatchdog(c)
    }
}
