package com.lockin.app

import android.content.Context
import java.util.Calendar

/** Study-hall timetable (minutes after midnight). Editable during break times only. */
object Schedule {
    private fun m(h: Int, mi: Int) = h * 60 + mi

    private val defaultSchool = listOf(
        m(5, 30) to m(7, 30),
        m(17, 30) to m(19, 30),
        m(20, 30) to m(21, 45),
        m(22, 0) to m(22, 45)
    )

    private val defaultHoliday = listOf(
        m(5, 30) to m(7, 30),
        m(8, 30) to m(10, 45),
        m(11, 0) to m(13, 0),
        m(14, 0) to m(16, 0),
        m(17, 30) to m(19, 30),
        m(20, 30) to m(21, 45),
        m(22, 0) to m(22, 45)
    )

    /** One-time: replaces saved timetables with the person's own, so old saved times cannot shorten study. */
    fun migrate(c: Context) {
        if (sp(c).getInt("tt_version", 0) >= 1) return
        saveWindows(c, false, defaultSchool)
        saveWindows(c, true, defaultHoliday)
        sp(c).edit().putInt("tt_version", 1).apply()
    }

    private fun sp(c: Context) = c.getSharedPreferences("focus", Context.MODE_PRIVATE)
    private fun key(isHoliday: Boolean) = if (isHoliday) "sched_holiday" else "sched_school"

    fun minutesNow(): Int {
        val c = TrustedClock.calendar()
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
    }

    fun windows(c: Context, isHoliday: Boolean): List<Pair<Int, Int>> {
        val raw = sp(c).getString(key(isHoliday), null)
        if (raw == null) return if (isHoliday) defaultHoliday else defaultSchool
        if (raw.isBlank()) return emptyList()
        val parsed = raw.split(",").mapNotNull { token ->
            val parts = token.trim().split("-")
            if (parts.size != 2) return@mapNotNull null
            val s = parts[0].toIntOrNull() ?: return@mapNotNull null
            val e = parts[1].toIntOrNull() ?: return@mapNotNull null
            if (s in 0..1439 && e in 1..1440 && s < e) s to e else null
        }.sortedBy { it.first }
        return parsed
    }

    fun saveWindows(c: Context, isHoliday: Boolean, list: List<Pair<Int, Int>>) {
        val cleaned = list
            .filter { it.first in 0..1439 && it.second in 1..1440 && it.first < it.second }
            .sortedBy { it.first }
        val encoded = cleaned.joinToString(",") { "${it.first}-${it.second}" }
        sp(c).edit().putString(key(isHoliday), encoded).apply()
    }

    fun current(c: Context, isHoliday: Boolean): Pair<Int, Int>? {
        val n = minutesNow()
        return windows(c, isHoliday).firstOrNull { n >= it.first && n < it.second }
    }

    fun next(c: Context, isHoliday: Boolean): Pair<Int, Int>? {
        val n = minutesNow()
        return windows(c, isHoliday).firstOrNull { it.first > n }
    }

    fun fmt(min: Int): String {
        val h = min / 60
        val h12 = if (h % 12 == 0) 12 else h % 12
        return String.format("%d:%02d %s", h12, min % 60, if (h >= 12) "PM" else "AM")
    }
}
