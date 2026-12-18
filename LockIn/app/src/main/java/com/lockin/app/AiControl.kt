package com.lockin.app

import android.app.Activity
import android.app.AlertDialog
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Section 6, AI Focus Control. Off until the person switches it on.
 *
 * - AI app manager: built-in AI apps plus any app the person adds.
 * - A shared daily budget (minutes across all AI apps) and a limit for each AI session.
 * - Opening an AI app asks for an objective and a length first, then the session runs.
 * - Mid-session check-in, warnings before the limit, a cooldown after a session, and reports.
 * - Loosening the limits is locked during focus sessions, cooldowns and once the budget is used.
 *
 * Time in AI apps is counted from the foreground app, checked by the Accessibility service every
 * 2 seconds (or by the backup monitor). Without either, nothing here can run.
 */
object AiControl {
    val BUDGETS = listOf(15, 30, 45, 60, 90, 120, 180, 0) // 0 = no daily limit
    val SESSIONS = listOf(5, 10, 15, 20, 30, 45, 60)
    val COOLDOWNS = listOf(0, 5, 10, 15, 30, 60)

    private const val IDLE_END_MS = 3 * 60_000L // leaving AI apps this long ends the session
    const val WARN_ID = 28
    const val CHECKIN_ID = 29

    enum class Verdict { ALLOW, ASK, COOLDOWN, BUDGET }

    private fun sp(c: Context) = c.getSharedPreferences("aictl", Context.MODE_PRIVATE)

    // --- Settings ---

    fun enabled(c: Context) = sp(c).getBoolean("enabled", false)
    fun setEnabled(c: Context, on: Boolean) {
        sp(c).edit().putBoolean("enabled", on).apply()
        if (!on) endSession(c, "off")
        EventLog.add(c, if (on) "AI Focus Control switched on" else "AI Focus Control switched off")
    }

    fun budgetMin(c: Context) = sp(c).getInt("budget_min", 60)
    fun setBudgetMin(c: Context, v: Int) { sp(c).edit().putInt("budget_min", v).apply() }
    fun sessionMin(c: Context) = sp(c).getInt("session_min", 15)
    fun setSessionMin(c: Context, v: Int) { sp(c).edit().putInt("session_min", v).apply() }
    fun cooldownMin(c: Context) = sp(c).getInt("cooldown_min", 10)
    fun setCooldownMin(c: Context, v: Int) { sp(c).edit().putInt("cooldown_min", v).apply() }
    fun needObjective(c: Context) = sp(c).getBoolean("need_obj", true)
    fun setNeedObjective(c: Context, v: Boolean) { sp(c).edit().putBoolean("need_obj", v).apply() }
    fun checkins(c: Context) = sp(c).getBoolean("checkin", true)
    fun setCheckins(c: Context, v: Boolean) { sp(c).edit().putBoolean("checkin", v).apply() }
    fun warnings(c: Context) = sp(c).getBoolean("warn", true)
    fun setWarnings(c: Context, v: Boolean) { sp(c).edit().putBoolean("warn", v).apply() }

    /** Session limit set for one app, 0 = use the default. */
    fun appLimitMin(c: Context, pkg: String) = sp(c).getInt("lim:$pkg", 0)
    fun setAppLimit(c: Context, pkg: String, minutes: Int) { sp(c).edit().putInt("lim:$pkg", minutes).apply() }
    fun effectiveLimitMin(c: Context, pkg: String): Int = appLimitMin(c, pkg).let { if (it > 0) it else sessionMin(c) }

    // --- AI app manager ---

    private fun stringSet(c: Context, key: String): MutableSet<String> =
        HashSet<String>(sp(c).getStringSet(key, emptySet()) ?: emptySet<String>())

    /** Every AI app Holdfast manages: the built-in list, minus hidden ones, plus added ones. */
    fun apps(c: Context): Set<String> = (AiApps.packages - stringSet(c, "hidden")) + stringSet(c, "extra")

    fun isAi(c: Context, pkg: String) = pkg in apps(c)

    fun addApps(c: Context, pkgs: Set<String>) {
        val extra = stringSet(c, "extra"); extra.addAll(pkgs.filter { it !in AiApps.packages })
        val hidden = stringSet(c, "hidden"); hidden.removeAll(pkgs)
        sp(c).edit().putStringSet("extra", HashSet<String>(extra)).putStringSet("hidden", HashSet<String>(hidden)).apply()
    }

    fun removeApp(c: Context, pkg: String) {
        val extra = stringSet(c, "extra"); extra.remove(pkg)
        val hidden = stringSet(c, "hidden"); if (pkg in AiApps.packages) hidden.add(pkg)
        sp(c).edit().putStringSet("extra", HashSet<String>(extra)).putStringSet("hidden", HashSet<String>(hidden))
            .remove("lim:$pkg").apply()
    }

