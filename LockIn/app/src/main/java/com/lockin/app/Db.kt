package com.lockin.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject

/**
 * Section 14. Structured storage in a real SQLite database (holdfast.db) for timer history and
 * achievements. Settings and daily statistics stay in preferences. Room was not used because it
 * needs extra build plugins; this is the same engine without them. Versioned for later migrations.
 */
object Db {
    private const val VERSION = 1

    private class Helper(c: Context) : SQLiteOpenHelper(c.applicationContext, "holdfast.db", null, VERSION) {
        override fun onCreate(d: SQLiteDatabase) {
            d.execSQL("CREATE TABLE timer_sessions(id INTEGER PRIMARY KEY AUTOINCREMENT, t INTEGER, kind TEXT, seconds INTEGER, completed INTEGER, label TEXT)")
            d.execSQL("CREATE TABLE achievements(id TEXT PRIMARY KEY, t INTEGER)")
        }
        override fun onUpgrade(d: SQLiteDatabase, oldVersion: Int, newVersion: Int) { }
    }

    private var helper: Helper? = null

    @Synchronized
    private fun db(c: Context): SQLiteDatabase {
        val h = helper ?: Helper(c).also { helper = it }
        return h.writableDatabase
    }

    fun addSession(c: Context, kind: String, seconds: Long, completed: Boolean, label: String) {
        val v = ContentValues()
        v.put("t", TrustedClock.now()); v.put("kind", kind); v.put("seconds", seconds)
        v.put("completed", if (completed) 1 else 0); v.put("label", label)
        db(c).insert("timer_sessions", null, v)
    }

    private fun scalar(c: Context, sql: String, args: Array<String> = emptyArray()): Long =
        db(c).rawQuery(sql, args).use { if (it.moveToFirst()) it.getLong(0) else 0L }

    fun completedFocus(c: Context): Long = scalar(c, "SELECT COUNT(*) FROM timer_sessions WHERE kind='focus' AND completed=1")
    fun focusSeconds(c: Context, sinceMs: Long): Long =
        scalar(c, "SELECT COALESCE(SUM(seconds),0) FROM timer_sessions WHERE kind='focus' AND t>=?", arrayOf(sinceMs.toString()))
    fun completedSince(c: Context, sinceMs: Long): Long =
        scalar(c, "SELECT COUNT(*) FROM timer_sessions WHERE kind='focus' AND completed=1 AND t>=?", arrayOf(sinceMs.toString()))

    /** Latest first: time, kind, seconds, completed, label. */
    fun recent(c: Context, n: Int): List<List<String>> {
        val out = ArrayList<List<String>>()
        db(c).rawQuery("SELECT t,kind,seconds,completed,label FROM timer_sessions ORDER BY t DESC LIMIT $n", null).use {
            while (it.moveToNext()) out.add(listOf(it.getString(0), it.getString(1), it.getString(2), it.getString(3), it.getString(4) ?: ""))
        }
        return out
    }

    /** True when newly unlocked. */
    fun unlock(c: Context, id: String): Boolean {
        val v = ContentValues(); v.put("id", id); v.put("t", TrustedClock.now())
        return db(c).insertWithOnConflict("achievements", null, v, SQLiteDatabase.CONFLICT_IGNORE) != -1L
    }

    fun unlocked(c: Context): Map<String, Long> {
        val m = HashMap<String, Long>()
        db(c).rawQuery("SELECT id,t FROM achievements", null).use { while (it.moveToNext()) m[it.getString(0)] = it.getLong(1) }
        return m
    }

    fun status(c: Context): String =
        "SQLite holdfast.db v$VERSION: ${scalar(c, "SELECT COUNT(*) FROM timer_sessions")} timer sessions, ${unlocked(c).size} achievements"

    fun exportAll(c: Context): JSONObject {
        val s = JSONArray()
        db(c).rawQuery("SELECT t,kind,seconds,completed,label FROM timer_sessions ORDER BY t", null).use {
            while (it.moveToNext()) s.put(JSONObject().put("t", it.getLong(0)).put("k", it.getString(1)).put("s", it.getLong(2)).put("c", it.getInt(3)).put("l", it.getString(4) ?: ""))
        }
        val a = JSONArray()
        unlocked(c).forEach { (k, t) -> a.put(JSONObject().put("id", k).put("t", t)) }
        return JSONObject().put("sessions", s).put("achievements", a)
    }

    /** Adds what is missing (same time and kind), never duplicates. */
    fun restoreAll(c: Context, o: JSONObject) {
        val d = db(c)
        o.optJSONArray("sessions")?.let { a ->
            for (i in 0 until a.length()) {
                val r = a.optJSONObject(i) ?: continue
                val have = scalar(c, "SELECT COUNT(*) FROM timer_sessions WHERE t=? AND kind=?", arrayOf(r.optLong("t").toString(), r.optString("k")))
                if (have == 0L) addRaw(d, r)
            }
        }
        o.optJSONArray("achievements")?.let { a ->
            for (i in 0 until a.length()) {
                val r = a.optJSONObject(i) ?: continue
                val v = ContentValues(); v.put("id", r.optString("id")); v.put("t", r.optLong("t"))
                d.insertWithOnConflict("achievements", null, v, SQLiteDatabase.CONFLICT_IGNORE)
            }
        }
    }

    private fun addRaw(d: SQLiteDatabase, r: JSONObject) {
        val v = ContentValues()
        v.put("t", r.optLong("t")); v.put("kind", r.optString("k")); v.put("seconds", r.optLong("s"))
        v.put("completed", r.optInt("c")); v.put("label", r.optString("l"))
        d.insert("timer_sessions", null, v)
    }
}
