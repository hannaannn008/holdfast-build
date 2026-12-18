package com.lockin.app

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.SystemClock
import org.json.JSONObject
import java.util.Calendar

/** Per-day counters, kept on the device. */
object Stats {
    private fun sp(c: Context) = c.getSharedPreferences("stats", Context.MODE_PRIVATE)
    private var lastAt = 0L
    private var lastOn = false

    fun day(back: Int): Calendar = TrustedClock.calendar().apply { add(Calendar.DAY_OF_YEAR, -back) }
    private fun key(c: Calendar) = "${c.get(Calendar.YEAR)}-${c.get(Calendar.DAY_OF_YEAR)}"
    fun read(c: Context, back: Int) = JSONObject(sp(c).getString(key(day(back)), "{}") ?: "{}")

    @Synchronized
    fun add(c: Context, name: String, n: Long = 1) {
        val o = read(c, 0)
        o.put(name, o.optLong(name) + n)
        sp(c).edit().putString(key(day(0)), o.toString()).apply()
    }

    /** Counts protected seconds between checks; gaps over 5 minutes are ignored. */
    @Synchronized
    fun sample(c: Context, on: Boolean) {
        val now = SystemClock.elapsedRealtime()
        val gap = now - lastAt
        if (gap < 30_000L && on == lastOn) return
        if (on && lastOn && gap <= 300_000L) {
            add(c, "protected", gap / 1000)
            // Attribute the time to the scheduled window it fell in, for missed-session detection.
            Schedule.current(c, Prefs.isHoliday(c))?.let { add(c, "win:${it.first}", gap / 1000) }
        }
        lastAt = now
        lastOn = on
    }

    /** Sets today's counter to an absolute value (for snapshots such as app minutes). */
    @Synchronized
    fun put(c: Context, name: String, value: Long) {
        val o = read(c, 0)
        o.put(name, value)
        sp(c).edit().putString(key(day(0)), o.toString()).apply()
    }

    fun sum(c: Context, name: String, days: Int) = (0 until days).sumOf { read(c, it).optLong(name) }

    /** Totals of every counter starting with prefix, largest first. */
    fun top(c: Context, prefix: String, days: Int): List<Pair<String, Long>> {
        val total = HashMap<String, Long>()
        for (d in 0 until days) {
            val o = read(c, d)
            for (k in o.keys()) if (k.startsWith(prefix))
                total.merge(k.removePrefix(prefix), o.optLong(k)) { x, y -> x + y }
        }
        return total.toList().sortedByDescending { it.second }
    }

    /** Number of days that have any saved counters. */
    fun dayCount(c: Context): Int = sp(c).all.keys.count { it.matches(Regex("\\d{4}-\\d{1,3}")) }

    /** Every saved day as one JSON object, for backup. */
    fun exportAll(c: Context): JSONObject = JSONObject().also { root ->
        for ((k, v) in sp(c).all) if (k.matches(Regex("\\d{4}-\\d{1,3}")) && v is String)
            try { root.put(k, JSONObject(v)) } catch (_: Exception) { }
    }

    /** Merges a backup. Per counter the larger value wins, so restoring twice never double counts. */
    @Synchronized
    fun restoreAll(c: Context, root: JSONObject) {
        val e = sp(c).edit()
        for (k in root.keys()) {
            if (!k.matches(Regex("\\d{4}-\\d{1,3}"))) continue
            val incoming = root.optJSONObject(k) ?: continue
            val current = try { JSONObject(sp(c).getString(k, "{}") ?: "{}") } catch (_: Exception) { JSONObject() }
            for (name in incoming.keys()) current.put(name, maxOf(current.optLong(name), incoming.optLong(name)))
            e.putString(k, current.toString())
        }
        e.apply()
    }

    /** Foreground minutes per package today, from Android usage access. */
    fun appMinutesBy(c: Context, apps: Set<String>): Map<String, Long> {
        if (apps.isEmpty()) return emptyMap()
        val start = day(0).apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0) }.timeInMillis
        val um = c.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val events = um.queryEvents(start, System.currentTimeMillis())
        val e = UsageEvents.Event()
        val open = HashMap<String, Long>()
        val total = HashMap<String, Long>()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.packageName !in apps) continue
            if (e.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND) open[e.packageName] = e.timeStamp
            else if (e.eventType == UsageEvents.Event.MOVE_TO_BACKGROUND)
                open.remove(e.packageName)?.let { total.merge(e.packageName, e.timeStamp - it) { x, y -> x + y } }
        }
        val now = System.currentTimeMillis()
        open.forEach { (p, t) -> total.merge(p, now - t) { x, y -> x + y } }
        return total.mapValues { it.value / 60000 }
    }

    /** Foreground minutes today, from Android usage access. */
    fun appMinutes(c: Context, apps: Set<String>): Long {
        val start = day(0).apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0) }.timeInMillis
        val um = c.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val events = um.queryEvents(start, System.currentTimeMillis())
        val e = UsageEvents.Event()
        val open = HashMap<String, Long>()
        var total = 0L
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.packageName !in apps) continue
            if (e.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND) open[e.packageName] = e.timeStamp
            else if (e.eventType == UsageEvents.Event.MOVE_TO_BACKGROUND)
                open.remove(e.packageName)?.let { total += e.timeStamp - it }
        }
        open.values.forEach { total += System.currentTimeMillis() - it }
        return total / 60000
    }
}
