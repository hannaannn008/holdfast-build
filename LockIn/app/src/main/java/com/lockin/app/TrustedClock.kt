package com.lockin.app

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.abs

class HoldfastApp : Application() {
    override fun onCreate() {
        super.onCreate()
        TrustedClock.init(this)
        try { Schedule.migrate(this) } catch (_: Exception) { }
    }
}

/**
 * Time that does not follow manual clock or time zone changes.
 * Same boot: anchor + elapsedRealtime. After reboot: system time + saved offset,
 * never earlier than the last saved time. System time/zone is accepted again only
 * when the automatic setting is on AND the network is validated.
 * Limit: a clock moved while the app is not running before first anchor, or
 * changed while powered off, cannot be fully detected.
 */
object TrustedClock {
    private const val TOLERANCE_MS = 120_000L
    private lateinit var app: Context
    private var savedAt = 0L

    fun init(c: Context) { app = c.applicationContext; now() }

    private fun auto(name: String) = Settings.Global.getInt(app.contentResolver, name, 0) == 1

    private fun online(): Boolean {
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    @Synchronized
    fun now(): Long {
        val p = app.getSharedPreferences("clock", Context.MODE_PRIVATE)
        val sys = System.currentTimeMillis()
        val up = SystemClock.elapsedRealtime()
        val boot = Settings.Global.getInt(app.contentResolver, Settings.Global.BOOT_COUNT, -1)
        val last = p.getLong("trusted", 0L)
        val sameBoot = boot != -1 && boot == p.getInt("boot", -2) && up >= p.getLong("up", 0L)
        var t = when {
            last == 0L -> sys
            sameBoot -> last + (up - p.getLong("up", 0L))
            else -> maxOf(sys + p.getLong("offset", 0L), last + up)
        }
        if (abs(sys - t) <= TOLERANCE_MS || (auto(Settings.Global.AUTO_TIME) && online())) t = sys
        val bad = t != sys
        if (bad != p.getBoolean("warned", false)) {
            p.edit().putBoolean("warned", bad).apply()
            val msg = if (bad) "Clock change detected. Focus timing is unchanged. To recover, turn on automatic date and time while online."
                      else "Clock verified again."
            EventLog.add(app, msg + sessionNote())
            alert(msg)
            Toast.makeText(app, msg, Toast.LENGTH_LONG).show()
        }
        // Anchor is saved with its matching uptime, at most every 15 s unless state changed.
        if (last == 0L || !sameBoot || up - savedAt > 15_000L || abs((sys - t) - -p.getLong("offset", 0L)) > 1000L) {
            savedAt = up
            p.edit().putLong("trusted", t).putLong("up", up).putInt("boot", boot)
                .putLong("offset", t - sys).apply()
        }
        return t
    }

    private fun zone(): TimeZone {
        val p = app.getSharedPreferences("clock", Context.MODE_PRIVATE)
        val current = TimeZone.getDefault().id
        val pinned = p.getString("zone", null)
        if (pinned == null || (pinned != current && auto(Settings.Global.AUTO_TIME_ZONE) && online())) {
            p.edit().putString("zone", current).remove("zoneSeen").apply()
            if (pinned != null) EventLog.add(app, "Time zone updated to $current")
            return TimeZone.getTimeZone(current)
        }
        if (pinned != current && p.getString("zoneSeen", null) != current) {
            p.edit().putString("zoneSeen", current).apply()
            val msg = "Time zone change not yet verified. Schedules stay on $pinned. Turn on automatic time zone while online."
            EventLog.add(app, msg + sessionNote())
            alert(msg)
        }
        return TimeZone.getTimeZone(pinned)
    }

    private fun sessionNote() =
        if (Prefs.inRawSession(app)) " (during a focus session)" else " (outside focus sessions)"

    private fun alert(msg: String) {
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel("clock", "Clock warnings", NotificationManager.IMPORTANCE_DEFAULT))
        nm.notify(7301, Notification.Builder(app, "clock")
            .setSmallIcon(R.drawable.ic_notif_lock)
            .setContentTitle("Holdfast clock check")
            .setContentText(msg)
            .setStyle(Notification.BigTextStyle().bigText(msg))
            .build())
    }

    fun calendar(): Calendar = Calendar.getInstance(zone()).apply { timeInMillis = now() }
}
