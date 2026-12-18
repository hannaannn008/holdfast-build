package com.lockin.app

import android.app.AppOpsManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Watches whether anything is actually able to enforce focus, and repairs what it can. */
object ServiceHealth {
    const val LAPSE_ID = 27
    private val lastBeat = HashMap<String, Long>()

    data class Report(val level: Int, val lines: List<String>) // level: 0 ok, 1 degraded, 2 cannot enforce

    private fun sp(c: Context) = c.getSharedPreferences("health", Context.MODE_PRIVATE)

    /** Called by the enforcing services; writes at most every 30 seconds. */
    fun beat(c: Context, who: String) {
        val now = SystemClock.elapsedRealtime()
        synchronized(lastBeat) {
            if (now - (lastBeat[who] ?: 0L) < 30_000L) return
            lastBeat[who] = now
        }
        sp(c).edit().putLong("beat_$who", TrustedClock.now()).apply()
    }

    fun accessibilityEnabled(c: Context): Boolean =
        Settings.Secure.getString(c.contentResolver, "enabled_accessibility_services")?.contains(c.packageName) == true

    @Suppress("DEPRECATION")
    fun usageOk(c: Context): Boolean =
        (c.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager)
            .checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName) == AppOpsManager.MODE_ALLOWED

    private fun ago(c: Context, who: String): String {
        val at = sp(c).getLong("beat_$who", 0L)
        if (at == 0L) return "never"
        val s = maxOf(0L, (TrustedClock.now() - at) / 1000)
        return if (s < 90) "${s}s ago" else "${s / 60} min ago"
    }

    fun report(c: Context): Report {
        val lines = ArrayList<String>()
        var level = 0
        val a11y = FocusAccessibilityService.connected
        val guard = GuardService.running
        val usage = usageOk(c)
        when {
            a11y -> lines.add("Accessibility: running (last check ${ago(c, "a11y")})")
            accessibilityEnabled(c) -> {
                lines.add("Accessibility: switched on but not running. The system may have stopped it. Switch it off and on again.")
                level = maxOf(level, 1)
            }
            else -> { lines.add("Accessibility: off"); level = maxOf(level, 1) }
        }
        lines.add(
            if (guard) "Backup monitor: running (last check ${ago(c, "guard")})"
            else if (a11y) "Backup monitor: not needed while Accessibility runs"
            else "Backup monitor: not running"
        )
        lines.add(if (usage) "Usage access: granted" else "Usage access: missing (the backup monitor needs it)")
        lines.add(if (FocusNotificationListener.connected) "Notification listener: connected" else "Notification listener: not connected")
        if (!a11y && !(guard && usage)) {
            lines.add("Nothing can block apps right now.")
            level = 2
        }
        val w = sp(c).getLong("watchdog_at", 0L)
        lines.add(
            if (w == 0L) "Watchdog: has not run yet"
            else "Watchdog: last ran " + SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(w))
        )
        return Report(level, lines)
    }

    /** Runs every ~15 minutes from an alarm, even when the app is closed. */
    fun watchdog(c: Context) {
        sp(c).edit().putLong("watchdog_at", TrustedClock.now()).apply()
        if (!FocusAccessibilityService.connected && !GuardService.running) GuardService.start(c)
        val r = report(c)
        if (r.level == 2 && Prefs.inRawSession(c)) lapse(c)
    }

    /** Logs and notifies, at most once every 30 minutes. */
    private fun lapse(c: Context) {
        val now = TrustedClock.now()
        if (now - sp(c).getLong("lapse_at", 0L) < 30 * 60_000L) return
        sp(c).edit().putLong("lapse_at", now).apply()
        Stats.add(c, "lapses")
        EventLog.add(c, "Protection lapse: nothing was able to block apps during a focus session")
        Notifier.channels(c)
        val open = PendingIntent.getActivity(
            c, 18, Intent(c, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = Notification.Builder(c, Notifier.CH_NUDGE)
            .setSmallIcon(R.drawable.ic_notif_lock)
            .setColor(Prefs.accentColor(c))
            .setContentTitle("Holdfast cannot block apps")
            .setContentText("Open Holdfast and turn Accessibility back on.")
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(LAPSE_ID, n)
    }
}