    /** Managed apps that are installed on this phone, as package to name. */
    fun installed(c: Context): List<Pair<String, String>> =
        apps(c).filter { c.packageManager.getLaunchIntentForPackage(it) != null }
            .map { it to Insights.app(c, it) }.sortedBy { it.second.lowercase() }

    // --- Budget, session and cooldown state ---

    fun usedTodaySec(c: Context): Long = Stats.read(c, 0).optLong("aisec")

    fun budgetLeftSec(c: Context): Long =
        if (budgetMin(c) <= 0) Long.MAX_VALUE else maxOf(0L, budgetMin(c) * 60L - usedTodaySec(c))

    fun sessionActive(c: Context) = sp(c).getLong("s_start", 0L) > 0L
    fun sessionObjective(c: Context): String = sp(c).getString("s_obj", "") ?: ""
    fun sessionLeftSec(c: Context): Long = maxOf(0L, sp(c).getLong("s_limit", 0L) - sp(c).getLong("s_used", 0L))
    fun cooldownLeftSec(c: Context): Long = maxOf(0L, (sp(c).getLong("cool_until", 0L) - TrustedClock.now()) / 1000L)

    /** Longest session allowed right now for this app: its limit, and never more than the budget left. */
    fun maxSessionSec(c: Context, pkg: String): Long = minOf(effectiveLimitMin(c, pkg) * 60L, budgetLeftSec(c))

    /** Lengths offered when a session starts. The longest is the most allowed right now. */
    fun minuteChoices(c: Context, pkg: String): List<Int> {
        val max = (maxSessionSec(c, pkg) / 60L).toInt().coerceAtLeast(1)
        return SESSIONS.filter { it < max }.takeLast(3) + max
    }

    /** True when limits may not be loosened: focus session, cooldown running or budget used. */
    fun locked(c: Context): Boolean =
        Prefs.inRawSession(c) || cooldownLeftSec(c) > 0L || (budgetMin(c) > 0 && budgetLeftSec(c) <= 0L)

    fun budgetLoosens(old: Int, new: Int) = (if (new == 0) Int.MAX_VALUE else new) > (if (old == 0) Int.MAX_VALUE else old)

    fun startSession(c: Context, pkg: String, objective: String, minutes: Int) {
        val limit = minOf(minutes * 60L, maxSessionSec(c, pkg))
        sp(c).edit().putLong("s_start", TrustedClock.now()).putString("s_obj", objective).putString("s_pkg", pkg)
            .putLong("s_limit", limit).putLong("s_used", 0L).putLong("s_last_fg", TrustedClock.now())
            .putInt("s_flags", 0).apply()
        Stats.add(c, "ai_sessions")
        EventLog.add(c, "AI session started in ${Insights.app(c, pkg)} (${limit / 60} min)" +
            if (objective.isNotEmpty()) ": $objective" else "")
    }

    /** Ends the session. A cooldown follows a session that reached its limit or used half of its time. */
    fun endSession(c: Context, reason: String) {
        if (!sessionActive(c)) return
        val p = sp(c)
        val used = p.getLong("s_used", 0L)
        val limit = p.getLong("s_limit", 0L)
        val pkg = p.getString("s_pkg", "") ?: ""
        val obj = p.getString("s_obj", "") ?: ""
        log(c, obj, pkg, used, reason)
        val cool = cooldownMin(c)
        val halfUsed = limit > 0L && used * 2 >= limit
        val startCooldown = cool > 0 && when (reason) {
            "limit", "budget" -> true
            "closed", "done" -> halfUsed
            else -> false
        }
        val e = p.edit().putLong("s_start", 0L).putLong("s_used", 0L).putLong("s_limit", 0L).putString("s_obj", "")
        if (startCooldown) e.putLong("cool_until", TrustedClock.now() + cool * 60_000L)
        e.apply()
        if (reason == "limit" || reason == "budget") Stats.add(c, "ai_limit_hits")
        EventLog.add(c, "AI session ended (${endText(reason)}, ${used / 60} min used)" +
            if (startCooldown) ", cooldown $cool min" else "")
        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(CHECKIN_ID); nm.cancel(WARN_ID)
    }

    fun endText(reason: String) = when (reason) {
        "limit" -> "limit reached"
        "budget" -> "daily budget used"
        "closed" -> "closed"
        "done" -> "ended by you"
        "off" -> "control switched off"
        else -> reason
    }

    /** The "End AI session" button on the check-in notification. */
    fun endByUser(c: Context) {
        val pkg = sp(c).getString("s_pkg", "") ?: ""
        Stats.add(c, "ai_checkin_end")
        endSession(c, "done")
        if (pkg.isNotEmpty()) Blocker.kill(c, pkg)
    }

