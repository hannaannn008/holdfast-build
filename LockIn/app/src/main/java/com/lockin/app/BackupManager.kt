package com.lockin.app

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

/**
 * Full settings & data backup/restore as a single portable .json file.
 * Strictly backwards-compatible with all earlier LockIn backup versions (v1+).
 */
object BackupManager {
    private const val CURRENT_BACKUP_VERSION = 4

    private fun sp(c: Context) = c.getSharedPreferences("backup", Context.MODE_PRIVATE)
    fun lastExport(c: Context): Long = sp(c).getLong("last_export", 0L)
    fun lastRestore(c: Context): Long = sp(c).getLong("last_restore", 0L)

    fun exportToJson(c: Context): String {
        val root = JSONObject()
        root.put("app", "LockIn")
        root.put("backupVersion", CURRENT_BACKUP_VERSION)
        root.put("exportedAt", System.currentTimeMillis())

        root.put("fontKey", Prefs.fontKey(c))
        root.put("accentColor", Prefs.accentColor(c))
        root.put("hueShift", Prefs.hueShiftEnabled(c))
        root.put("autoRedirect", Prefs.autoRedirectEnabled(c))
        root.put("notifBatching", Prefs.notifBatchingEnabled(c))
        root.put("defaultStudyApp", Prefs.defaultStudyApp(c))
        root.put("vacationStart", Prefs.vacationStart(c))
        root.put("vacationEnd", Prefs.vacationEnd(c))

        root.put("schoolSchedule", encodeSchedule(Schedule.windows(c, false)))
        root.put("holidaySchedule", encodeSchedule(Schedule.windows(c, true)))
        root.put("blockedApps", JSONArray(Prefs.blocked(c).sorted()))
        root.put("approvedApps", JSONArray(Prefs.approved(c).sorted()))
        root.put("eventLog", JSONArray(EventLog.list(c)))

        root.put("profiles", Profiles.toJson(c))
        root.put("revisionMissions", Missions.list(c))
        root.put("notificationRules", NotifRules.toJson(c))
        root.put("stats", Stats.exportAll(c))
        root.put("aiControl", AiControl.toJson(c))
        root.put("attempts", Attempts.exportAll(c))
        root.put("database", Db.exportAll(c))
        root.put("targets", JSONObject().put("daily", Progress.dailyMin(c)).put("weekly", Progress.weeklyMin(c)).put("missions", Progress.dailyMissions(c)))

        return root.toString(2)
    }

