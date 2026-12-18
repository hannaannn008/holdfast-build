package com.lockin.app

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class DiscReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        Discipline.act(c, i.getStringExtra("act") ?: "", i.getStringExtra("wid") ?: "")
    }
}

/** v0.3 study-discipline engine. Independent of the blocking code; driven by tick() from both services. */
object Discipline {
    private val quips = listOf(
        "You opened this phone for a reason. Remember what it was?",
        "Another app won't solve your Mathematics backlog.",
        "Your PYQs are waiting.",
        "Back to work. One question at a time.",
        "You have a timetable. Now follow it."
    )
    private var quipI = 0
    @Volatile private var fg = ""
    private var lastTick = 0L
    private var lastNudge = 0L
    private var idleMs = 0L
    private var idleLvl = 0
    private var safeCache: Set<String>? = null

    private fun d(c: Context) = c.getSharedPreferences("disc", Context.MODE_PRIVATE)
    private fun nm(c: Context) = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private fun gL(c: Context, w: String, f: String) = d(c).getLong("$w.$f", 0L)
    private fun gS(c: Context, w: String, f: String) = d(c).getString("$w.$f", "") ?: ""
    private fun pL(c: Context, w: String, f: String, v: Long) { d(c).edit().putLong("$w.$f", v).apply() }
    private fun pS(c: Context, w: String, f: String, v: String) { d(c).edit().putString("$w.$f", v).apply() }
    private fun addL(c: Context, w: String, f: String, v: Long) { pL(c, w, f, gL(c, w, f) + v) }
    private fun dayKey(): String {
        val k = TrustedClock.calendar()
        return "${k.get(Calendar.YEAR)}-${k.get(Calendar.DAY_OF_YEAR)}"
    }
    private fun winMillis(min: Int): Long {
        val k = TrustedClock.calendar()
        k.set(Calendar.HOUR_OF_DAY, min / 60); k.set(Calendar.MINUTE, min % 60)
        k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0)
        return k.timeInMillis
    }

    fun setFg(pkg: String) {
        if (pkg.contains("inputmethod") || pkg.contains("keyboard") || pkg == "com.android.systemui") return
        fg = pkg
    }

    fun tick(c: Context) {
        val now = TrustedClock.now()
        if (now - lastTick < 900) return
        try { NotificationBatcher.tickTransition(c) } catch (_: Exception) { }
        val dt = if (lastTick == 0L) 0L else minOf(now - lastTick, 5000L)
        lastTick = now
        val cur = if (Prefs.isVacationActive(c)) null else Schedule.current(c, Prefs.isHoliday(c))
        val wid = if (cur != null) dayKey() + "_" + cur.first else ""
        val sp = d(c)
        val prev = sp.getString("activeWin", "") ?: ""
        if (prev != "" && prev != wid) closeWindow(c, prev)
        if (cur == null) { if (prev != "") sp.edit().putString("activeWin", "").apply(); return }
        if (prev != wid) openWindow(c, wid)

        val screenOn = (c.getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive
        val safe = safeCache ?: Prefs.safePkgs(c).also { safeCache = it }
        val pkg = fg
        var cat = 'X'
        if (screenOn) cat = if (pkg.isEmpty() || pkg in safe) 'N' else if (pkg in Prefs.approved(c)) 'A' else 'U'
        when (cat) {
            'A' -> { addL(c, wid, "ap", dt); idleMs = 0; idleLvl = 0; nm(c).cancel(22) }
            'U' -> { addL(c, wid, "un", dt); idleMs = 0; idleLvl = 0 }
            'N' -> idleMs += dt
        }

        if (gS(c, wid, "st") == "BREAK" && now > sp.getLong("breakUntil", 0L)) pS(c, wid, "st", "NOT")
        val st = gS(c, wid, "st")
        if (sp.getString("pausedWin", "") == wid || st == "BREAK") return

        // Mid-study idle, check-in, and unapproved-app nag notifications intentionally removed
        // so LockIn stays quiet during study sessions.
    }

    private fun openWindow(c: Context, wid: String) {
        d(c).edit().putString("activeWin", wid).apply()
        idleMs = 0; idleLvl = 0
        nm(c).cancel(23) // ensure legacy persistent notification is never shown
        nm(c).cancel(Notifier.BREAK_ID)
        val pm = d(c).getString("pendingMission", "") ?: ""
        if (pm != "") { pS(c, wid, "mis", pm); d(c).edit().putString("pendingMission", "").apply() }
        val m = gS(c, wid, "mis")
        val cur = Schedule.current(c, Prefs.isHoliday(c))
        val untilStr = if (cur != null) "Until ${Schedule.fmt(cur.second)}. " else ""
        EventLog.add(c, "Study session started ($untilStr".trimEnd() + ")")
        post(c, 20, "Study Session Started",
            untilStr + (if (m != "") "Mission: $m" else "Set a mission in Holdfast and begin."),
            Notifier.CH_SESSION, false, 600000L,
            listOf("At Desk" to pi(c, "start", wid), "Not Started" to pi(c, "notstarted", wid)))
    }

    private fun closeWindow(c: Context, wid: String) {
        for (id in listOf(20, 21, 22, 23)) nm(c).cancel(id)
        val start = wid.substringAfter("_").toIntOrNull() ?: 0
        val len = (Schedule.windows(c, true).firstOrNull { it.first == start }?.let { it.second - it.first } ?: 60) * 60000L
        val s = gS(c, wid, "st")
        val checked = gL(c, wid, "chk") > 0L || s == "DESK" || s == "ELSE"
        val ok = checked && gL(c, wid, "un") <= len / 10
        val sp = d(c)
        sp.edit().putInt("streak", if (ok) sp.getInt("streak", 0) + 1 else 0).apply()
        val m = gS(c, wid, "mis")
        if (wid.startsWith(dayKey() + "_")) {
            EventLog.add(c, "Study session ended — Break time")
            Notifier.notifyBreakStarted(c)
        }
        if (m != "" && gS(c, wid, "res") == "" && sp.getString("endedWin", "") != wid && wid.startsWith(dayKey() + "_")) {
            post(c, 30, "Mission check-in", m, Notifier.CH_SESSION, false, 0L,
                listOf("Completed" to pi(c, "done", wid), "Partial" to pi(c, "part", wid), "Not Done" to pi(c, "no", wid)))
        }
    }

    fun postControl(c: Context, wid: String) {
        // Persistent ongoing notification intentionally disabled so LockIn stays clean in the background.
        nm(c).cancel(23)
    }

    fun act(c: Context, a: String, w: String) {
        val sp = d(c)
        val wid = if (w != "") w else (sp.getString("activeWin", "") ?: "")
        val now = TrustedClock.now()
        when (a) {
            "pause" -> { if (wid != "") { sp.edit().putString("pausedWin", wid).apply(); nm(c).cancel(21); nm(c).cancel(22); EventLog.add(c, "Discipline reminders paused") }; postControl(c, wid) }
            "resume" -> { sp.edit().putString("pausedWin", "").putString("endedWin", "").apply(); EventLog.add(c, "Discipline reminders resumed"); postControl(c, wid) }
            "end" -> {
                sp.edit().putString("pausedWin", wid).putString("endedWin", wid).apply()
                for (id in listOf(20, 21, 22)) nm(c).cancel(id)
                if (wid != "") EventLog.add(c, "Discipline tracking ended for window")
                postControl(c, wid)
            }
            "start" -> setStatus(c, "DESK")
            "notstarted" -> setStatus(c, "NOT")
            "cont" -> { sp.edit().putLong("snooze", now + 600000L).apply(); nm(c).cancel(22) }
            "brk" -> { setStatus(c, "BREAK"); nm(c).cancel(22) }
            "done" -> { pS(c, wid, "res", "DONE"); nm(c).cancel(30) }
            "part" -> { pS(c, wid, "res", "PART"); nm(c).cancel(30) }
            "no" -> { pS(c, wid, "res", "NO"); nm(c).cancel(30) }
        }
    }

    fun isWindowRunning(c: Context): Boolean = (d(c).getString("activeWin", "") ?: "").isNotEmpty()

    fun currentStatus(c: Context): String {
        val wid = d(c).getString("activeWin", "") ?: ""
        return if (wid.isEmpty()) "" else gS(c, wid, "st")
    }

    fun isRemindersPaused(c: Context): Boolean {
        val wid = d(c).getString("activeWin", "") ?: ""
        return wid.isNotEmpty() && d(c).getString("pausedWin", "") == wid
    }

    /** DESK / ELSE / NOT / BREAK for the running window. Returns false if no window is running. */
    fun setStatus(c: Context, s: String): Boolean {
        val wid = d(c).getString("activeWin", "") ?: ""
        if (wid == "") return false
        pS(c, wid, "st", s)
        if ((s == "DESK" || s == "ELSE") && gL(c, wid, "chk") == 0L) pL(c, wid, "chk", TrustedClock.now())
        if (s == "BREAK") d(c).edit().putLong("breakUntil", TrustedClock.now() + 900000L).apply()
        nm(c).cancel(20); nm(c).cancel(21)
        val label = when (s) {
            "DESK" -> "At Desk"; "ELSE" -> "Elsewhere"; "NOT" -> "Not Started"; "BREAK" -> "On Break"; else -> s
        }
        EventLog.add(c, "Status set to $label")
        return true
    }

    fun saveMission(c: Context, text: String) {
        val wid = d(c).getString("activeWin", "") ?: ""
        if (wid != "") pS(c, wid, "mis", text) else d(c).edit().putString("pendingMission", text).apply()
    }

    fun currentMission(c: Context): String {
        val wid = d(c).getString("activeWin", "") ?: ""
        return if (wid != "") gS(c, wid, "mis") else (d(c).getString("pendingMission", "") ?: "")
    }

    fun stateLine(c: Context): String {
        val wid = d(c).getString("activeWin", "") ?: ""
        if (wid == "") {
            val pm = d(c).getString("pendingMission", "") ?: ""
            return "Discipline: no study window running" + (if (pm != "") "\nMission for next window: $pm" else "")
        }
        val s = when (gS(c, wid, "st")) {
            "DESK" -> "AT STUDY DESK"; "ELSE" -> "STUDYING ELSEWHERE"; "NOT" -> "NOT STARTED"; "BREAK" -> "ON BREAK"
            else -> "not checked in"
        }
        val p = if (d(c).getString("pausedWin", "") == wid) "PAUSED" else "ON"
        val m = gS(c, wid, "mis")
        return "Status: $s | Reminders: $p\n" + (if (m != "") "Mission: $m" else "Mission: none (set one below)")
    }

    fun summary(c: Context): String {
        val hol = Prefs.isHoliday(c); val day = dayKey(); val now = TrustedClock.now()
        var sched = 0; var elapsed = 0L; var ap = 0L; var un = 0L; var rem = 0L
        var started = 0; var checked = 0; var missions = 0
        val times = ArrayList<String>()
        val f = SimpleDateFormat("h:mm a", Locale.getDefault())
        for (w in Schedule.windows(c, hol)) {
            sched += w.second - w.first
            val st = winMillis(w.first); val en = winMillis(w.second)
            if (now < st) continue
            started++
            elapsed += minOf(now, en) - st
            val wid = day + "_" + w.first
            ap += gL(c, wid, "ap"); un += gL(c, wid, "un"); rem += gL(c, wid, "rem")
            val chk = gL(c, wid, "chk"); val s = gS(c, wid, "st")
            if (chk > 0L || s == "DESK" || s == "ELSE") checked++
            if (chk > 0L) times.add(f.format(Date(chk)))
            if (gS(c, wid, "res") == "DONE") missions++
        }
        val idle = maxOf(0L, elapsed - ap - un)
        val score = if (started == 0) "n/a" else {
            val att = checked.toDouble() / started
            val dis = 1.0 - minOf(1.0, (un.toDouble() / maxOf(1L, elapsed)) * 2)
            Math.round(100 * (0.5 * att + 0.5 * dis)).toString() + "/100"
        }
        return "TODAY - scheduled ${sched / 60}h ${sched % 60}m\n" +
            "Check-ins: " + (if (times.isEmpty()) "none yet" else times.joinToString(", ")) + "\n" +
            "Approved-app time: ${ap / 60000}m (foreground only, not proof of studying)\n" +
            "Unapproved-app time: ${un / 60000}m\n" +
            "Idle/unverified: ${idle / 60000}m (not necessarily wasted)\n" +
            "Reminders sent: $rem | Missions completed: $missions\n" +
            "Discipline score: $score (rough guide)\n" +
            "Successful windows in a row: ${d(c).getInt("streak", 0)}"
    }

    private fun nudge(c: Context, wid: String, title: String, body: String, brk: Boolean) {
        lastNudge = System.currentTimeMillis()
        val quip = quips[quipI++ % quips.size]
        val acts = ArrayList<Pair<String, PendingIntent>>()
        acts.add("RETURN TO STUDY" to returnPi(c))
        if (brk) acts.add("TAKE A 15-MIN BREAK" to pi(c, "brk", wid)) else acts.add("CONTINUE FOR 10 MINUTES" to pi(c, "cont", wid))
        acts.add("PAUSE DISCIPLINE REMINDERS" to pi(c, "pause", wid))
        post(c, 22, title, body + "\n\n" + quip, Notifier.CH_NUDGE, false, 180000L, acts)
    }

    private fun pi(c: Context, a: String, wid: String): PendingIntent {
        val i = Intent(c, DiscReceiver::class.java).putExtra("act", a).putExtra("wid", wid)
        return PendingIntent.getBroadcast(c, a.hashCode(), i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun returnPi(c: Context): PendingIntent {
        val i = Prefs.approved(c).mapNotNull { c.packageManager.getLaunchIntentForPackage(it) }.firstOrNull()
            ?: Intent(c, MainActivity::class.java)
        return PendingIntent.getActivity(c, 7001, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun post(c: Context, id: Int, title: String, text: String, ch: String, ongoing: Boolean,
                     timeout: Long, acts: List<Pair<String, PendingIntent>>) {
        Notifier.channels(c)
        val openPi = PendingIntent.getActivity(
            c, 7000 + id, Intent(c, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val b = Notification.Builder(c, ch)
            .setSmallIcon(R.drawable.ic_notif_lock)
            .setColor(Prefs.accentColor(c))
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(openPi)
            .setAutoCancel(!ongoing)
            .setOngoing(ongoing)
            .setOnlyAlertOnce(true)
        if (timeout > 0L) b.setTimeoutAfter(timeout)
        for (a in acts) b.addAction(0, a.first, a.second)
        nm(c).notify(id, b.build())
    }
}