    fun declined(c: Context, pkg: String) {
        Attempts.record(c, pkg, "ai")
        Attempts.setOutcome(c, "declined")
        Stats.add(c, "ai_declined")
        EventLog.add(c, "Declined an AI session in ${Insights.app(c, pkg)}")
        Blocker.kill(c, pkg)
    }

    // --- Enforcement ---

    @Volatile private var lastGuard = 0L
    @Volatile private var lastTick = 0L
    private var carryMs = 0L

    fun verdict(c: Context, pkg: String): Verdict {
        if (Prefs.isVacationActive(c)) return Verdict.ALLOW
        if (sessionActive(c) && TrustedClock.now() - sp(c).getLong("s_last_fg", 0L) > IDLE_END_MS) endSession(c, "closed")
        if (budgetMin(c) > 0 && budgetLeftSec(c) <= 0L) {
            endSession(c, "budget")
            return Verdict.BUDGET
        }
        if (cooldownLeftSec(c) > 0L) return Verdict.COOLDOWN
        if (sessionActive(c)) {
            if (sessionLeftSec(c) > 0L) return Verdict.ALLOW
            endSession(c, "limit")
            return if (cooldownLeftSec(c) > 0L) Verdict.COOLDOWN else Verdict.ASK
        }
        return Verdict.ASK
    }

    fun denyText(c: Context, v: Verdict): String = when (v) {
        Verdict.COOLDOWN -> {
            val s = cooldownLeftSec(c)
            "AI cooldown: ${s / 60}m ${s % 60}s before AI apps open again."
        }
        Verdict.BUDGET -> "Daily AI budget of ${budgetMin(c)} min is used. AI apps open again tomorrow."
        else -> ""
    }

