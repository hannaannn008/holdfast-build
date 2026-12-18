package com.lockin.app

import android.content.Context
import java.util.Calendar

/** Rule-based, offline patterns, advice, planning, reports and answers. */
object Insights {
    fun app(c: Context, pkg: String) = try {
        c.packageManager.getApplicationLabel(c.packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Exception) { pkg }

    private fun mins(seconds: Long) = "${seconds / 60} min"
    private fun pct(part: Long, whole: Long) = if (whole <= 0L) 0 else (part * 100 / whole).toInt()

    fun openMissions(c: Context): List<String> = Missions.sortedOpen(c).map { Missions.describe(it) }

    fun patterns(c: Context): String {
        if (Stats.sum(c, "blocks", 14) < 5) return "Not enough data yet (needs 5 blocked attempts)."
        val apps = Stats.top(c, "app:", 14).take(3).joinToString { "${app(c, it.first)} (${it.second})" }
        val hour = Stats.top(c, "hour:", 14).firstOrNull()?.first
        return "Most attempted: $apps\nMost interrupted hour: $hour:00"
    }

    // --- Section 9: missed sessions, AI patterns, deadlines, redistribution ---

    fun missedSessions(c: Context): String {
        val total = Stats.sum(c, "sessions", 14)
        if (total == 0L) return "No finished study windows tracked yet. Windows are checked after they end."
        val missed = Stats.sum(c, "sessions_missed", 14)
        val out = ArrayList<String>()
        out.add("Last 14 days: $missed of $total windows missed (${pct(missed, total)}%)")
        out.add("Today: ${Stats.sum(c, "sessions_missed", 1)} missed of ${Stats.sum(c, "sessions", 1)} finished")
        Stats.top(c, "missed_hour:", 14).firstOrNull()?.let { out.add("Most missed start hour: ${it.first}:00") }
        val lapses = Stats.sum(c, "lapses", 14)
        if (lapses > 0) out.add("Protection lapses: $lapses (nothing was able to block)")
        return out.joinToString("\n")
    }

    fun aiPatterns(c: Context): String {
        val today = Stats.sum(c, "ai_min", 1)
        val week = Stats.sum(c, "ai_min", 7)
        val blocks = Stats.sum(c, "ai_blocks", 14)
        if (week == 0L && blocks == 0L)
            return "No AI app use recorded in 7 days. Needs Usage access, and only apps in your AI app list (AI Focus Control) are recognised."
        val days = (0 until 7).count { Stats.read(c, it).optLong("ai_min") > 0L }
        val out = ArrayList<String>()
        out.add("AI apps: $today min today, $week min in 7 days over $days days")
        val study = Stats.sum(c, "protected", 7) / 60
        if (study > 0L) out.add("That is ${pct(week, study)}% of your protected study time")
        if (blocks > 0L) out.add("Blocked attempts on AI apps (14 days): $blocks")
        val top = Stats.top(c, "aiapp:", 7).take(3)
        if (top.isNotEmpty()) out.add("Most used: " + top.joinToString { "${app(c, it.first)} (${it.second} min)" })
        return out.joinToString("\n")
    }

    fun deadlines(c: Context): String {
        val due = Missions.sortedOpen(c).filter { it.due > 0 }
        if (due.isEmpty()) return "No deadlines set. Hold a mission in Revision missions to add one."
        return due.take(5).joinToString("\n") { Missions.describe(it) } +
            if (due.size > 5) "\n${due.size - 5} more" else ""
    }

    fun slippedNote(c: Context): String {
        val s = Planner.slipped(c)
        return if (s.isEmpty()) "" else "\n${s.size} planned mission(s) slipped past their day."
    }

    /** Preview of the redistribution. Nothing is saved until the person confirms. */
    fun redistributionPreview(c: Context): String = Planner.text(Planner.proposal(c)) + slippedNote(c)

    // --- Section 10: consistency, trend, history ---

    fun consistency(c: Context): String {
        val out = ArrayList<String>()
        for (days in listOf(14, 30)) {
            val total = Stats.sum(c, "sessions", days)
            if (total > 0L) out.add("Last $days days: ${total - Stats.sum(c, "sessions_missed", days)} of $total windows kept " +
                "(${pct(total - Stats.sum(c, "sessions_missed", days), total)}%)")
        }
        if (out.isEmpty()) out.add("No finished study windows tracked yet.")
        out.add("Current streak: ${streak(c)} day(s) with protected time")
        return out.joinToString("\n")
    }

    fun streak(c: Context): Int {
        var n = 0
        // Today may still be empty early in the day, so start from yesterday in that case.
        var back = if (Stats.read(c, 0).optLong("protected") > 0L) 0 else 1
        while (back < 400 && Stats.read(c, back).optLong("protected") > 0L) { n++; back++ }
        return n
    }

    fun distractionTrend(c: Context): String {
        val now = Stats.sum(c, "blocks", 7)
        val before = Stats.sum(c, "blocks", 14) - now
        return when {
            now == 0L && before == 0L -> "No blocked attempts in 14 days."
            before == 0L -> "$now blocked attempts this week, none the week before."
            now < before -> "Down ${pct(before - now, before)}% on last week ($now vs $before)."
            now > before -> "Up ${pct(now - before, before)}% on last week ($now vs $before)."
            else -> "Same as last week ($now)."
        }
    }

    fun approvedHistory(c: Context): String {
        val top = Stats.top(c, "appr:", 14).take(5)
        val approved = Stats.sum(c, "approved_min", 14)
        val restricted = Stats.sum(c, "restricted_min", 14)
        if (approved == 0L && restricted == 0L) return "No app time recorded yet. Needs Usage access."
        val lines = ArrayList<String>()
        lines.add("14 days: approved $approved min, restricted $restricted min")
        top.forEach { lines.add("${app(c, it.first)}: ${it.second} min") }
        return lines.joinToString("\n")
    }

    fun weeklyReport(c: Context): String {
        val out = ArrayList<String>()
        val p7 = Stats.sum(c, "protected", 7) / 60
        val prev = (Stats.sum(c, "protected", 14) - Stats.sum(c, "protected", 7)) / 60
        out.add("HOLDFAST WEEKLY REPORT")
        out.add("")
        out.add("Focus time: $p7 min protected" + if (prev > 0L)
            (if (p7 >= prev) " (up ${pct(p7 - prev, prev)}% on the week before)" else " (down ${pct(prev - p7, prev)}% on the week before)") else "")
        val sess = Stats.sum(c, "sessions", 7)
        if (sess > 0L) out.add("Study windows kept: ${sess - Stats.sum(c, "sessions_missed", 7)} of $sess")
        out.add("Streak: ${streak(c)} day(s)")
        out.add("Distractions: ${distractionTrend(c)}")
        Stats.top(c, "app:", 7).firstOrNull()?.let { out.add("Most attempted app: ${app(c, it.first)} (${it.second})") }
        out.add("Bypasses used: ${Stats.sum(c, "bypass", 7)}")
        out.add("Missions completed: ${Stats.sum(c, "missions", 7)}, open now: ${Missions.openCount(c)}")
        val ai = Stats.sum(c, "ai_min", 7)
        if (ai > 0L) out.add("AI app time: $ai min")
        val appr = Stats.sum(c, "approved_min", 7)
        val rest = Stats.sum(c, "restricted_min", 7)
        if (appr + rest > 0L) out.add("App time: approved $appr min, restricted $rest min")
        if (Stats.sum(c, "lapses", 7) > 0L) out.add("Protection lapses: ${Stats.sum(c, "lapses", 7)}")
        out.add("")
        out.add("Recommendations")
        out.add(advice(c))
        return out.joinToString("\n")
    }

    fun advice(c: Context): String {
        val out = mutableListOf<String>()
        Stats.top(c, "app:", 7).firstOrNull()?.takeIf { it.second >= 5 }
            ?.let { out.add("Consider logging out of ${app(c, it.first)} before studying.") }
        if (Stats.sum(c, "bypass", 7) >= 3) out.add("You used several bypasses this week. Review your timetable.")
        if (openMissions(c).size > 5) out.add("Many missions are open. Pick three for today.")
        val missed = Stats.sum(c, "sessions_missed", 7)
        if (missed >= 3) out.add("You missed $missed study windows this week. Check bypasses and that Accessibility stays on.")
        val soon = Missions.sortedOpen(c).count { it.due > 0 && Missions.daysUntil(it.due) <= 2 }
        if (soon > 0) out.add("$soon mission(s) are due within 2 days or overdue.")
        if (Planner.slipped(c).isNotEmpty()) out.add("Some planned missions slipped. Use Redistribute in Intelligence.")
        if (Stats.sum(c, "ai_min", 7) >= 120) out.add("AI apps took over 2 hours this week. Keep them for problems you are stuck on.")
        if (Stats.sum(c, "lapses", 7) > 0) out.add("Blocking lapsed at least once. Open System and fix the warnings.")
        if (Stats.sum(c, "ai_limit_hits", 7) >= 3) out.add("You hit your AI limit several times. Write down what to ask before opening an AI app.")
        val busy = Attempts.byHour(c, 7)
        val tot = busy.sum()
        if (tot >= 8) {
            val peak = busy.indices.maxByOrNull { busy[it] } ?: 0
            if (busy[peak] * 100 / tot >= 30) out.add("Most blocked attempts happen around $peak:00. Plan a different activity then.")
        }
        return if (out.isEmpty()) "No recommendation from the current data." else out.joinToString("\n")
    }

    /** Suggests one open mission per remaining window today, most pressing first. Changes nothing. */
    fun plan(c: Context): String {
        if (Prefs.isVacationActive(c)) return "Vacation mode: nothing planned."
        if (!Prefs.isAnswered(c)) return "Choose School Day or Holiday first."
        val now = Schedule.minutesNow()
        val free = Schedule.windows(c, Prefs.isHoliday(c)).filter { it.first > now }
        val tasks = Missions.sortedOpen(c)
        if (free.isEmpty() || tasks.isEmpty()) return "No remaining windows or open missions."
        val lines = free.zip(tasks).map { (w, t) -> "${Schedule.fmt(w.first)} - ${Missions.describe(t)}" }
        val extra = tasks.size - lines.size
        return lines.joinToString("\n") + if (extra > 0) "\n$extra left for another day" else ""
    }

    /** Score out of 100: consistency 40, mission completion 40, app engagement 20. */
    fun score(c: Context): String {
        val parts = mutableListOf<Pair<Double, Int>>()
        val active = (0 until 7).count { Stats.read(c, it).optLong("protected") > 0 }
        parts.add(active / 7.0 to 40)
        val total = Missions.list(c).length()
        if (total > 0) parts.add((total - Missions.openCount(c)).toDouble() / total to 40)
        val good = Stats.appMinutes(c, Prefs.approved(c))
        val bad = Stats.appMinutes(c, Prefs.blocked(c))
        if (good + bad > 0) parts.add(good.toDouble() / (good + bad) to 20)
        val score = parts.sumOf { it.first * it.second } / parts.sumOf { it.second } * 100
        return "${score.toInt()} / 100"
    }

    fun answer(c: Context, question: String): String {
        val q = question.lowercase()
        return when {
            "budget" in q -> "AI budget: " + AiControl.budgetText(c)
            "attempt" in q -> Attempts.summary(c, 7)
            "protected" in q -> "Protected today: ${mins(Stats.sum(c, "protected", 1))}"
            "approved" in q -> "Approved apps today: ${Stats.appMinutes(c, Prefs.approved(c))} min"
            "missed" in q -> missedSessions(c)
            "deadline" in q || "due" in q || "overdue" in q -> deadlines(c)
            "report" in q -> weeklyReport(c)
            "consisten" in q || "streak" in q -> consistency(c)
            " ai " in " $q " -> aiPatterns(c)
            "interrupt" in q || "distract" in q -> patterns(c) + "\n" + distractionTrend(c)
            "seven" in q || "week" in q || "7" in q ->
                "Last 7 days: ${mins(Stats.sum(c, "protected", 7))} protected, ${Stats.sum(c, "blocks", 7)} blocks, ${Stats.sum(c, "missions", 7)} missions done"
            "priorit" in q || "tomorrow" in q -> openMissions(c).take(3).joinToString("\n").ifEmpty { "No open missions." }
            "mission" in q -> openMissions(c).joinToString("\n").ifEmpty { "No open missions." }
            else -> "Ask about protected time, approved apps, your AI budget, attempts, missed sessions, deadlines, AI use, consistency, interruptions, missions, priorities, the last 7 days or your weekly report."
        }
    }

    fun dayLabel(back: Int): String {
        val d = Stats.day(back)
        return "${d.get(Calendar.DAY_OF_MONTH)}/${d.get(Calendar.MONTH) + 1}"
    }
}
