package com.lockin.app

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Persistent chronological event log (stores latest 100 entries in SharedPreferences).
 */
object EventLog {
    private const val PREF = "lockin_log"
    private const val KEY = "entries"
    private const val MAX_ENTRIES = 100
    private const val SEP = "\u001E" // ASCII record separator

    private fun sp(c: Context) = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    @Synchronized
    fun add(c: Context, message: String) {
        val ts = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(TrustedClock.now()))
        val entry = "$ts  •  $message"
        val current = list(c).toMutableList()
        current.add(0, entry)
        val trimmed = if (current.size > MAX_ENTRIES) current.subList(0, MAX_ENTRIES) else current
        sp(c).edit().putString(KEY, trimmed.joinToString(SEP)).apply()
    }

    @Synchronized
    fun list(c: Context): List<String> {
        val raw = sp(c).getString(KEY, "") ?: ""
        if (raw.isEmpty()) return emptyList()
        return raw.split(SEP).filter { it.isNotBlank() }
    }

    @Synchronized
    fun replaceAll(c: Context, entries: List<String>) {
        val trimmed = if (entries.size > MAX_ENTRIES) entries.subList(0, MAX_ENTRIES) else entries
        sp(c).edit().putString(KEY, trimmed.joinToString(SEP)).apply()
    }

    @Synchronized
    fun clear(c: Context) {
        sp(c).edit().remove(KEY).apply()
    }
}