    /**
     * Called when an app comes to the front. Returns true when it asked for an objective or stopped the app,
     * so the caller must do nothing more with this event.
     */
    fun guard(c: Context, pkg: String): Boolean {
        if (!enabled(c) || !isAi(c, pkg)) return false
        if (BlockActivity.isVisible || AiObjectiveActivity.visible) return false
        // Apps already blocked by the focus engine are handled there.
        if (FocusEngine.shouldBlock(c, pkg, Prefs.blocked(c))) return false
        val now = SystemClock.elapsedRealtime()
        if (now - lastGuard < 1200L) return false
        val v = verdict(c, pkg)
        if (v == Verdict.ALLOW) {
            sp(c).edit().putLong("s_last_fg", TrustedClock.now()).apply()
            return false
        }
        lastGuard = now
        if (v == Verdict.ASK) {
            if (!needObjective(c)) {
                startSession(c, pkg, "", minuteChoices(c, pkg).last())
                return false
            }
            try {
                c.startActivity(
                    Intent(c, AiObjectiveActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                        .putExtra("pkg", pkg)
                )
            } catch (_: Exception) { }
            return true
        }
        Stats.add(c, "ai_denied")
        Blocker.after(c, pkg, false, denyText(c, v))
        return true
    }

    /**
     * Called every 2 seconds with the app on screen ("" when unknown). Counts time in AI apps against the
     * session and the daily budget, sends the check-in and warnings, and ends the session at its limit.
     */
    @Synchronized
    fun tick(c: Context, fgPkg: String) {
        val now = SystemClock.elapsedRealtime()
        val dt = if (lastTick == 0L) 0L else now - lastTick
        lastTick = now
        if (!enabled(c)) { carryMs = 0L; return }
        val onAi = fgPkg.isNotEmpty() && isAi(c, fgPkg)
        if (!sessionActive(c)) {
            carryMs = 0L
            if (onAi) guard(c, fgPkg)
            return
        }
        if (!onAi) {
            if (TrustedClock.now() - sp(c).getLong("s_last_fg", 0L) > IDLE_END_MS) endSession(c, "closed")
            return
        }
        sp(c).edit().putLong("s_last_fg", TrustedClock.now()).apply()
        if (dt in 1L..10_000L) {
            carryMs += dt
            val sec = carryMs / 1000L
            if (sec > 0L) {
                carryMs -= sec * 1000L
                val p = sp(c)
                p.edit().putLong("s_used", p.getLong("s_used", 0L) + sec).apply()
                Stats.add(c, "aisec", sec)
                Stats.add(c, "aiapp_sec:$fgPkg", sec)
            }
        }
        afterUsage(c, fgPkg)
    }

    private fun afterUsage(c: Context, pkg: String) {
        val p = sp(c)
        val used = p.getLong("s_used", 0L)
        val limit = p.getLong("s_limit", 0L)
        val left = sessionLeftSec(c)
        val budgetGone = budgetMin(c) > 0 && budgetLeftSec(c) <= 0L
        if (left <= 0L || budgetGone) {
            endSession(c, if (budgetGone) "budget" else "limit")
            val msg = when {
                budgetGone -> denyText(c, Verdict.BUDGET)
                cooldownLeftSec(c) > 0L -> "AI session limit reached. " + denyText(c, Verdict.COOLDOWN)
                else -> "AI session limit reached. Open the AI app again to start a new session."
            }
            Blocker.after(c, pkg, false, msg)
            return
        }
        var flags = p.getInt("s_flags", 0)
        val obj = sessionObjective(c).ifEmpty { "your AI session" }
        if (checkins(c) && limit >= 240L && used * 2 >= limit && (flags and 1) == 0) {
            flags = flags or 1
            post(c, CHECKIN_ID, "AI check-in", "Still on track with: $obj? ${left / 60 + 1} min left.",
                "On track" to act(c, 31, "ok"), "End AI session" to act(c, 32, "end"))
        }
        if (warnings(c) && limit > 150L && left <= 120L && (flags and 2) == 0) {
            flags = flags or 2
            post(c, WARN_ID, "AI session ending soon", "About 2 minutes left. Finish your question.")
        }
        if (warnings(c) && left <= 30L && (flags and 4) == 0) {
            flags = flags or 4
            post(c, WARN_ID, "AI session ending", "30 seconds left.")
        }
        if (warnings(c) && budgetMin(c) > 0 && usedTodaySec(c) * 100L >= budgetMin(c) * 60L * 80L &&
            p.getInt("warn80_day", 0) != Prefs.todayYmd()) {
            p.edit().putInt("warn80_day", Prefs.todayYmd()).apply()
            post(c, WARN_ID, "AI budget almost used", "${budgetLeftSec(c) / 60} min of today's ${budgetMin(c)} min budget left.")
        }
        if (flags != p.getInt("s_flags", 0)) p.edit().putInt("s_flags", flags).apply()
    }

    private fun act(c: Context, code: Int, what: String): PendingIntent = PendingIntent.getBroadcast(
        c, code, Intent(c, AiReceiver::class.java).putExtra("act", what),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun post(c: Context, id: Int, title: String, body: String, vararg actions: Pair<String, PendingIntent>) {
        Notifier.channels(c)
        val open = PendingIntent.getActivity(
            c, 33, Intent(c, AiControlActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val b = Notification.Builder(c, Notifier.CH_NUDGE)
            .setSmallIcon(R.drawable.ic_notif_lock)
            .setColor(Prefs.accentColor(c))
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setTimeoutAfter(10 * 60_000L)
        for ((label, pi) in actions) b.addAction(Notification.Action.Builder(null, label, pi).build())
        (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(id, b.build())
    }

    // --- Session log ---

    private fun logArray(c: Context): JSONArray =
        try { JSONArray(sp(c).getString("log", "[]") ?: "[]") } catch (_: Exception) { JSONArray() }

    private fun log(c: Context, objective: String, pkg: String, seconds: Long, reason: String) {
        val a = logArray(c)
        a.put(JSONObject().put("t", TrustedClock.now()).put("o", objective).put("p", pkg).put("s", seconds).put("e", reason))
        if (a.length() > 200) {
            val keep = JSONArray()
            for (i in a.length() - 200 until a.length()) keep.put(a.get(i))
            sp(c).edit().putString("log", keep.toString()).apply()
        } else sp(c).edit().putString("log", a.toString()).apply()
    }

    fun recentSessions(c: Context, n: Int): List<String> {
        val a = logArray(c)
        val fmt = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault())
        return (a.length() - 1 downTo maxOf(0, a.length() - n)).mapNotNull { i ->
            a.optJSONObject(i)?.let {
                val obj = it.optString("o").ifEmpty { "no objective" }
                "${fmt.format(Date(it.optLong("t")))}  ${Insights.app(c, it.optString("p"))}  ${it.optLong("s") / 60} min\n" +
                    "$obj (${endText(it.optString("e"))})"
            }
        }
    }

    // --- Backup ---

    fun toJson(c: Context): JSONObject = JSONObject()
        .put("enabled", enabled(c)).put("budget", budgetMin(c)).put("session", sessionMin(c))
        .put("cooldown", cooldownMin(c)).put("objective", needObjective(c))
        .put("checkins", checkins(c)).put("warnings", warnings(c))
        .put("extra", JSONArray(stringSet(c, "extra").sorted())).put("hidden", JSONArray(stringSet(c, "hidden").sorted()))
        .put("limits", JSONObject().also { o -> for (p in apps(c)) appLimitMin(c, p).takeIf { it > 0 }?.let { o.put(p, it) } })
        .put("log", logArray(c))

    /** Settings are restored only when no focus session or cooldown is running, so a restore cannot loosen limits. */
    fun restore(c: Context, o: JSONObject) {
        if (!locked(c)) {
            val e = sp(c).edit()
            if (o.has("enabled")) e.putBoolean("enabled", o.optBoolean("enabled"))
            if (o.has("budget")) e.putInt("budget_min", o.optInt("budget", 60))
            if (o.has("session")) e.putInt("session_min", o.optInt("session", 15))
            if (o.has("cooldown")) e.putInt("cooldown_min", o.optInt("cooldown", 10))
            if (o.has("objective")) e.putBoolean("need_obj", o.optBoolean("objective", true))
            if (o.has("checkins")) e.putBoolean("checkin", o.optBoolean("checkins", true))
            if (o.has("warnings")) e.putBoolean("warn", o.optBoolean("warnings", true))
            fun strings(key: String): Set<String> =
                o.optJSONArray(key)?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }.toSet() } ?: emptySet()
            if (o.has("extra")) e.putStringSet("extra", HashSet<String>(strings("extra")))
            if (o.has("hidden")) e.putStringSet("hidden", HashSet<String>(strings("hidden")))
            o.optJSONObject("limits")?.let { l -> for (k in l.keys()) e.putInt("lim:$k", l.optInt(k, 0)) }
            e.apply()
        }
        val incoming = o.optJSONArray("log") ?: return
        val have = logArray(c)
        val seen = HashSet<Long>()
        for (i in 0 until have.length()) have.optJSONObject(i)?.let { seen.add(it.optLong("t")) }
        val merged = ArrayList<JSONObject>()
        for (i in 0 until have.length()) have.optJSONObject(i)?.let { merged.add(it) }
        for (i in 0 until incoming.length()) incoming.optJSONObject(i)?.let { if (seen.add(it.optLong("t"))) merged.add(it) }
        val sorted = merged.sortedBy { it.optLong("t") }.takeLast(200)
        val out = JSONArray()
        sorted.forEach { out.put(it) }
        sp(c).edit().putString("log", out.toString()).apply()
    }

    // --- Text for screens and reports ---

    fun budgetText(c: Context): String =
        if (budgetMin(c) <= 0) "${usedTodaySec(c) / 60} min used today (no daily limit)"
        else "${usedTodaySec(c) / 60} of ${budgetMin(c)} min used today"

    fun statusLine(c: Context): String = when {
        !enabled(c) -> "Off"
        sessionActive(c) -> "Session: ${sessionObjective(c).ifEmpty { "no objective" }}, ${sessionLeftSec(c) / 60}m ${sessionLeftSec(c) % 60}s left\n${budgetText(c)}"
        cooldownLeftSec(c) > 0L -> "Cooldown: ${cooldownLeftSec(c) / 60}m ${cooldownLeftSec(c) % 60}s\n${budgetText(c)}"
        budgetMin(c) > 0 && budgetLeftSec(c) <= 0L -> "Daily budget used\n${budgetText(c)}"
        else -> "Ready\n${budgetText(c)}"
    }

    fun dailyMinutes(c: Context, days: Int): List<Pair<Int, Long>> =
        (days - 1 downTo 0).map { it to Stats.read(c, it).optLong("aisec") / 60L }

    fun summary(c: Context, days: Int): String {
        val sessions = Stats.sum(c, "ai_sessions", days)
        val sec = Stats.sum(c, "aisec", days)
        if (sessions == 0L && sec == 0L && Stats.sum(c, "ai_denied", days) == 0L && Stats.sum(c, "ai_declined", days) == 0L)
            return "No AI sessions recorded in $days days." + if (!enabled(c)) " AI Focus Control is off." else ""
        val out = ArrayList<String>()
        out.add("AI sessions: $sessions" + if (sessions > 0L) " (average ${sec / 60 / sessions} min)" else "")
        out.add("AI time: ${sec / 60} min in $days days")
        val daysUsed = (0 until days).count { Stats.read(c, it).optLong("aisec") > 0L }
        if (daysUsed > 0) out.add("Used on $daysUsed of $days days (about ${sec / 60 / daysUsed} min on those days)")
        val limitHits = Stats.sum(c, "ai_limit_hits", days)
        if (limitHits > 0L) out.add("Limits reached: $limitHits")
        val denied = Stats.sum(c, "ai_denied", days)
        if (denied > 0L) out.add("Stopped during cooldown or after the budget: $denied")
        val declined = Stats.sum(c, "ai_declined", days)
        if (declined > 0L) out.add("Declined at the objective question: $declined")
        val ok = Stats.sum(c, "ai_checkin_ok", days)
        val end = Stats.sum(c, "ai_checkin_end", days)
        if (ok + end > 0L) out.add("Check-ins: on track $ok, ended $end")
        val top = Stats.top(c, "aiapp_sec:", days).take(3)
        if (top.isNotEmpty()) out.add("Most used: " + top.joinToString { "${Insights.app(c, it.first)} (${it.second / 60} min)" })
        return out.joinToString("\n")
    }

    fun report(c: Context): String {
        val out = ArrayList<String>()
        out.add("HOLDFAST AI FOCUS REPORT (last 7 days)")
        out.add("")
        out.add(summary(c, 7))
        out.add("")
        out.add("Settings: " + (if (enabled(c)) "on" else "off") + ", budget " +
            (if (budgetMin(c) <= 0) "none" else "${budgetMin(c)} min/day") + ", session ${sessionMin(c)} min, cooldown ${cooldownMin(c)} min")
        val recent = recentSessions(c, 8)
        out.add("")
        out.add("Recent sessions")
        if (recent.isEmpty()) out.add("None") else recent.forEach { out.add(it.replace("\n", " - ")) }
        out.add("")
        out.add("Notes")
        val notes = ArrayList<String>()
        if (Stats.sum(c, "ai_limit_hits", 7) >= 3L) notes.add("You hit your limit often. Decide what to ask before you open an AI app.")
        if (Stats.sum(c, "aisec", 7) >= 7200L) notes.add("AI apps took over 2 hours this week. Keep them for problems you are stuck on.")
        if (Stats.sum(c, "ai_declined", 7) >= 3L) notes.add("You often back out of the objective question. That is the control working.")
        if (!enabled(c)) notes.add("AI Focus Control is off, so no limits applied.")
        out.add(if (notes.isEmpty()) "No strong pattern yet." else notes.joinToString("\n"))
        return out.joinToString("\n")
    }
}

/** Handles the buttons on the AI check-in notification. */
class AiReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        when (i.getStringExtra("act")) {
            "ok" -> Stats.add(c, "ai_checkin_ok")
            "end" -> AiControl.endByUser(c)
        }
        (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(AiControl.CHECKIN_ID)
    }
}

/** Asks what the AI session is for, and for how long, before an AI app opens. */
class AiObjectiveActivity : Activity() {
    companion object { @Volatile var visible = false }