    fun writeToUri(c: Context, uri: Uri): Boolean {
        return try {
            val json = exportToJson(c)
            c.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                out.write(json.toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: return false
            sp(c).edit().putLong("last_export", TrustedClock.now()).apply()
            EventLog.add(c, "Exported settings backup (.json)")
            true
        } catch (_: Exception) {
            false
        }
    }

    fun restoreFromUri(c: Context, uri: Uri): Boolean {
        return try {
            val raw = c.contentResolver.openInputStream(uri)?.use { inp ->
                inp.bufferedReader(Charsets.UTF_8).readText()
            } ?: return false

            val root = JSONObject(raw)
            // Backwards-compatible: each field is optional and validated independently
            try {
                if (root.has("fontKey")) {
                    val fk = root.optString("fontKey", "times")
                    val validKey = if (UiTheme.fonts.any { it.key == fk }) fk else "times"
                    Prefs.setFontKey(c, validKey)
                }
            } catch (_: Exception) { }

            try {
                if (root.has("accentColor")) {
                    Prefs.setAccentColor(c, root.optInt("accentColor", Prefs.DEFAULT_ACCENT))
                }
            } catch (_: Exception) { }

            try {
                Prefs.setHueShiftEnabled(c, root.optBoolean("hueShift", false))
            } catch (_: Exception) { }

            try {
                if (root.has("autoRedirect")) {
                    Prefs.setAutoRedirectEnabled(c, root.optBoolean("autoRedirect", true))
                }
            } catch (_: Exception) { }

            try {
                if (root.has("notifBatching")) {
                    Prefs.setNotifBatchingEnabled(c, root.optBoolean("notifBatching", true))
                }
            } catch (_: Exception) { }

            try {
                if (root.has("defaultStudyApp")) {
                    Prefs.setDefaultStudyApp(c, root.optString("defaultStudyApp", ""))
                }
            } catch (_: Exception) { }

            try {
                if (root.has("vacationStart") || root.has("vacationEnd")) {
                    val vs = root.optInt("vacationStart", 0)
                    val ve = root.optInt("vacationEnd", 0)
                    if (vs > 0 && ve >= vs) Prefs.setVacation(c, vs, ve) else Prefs.clearVacation(c)
                }
            } catch (_: Exception) { }

            try {
                root.optJSONObject("profiles")?.let { Profiles.restore(c, it) }
                root.optJSONArray("revisionMissions")?.let { Missions.save(c, it) }
                root.optJSONObject("notificationRules")?.let { NotifRules.restore(c, it) }
            } catch (_: Exception) { }

            try {
                root.optJSONArray("schoolSchedule")?.let {
                    Schedule.saveWindows(c, false, decodeSchedule(it))
                }
            } catch (_: Exception) { }

            try {
                root.optJSONArray("holidaySchedule")?.let {
                    Schedule.saveWindows(c, true, decodeSchedule(it))
                }
            } catch (_: Exception) { }

            try {
                root.optJSONArray("blockedApps")?.let {
                    Prefs.setBlocked(c, decodeStringSet(it))
                }
            } catch (_: Exception) { }

            try {
                root.optJSONArray("approvedApps")?.let {
                    Prefs.setApproved(c, decodeStringSet(it))
                }
            } catch (_: Exception) { }

            try {
                root.optJSONArray("eventLog")?.let { arr ->
                    val entries = ArrayList<String>()
                    for (i in 0 until arr.length()) {
                        val s = arr.optString(i, "")
                        if (s.isNotBlank()) entries.add(s)
                    }
                    EventLog.replaceAll(c, entries)
                }
            } catch (_: Exception) { }

            try {
                root.optJSONObject("stats")?.let { Stats.restoreAll(c, it) }
            } catch (_: Exception) { }

            try {
                root.optJSONObject("aiControl")?.let { AiControl.restore(c, it) }
                root.optJSONArray("attempts")?.let { Attempts.restoreAll(c, it) }
                root.optJSONObject("database")?.let { Db.restoreAll(c, it) }
                root.optJSONObject("targets")?.let { if (!Prefs.inRawSession(c)) { Progress.setDailyMin(c, it.optInt("daily", 240)); Progress.setWeeklyMin(c, it.optInt("weekly", 1200)); Progress.setDailyMissions(c, it.optInt("missions", 2)) } }
            } catch (_: Exception) { }

            sp(c).edit().putLong("last_restore", TrustedClock.now()).apply()
            EventLog.add(c, "Restored settings from backup (.json)")
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun encodeSchedule(list: List<Pair<Int, Int>>): JSONArray {
        val arr = JSONArray()
        for ((s, e) in list) {
            arr.put(JSONObject().put("start", s).put("end", e))
        }
        return arr
    }

    private fun decodeSchedule(arr: JSONArray): List<Pair<Int, Int>> {
        val out = ArrayList<Pair<Int, Int>>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val s = o.optInt("start", -1)
            val e = o.optInt("end", -1)
            if (s in 0..1439 && e in 1..1440 && s < e) out.add(s to e)
        }
        return out
    }

    private fun decodeStringSet(arr: JSONArray): Set<String> {
        val out = HashSet<String>()
        for (i in 0 until arr.length()) {
            val s = arr.optString(i, "")
            if (s.isNotBlank()) out.add(s)
        }
        return out
    }
}
