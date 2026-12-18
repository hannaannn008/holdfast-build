package com.lockin.app

import android.content.Context
import android.os.SystemClock

/**
 * Background bookkeeping for Sections 9 and 10, driven by FocusEngine.enforcing().
 * 1) Finalises each scheduled window after it ends and records whether it was missed.
 * 2) Takes periodic snapshots of approved, restricted and AI app minutes.
 */
object Tracking {
    private var lastTick = 0L
    private var lastSnapshot = 0L

    private fun sp(c: Context) = c.getSharedPreferences("tracking", Context.MODE_PRIVATE)

    fun tick(c: Context) {
        val now = SystemClock.elapsedRealtime()
        if (lastTick != 0L && now - lastTick < 60_000L) return
        lastTick = now
        finalizeWindows(c)
        try { Progress.check(c) } catch (_: Exception) { }
        snapshotApps(c, now)
    }

    /** A window is "missed" when under half of it was protected (bypassed, or nothing was enforcing). */
    @Synchronized
    private fun finalizeWindows(c: Context) {
        val p = sp(c)
        if (p.getLong("since", 0L) == 0L) p.edit().putLong("since", TrustedClock.now()).apply()
        val since = p.getLong("since", 0L)
        if (Prefs.isVacationActive(c) || !Prefs.isAnswered(c)) return
        val nowMin = Schedule.minutesNow()
        val dayStart = TrustedClock.calendar().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        for ((s, e) in Schedule.windows(c, Prefs.isHoliday(c))) {
            if (e > nowMin) continue
            // Windows that ended before Holdfast began tracking are not counted against the user.
            if (dayStart + s * 60_000L < since) continue
            val today = Stats.read(c, 0)
            if (today.optLong("winfin:$s") > 0L) continue
            val neededSeconds = (e - s) * 60L
            val gotSeconds = today.optLong("win:$s")
            Stats.add(c, "winfin:$s")
            Stats.add(c, "sessions")
            if (gotSeconds < neededSeconds / 2) {
                Stats.add(c, "sessions_missed")
                Stats.add(c, "missed_hour:${s / 60}")
                EventLog.add(c, "Missed session ${Schedule.fmt(s)} - ${Schedule.fmt(e)} " +
                    "(${gotSeconds / 60} of ${neededSeconds / 60} min protected)")
            }
        }
    }

    private fun snapshotApps(c: Context, now: Long) {
        if (lastSnapshot != 0L && now - lastSnapshot < 300_000L) return
        lastSnapshot = now
        try {
            val appr = Prefs.approved(c)
            val blk = Prefs.blocked(c)
            val ai = AiControl.apps(c)
            val m = Stats.appMinutesBy(c, appr + blk + ai)
            Stats.put(c, "approved_min", appr.sumOf { m[it] ?: 0L })
            Stats.put(c, "restricted_min", blk.sumOf { m[it] ?: 0L })
            Stats.put(c, "ai_min", ai.sumOf { m[it] ?: 0L })
            for (pkg in appr) m[pkg]?.takeIf { it > 0L }?.let { Stats.put(c, "appr:$pkg", it) }
            for (pkg in ai) m[pkg]?.takeIf { it > 0L }?.let { Stats.put(c, "aiapp:$pkg", it) }
        } catch (_: Exception) { } // usage access not granted
    }

    fun trackingSince(c: Context): Long = sp(c).getLong("since", 0L)
}