    private var pkg = ""
    private var minutes = 10
    private lateinit var input: EditText

    private fun dp(v: Int) = UiTheme.dp(this, v)

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.statusBarColor = UiTheme.BG
        window.navigationBarColor = UiTheme.BG
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        pkg = intent.getStringExtra("pkg") ?: ""
        val opts = AiControl.minuteChoices(this, pkg)
        minutes = opts.last()

        val acc = UiTheme.accent(this)
        val card = UiTheme.card(this, bg = UiTheme.SURFACE, stroke = UiTheme.STROKE).apply {
            setPadding(dp(22), dp(24), dp(22), dp(22))
        }
        card.addView(UiTheme.bodyText(this, "AI FOCUS CONTROL", secondary = true, sizeSp = 12f).apply {
            letterSpacing = 0.12f
            setTextColor(acc)
        })
        card.addView(UiTheme.sectionTitle(this, "What is this AI session for?").apply { setPadding(0, dp(8), 0, dp(6)) })
        val cool = AiControl.cooldownMin(this)
        card.addView(UiTheme.bodyText(
            this,
            "${Insights.app(this, pkg)}. ${AiControl.budgetText(this)}." +
                if (cool > 0) " A $cool min cooldown follows a full session." else "",
            secondary = true, sizeSp = 13.5f
        ))
        input = UiTheme.styledInput(this, "For example: check my work on rotational motion").apply {
            minLines = 2
            gravity = android.view.Gravity.TOP
        }
        card.addView(input, UiTheme.fullWidthLp(this, 14))

        val quick = listOf("Understand a concept", "Check my solution", "Get unstuck on a problem", "Summarise my notes")
        for (pair in quick.chunked(2)) {
            val btns = pair.map { q -> UiTheme.pillButton(this, q, UiTheme.PillStyle.SECONDARY, true) { input.setText(q); input.setSelection(q.length) } }
            card.addView(UiTheme.buttonRow(this, *btns.toTypedArray(), topMarginDp = 8))
        }

        card.addView(UiTheme.bodyText(this, "Time for this session", secondary = true, sizeSp = 13.5f).apply { setPadding(0, dp(16), 0, 0) })
        val chips = ArrayList<Pair<Int, Button>>()
        for (m in opts) {
            val btn = UiTheme.pillButton(this, "$m min", if (m == minutes) UiTheme.PillStyle.PRIMARY else UiTheme.PillStyle.SECONDARY, true)
            btn.setOnClickListener {
                minutes = m
                for ((v, other) in chips) UiTheme.stylePill(this, other, if (v == m) UiTheme.PillStyle.PRIMARY else UiTheme.PillStyle.SECONDARY)
            }
            chips.add(m to btn)
        }
        card.addView(UiTheme.buttonRow(this, *chips.map { it.second }.toTypedArray(), topMarginDp = 8))

        card.addView(UiTheme.pillButton(this, "Start AI session", UiTheme.PillStyle.PRIMARY) { start() }, UiTheme.fullWidthLp(this, 20))
        card.addView(UiTheme.pillButton(this, "Not now", UiTheme.PillStyle.SECONDARY) { decline() }, UiTheme.fullWidthLp(this, 10))

        val frame = FrameLayout(this).apply { setBackgroundColor(UiTheme.BG) }
        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false; fitsSystemWindows = true }
        scroll.addView(card, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        frame.addView(scroll, FrameLayout.LayoutParams(-1, -1).apply { setMargins(dp(20), dp(20), dp(20), dp(20)) })
        setContentView(frame)
    }

    private fun start() {
        val objective = input.text.toString().trim()
        if (objective.length < 3) {
            Toast.makeText(this, "Write what you need the AI for.", Toast.LENGTH_SHORT).show()
            return
        }
        AiControl.startSession(this, pkg, objective, minutes)
        val launch = packageManager.getLaunchIntentForPackage(pkg)
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try { startActivity(launch) } catch (_: Exception) { }
        }
        finish()
        overridePendingTransition(0, 0)
    }

    private fun decline() {
        AiControl.declined(this, pkg)
        val study = Prefs.resolveStudyAppPkg(this)
        val launch = if (study != null) packageManager.getLaunchIntentForPackage(study) else null
        val go = launch ?: Intent(this, MainActivity::class.java)
        go.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        try { startActivity(go) } catch (_: Exception) { }
        finish()
        overridePendingTransition(0, 0)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { decline() }

    override fun onResume() { super.onResume(); visible = true }
    override fun onPause() { visible = false; super.onPause() }
}

/** Section 6 screen: status, limits, AI app manager and reports. */
class AiControlActivity : HoldfastScreen("AI Focus Control") {
    private val denied = "Locked now (focus session, cooldown or budget used). You can still tighten limits."

    private fun pick(title: String, labels: List<String>, current: Int, done: (Int) -> Unit) {
        AlertDialog.Builder(this).setTitle(title)
            .setSingleChoiceItems(labels.toTypedArray(), current) { d, i -> d.dismiss(); done(i) }.show()
    }

    /** Applies a change; a change that loosens a limit is refused while locked. */
    private fun change(loosens: Boolean, action: () -> Unit) {
        if (loosens && AiControl.locked(this)) toast(denied) else { action(); render() }
    }

    override fun build() {
        val on = AiControl.enabled(this)

        val st = card("Status")
        text(st, AiControl.statusLine(this), false, 15f)
        if (on && AiControl.budgetMin(this) > 0) {
            st.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = AiControl.budgetMin(this@AiControlActivity)
                progress = minOf((AiControl.usedTodaySec(this@AiControlActivity) / 60L).toInt(), max)
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        }
        button(st, if (on) "Switch off" else "Switch on", if (on) UiTheme.PillStyle.SECONDARY else UiTheme.PillStyle.PRIMARY) {
            change(on) { AiControl.setEnabled(this, !on) }
        }
        if (!FocusAccessibilityService.connected)
            text(st, "Accessibility is not running. Without it, or the backup monitor with Usage access, AI time cannot be counted.").setPadding(0, dp(10), 0, 0)
        if (AiControl.locked(this)) text(st, denied).setPadding(0, dp(10), 0, 0)

        val lim = card("Limits")
        text(lim, "One daily budget is shared by every AI app. A session is one stretch of AI use that starts with an objective.")
        button(lim, "Daily budget: " + AiControl.budgetMin(this).let { if (it == 0) "no limit" else "$it min" }) {
            val old = AiControl.budgetMin(this)
            pick("Daily budget", AiControl.BUDGETS.map { if (it == 0) "No daily limit" else "$it min" }, AiControl.BUDGETS.indexOf(old)) { i ->
                val v = AiControl.BUDGETS[i]
                change(AiControl.budgetLoosens(old, v)) { AiControl.setBudgetMin(this, v) }
            }
        }
        button(lim, "Session limit: ${AiControl.sessionMin(this)} min") {
            val old = AiControl.sessionMin(this)
            pick("Session limit", AiControl.SESSIONS.map { "$it min" }, AiControl.SESSIONS.indexOf(old)) { i ->
                val v = AiControl.SESSIONS[i]
                change(v > old) { AiControl.setSessionMin(this, v) }
            }
        }
        button(lim, "Cooldown after a session: " + AiControl.cooldownMin(this).let { if (it == 0) "none" else "$it min" }) {
            val old = AiControl.cooldownMin(this)
            pick("Cooldown", AiControl.COOLDOWNS.map { if (it == 0) "None" else "$it min" }, AiControl.COOLDOWNS.indexOf(old)) { i ->
                val v = AiControl.COOLDOWNS[i]
                change(v < old) { AiControl.setCooldownMin(this, v) }
            }
        }
        text(lim, "A cooldown starts when a session reaches its limit, or when you close one after using at least half of it.").setPadding(0, dp(10), 0, 0)
        button(lim, "Ask for an objective: " + if (AiControl.needObjective(this)) "on" else "off") {
            val now = AiControl.needObjective(this)
            change(now) { AiControl.setNeedObjective(this, !now) }
        }
        button(lim, "Mid-session check-in: " + if (AiControl.checkins(this)) "on" else "off") {
            AiControl.setCheckins(this, !AiControl.checkins(this)); render()
        }
        button(lim, "Warnings before the limit: " + if (AiControl.warnings(this)) "on" else "off") {
            AiControl.setWarnings(this, !AiControl.warnings(this)); render()
        }

        val mgr = card("AI apps")
        val list = AiControl.installed(this)
        if (list.isEmpty()) text(mgr, "No AI app is installed or added yet.")
        for ((pkg, name) in list) {
            val own = AiControl.appLimitMin(this, pkg)
            line(mgr, "$name   " + if (own > 0) "$own min per session" else "default (${AiControl.sessionMin(this)} min)") { appMenu(pkg, name) }
        }
        button(mgr, "Add an app") { addApp() }
        text(mgr, "A focus profile that blocks AI apps blocks every app in this list.").setPadding(0, dp(10), 0, 0)

        val rep = card("Reports")
        text(rep, AiControl.summary(this, 7), false)
        val daily = AiControl.dailyMinutes(this, 14)
        val detail = text(rep, "Tap a bar for a day.").also { it.setPadding(0, dp(12), 0, 0) }
        chart(rep, daily.map { it.second.toFloat() }, daily.map { Insights.dayLabel(it.first) }, ChartView.Mode.BARS) { i ->
            detail.text = "${Insights.dayLabel(daily[i].first)}: ${daily[i].second} min in AI apps"
        }
        val recent = AiControl.recentSessions(this, 6)
        text(rep, "Recent sessions", false, 15f).setPadding(0, dp(8), 0, dp(4))
        if (recent.isEmpty()) text(rep, "None yet")
        recent.forEach { text(rep, it).setPadding(0, dp(4), 0, dp(4)) }
        button(rep, "Share weekly AI report", UiTheme.PillStyle.PRIMARY) {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, AiControl.report(this))
            try { startActivity(Intent.createChooser(send, "Share report")) } catch (_: Exception) { toast("Nothing can share this.") }
        }
    }

    private fun appMenu(pkg: String, name: String) {
        AlertDialog.Builder(this).setTitle(name).setItems(arrayOf("Session limit for this app", "Stop managing this app")) { _, i ->
            if (i == 0) {
                val old = AiControl.effectiveLimitMin(this, pkg)
                val labels = listOf("Use the default (${AiControl.sessionMin(this)} min)") + AiControl.SESSIONS.map { "$it min" }
                val current = AiControl.appLimitMin(this, pkg).let { if (it == 0) 0 else AiControl.SESSIONS.indexOf(it) + 1 }
                pick("Session limit for $name", labels, current) { n ->
                    val v = if (n == 0) 0 else AiControl.SESSIONS[n - 1]
                    val effective = if (v == 0) AiControl.sessionMin(this) else v
                    change(effective > old) { AiControl.setAppLimit(this, pkg, v) }
                }
            } else {
                change(true) { AiControl.removeApp(this, pkg) }
            }
        }.show()
    }

    private fun addApp() {
        val have = AiControl.apps(this)
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val choices = packageManager.queryIntentActivities(query, 0)
            .map { it.activityInfo.packageName to it.loadLabel(packageManager).toString() }
            .distinctBy { it.first }
            .filter { it.first != packageName && it.first !in have }
            .sortedBy { it.second.lowercase() }
        if (choices.isEmpty()) { toast("No other apps to add."); return }
        val checked = BooleanArray(choices.size)
        AlertDialog.Builder(this).setTitle("Add AI apps")
            .setMultiChoiceItems(choices.map { it.second }.toTypedArray(), checked) { _, i, on -> checked[i] = on }
            .setPositiveButton("Add") { _, _ ->
                val chosen = choices.filterIndexed { i, _ -> checked[i] }.map { it.first }.toSet()
                if (chosen.isNotEmpty()) { AiControl.addApps(this, chosen); render() }
            }
            .setNegativeButton("Cancel", null).show()
    }
}
