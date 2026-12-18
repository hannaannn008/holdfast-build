package com.lockin.app

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Section 11. One detailed record for every blocked attempt: when, which app, what was running,
 * how many tries in a row, what the person did next. Kept on the device (latest 1000).
 * Kinds: "block" (a blocked app), "ai" (AI Focus Control stopped an AI app), "tamper" (Settings guard).
 */
object Attempts {
    private const val MAX = 1000
    private const val BURST_GAP_MS = 10 * 60_000L

    data class Rec(val t: Long, val pkg: String, val kind: String, val ctx: String, val repeat: Int, val outcome: String)

    private fun sp(c: Context) = c.getSharedPreferences("attempts", Context.MODE_PRIVATE)

    private fun load(c: Context): JSONArray =
        try { JSONArray(sp(c).getString("list", "[]") ?: "[]") } catch (_: Exception) { JSONArray() }

    private fun save(c: Context, a: JSONArray) { sp(c).edit().putString("list", a.toString()).apply() }

    /** What Holdfast was doing when the attempt happened. */
    private fun context(c: Context): String {
        val st = FocusEngine.state(c)
        return when (st.kind) {
            FocusEngine.Kind.INSTANT -> st.title
            FocusEngine.Kind.SCHEDULED -> "Scheduled focus"
            FocusEngine.Kind.BYPASS -> "Emergency bypass"
            FocusEngine.Kind.VACATION -> "Vacation"
            FocusEngine.Kind.BREAK -> "Outside a session"
        }
    }

    @Synchronized
    fun record(c: Context, pkg: String?, kind: String, repeat: Int = 1) {
        val a = load(c)
        a.put(JSONObject().put("t", TrustedClock.now()).put("p", pkg ?: "").put("k", kind)
            .put("x", context(c)).put("r", repeat).put("o", ""))
        if (a.length() > MAX) {
            val trimmed = JSONArray()
            for (i in a.length() - MAX until a.length()) trimmed.put(a.get(i))
            save(c, trimmed)
        } else save(c, a)
    }

    /** Sets what the person did after the latest attempt (only if it just happened and has no outcome yet). */
    @Synchronized
    fun setOutcome(c: Context, outcome: String) {
        val a = load(c)
        val r = a.optJSONObject(a.length() - 1) ?: return
        if (r.optString("o").isNotEmpty() || TrustedClock.now() - r.optLong("t") > 120_000L) return
        r.put("o", outcome)
        save(c, a)
    }

    fun list(c: Context): List<Rec> {
        val a = load(c)
        return (0 until a.length()).mapNotNull { i ->
            a.optJSONObject(i)?.let {
                Rec(it.optLong("t"), it.optString("p"), it.optString("k"), it.optString("x"), it.optInt("r", 1), it.optString("o"))
            }
        }
    }

    fun count(c: Context): Int = load(c).length()

    @Synchronized
    fun clear(c: Context) { sp(c).edit().remove("list").apply() }

    // --- Backup ---

    fun exportAll(c: Context): JSONArray = load(c)

    /** Adds records that are not already here (same time and app), keeps the newest 1000. */
    @Synchronized
    fun restoreAll(c: Context, incoming: JSONArray) {
        val have = load(c)
        val seen = HashSet<String>()
        val all = ArrayList<JSONObject>()
        for (i in 0 until have.length()) have.optJSONObject(i)?.let { seen.add("${it.optLong("t")}|${it.optString("p")}"); all.add(it) }
        for (i in 0 until incoming.length()) {
            val o = incoming.optJSONObject(i) ?: continue
            if (o.optLong("t") <= 0L) continue
            if (seen.add("${o.optLong("t")}|${o.optString("p")}")) all.add(o)
        }
        val sorted = all.sortedBy { it.optLong("t") }
        val kept = if (sorted.size > MAX) sorted.subList(sorted.size - MAX, sorted.size) else sorted
        val out = JSONArray()
        kept.forEach { out.put(it) }
        save(c, out)
    }

    // --- Reading helpers ---

    private fun startOfDay(back: Int): Long = Stats.day(back).apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    /** Records from the last [days] days, today included, oldest first. */
    fun within(c: Context, days: Int): List<Rec> {
        val from = startOfDay(days - 1)
        return list(c).filter { it.t >= from }
    }

    private fun previous(c: Context, days: Int): List<Rec> {
        val from = startOfDay(2 * days - 1)
        val to = startOfDay(days - 1)
        return list(c).filter { it.t in from until to }
    }

    private fun cal(t: Long): Calendar = TrustedClock.calendar().apply { timeInMillis = t }
    private fun hourOf(t: Long) = cal(t).get(Calendar.HOUR_OF_DAY)
    private fun stamp(t: Long) = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(t))
    private val dayNames = arrayOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")

    private fun label(c: Context, r: Rec) = if (r.pkg.isEmpty()) "Settings guard" else Insights.app(c, r.pkg)

    fun outcomeLabel(o: String) = when (o) {
        "returned" -> "returned to study"
        "auto" -> "sent to study app"
        "holdfast" -> "opened Holdfast"
        "declined" -> "declined AI session"
        else -> "no response"
    }

    fun kindLabel(k: String) = when (k) {
        "ai" -> "AI control"
        "tamper" -> "Settings guard"
        "music" -> "Music pass"
        else -> "Blocked app"
    }

    /** Attempts on apps only (settings-guard hits are counted separately). */
    private fun appOnly(recs: List<Rec>) = recs.filter { it.kind != "tamper" }

    fun byApp(c: Context, days: Int): List<Pair<String, Int>> =
        appOnly(within(c, days)).filter { it.pkg.isNotEmpty() }.groupingBy { it.pkg }.eachCount()
            .toList().sortedByDescending { it.second }

    fun byHour(c: Context, days: Int): IntArray {
        val out = IntArray(24)
        appOnly(within(c, days)).forEach { out[hourOf(it.t)]++ }
        return out
    }

    fun perDay(c: Context, days: Int): List<Pair<Int, Int>> {
        val recs = appOnly(within(c, days))
        return (days - 1 downTo 0).map { back ->
            val from = startOfDay(back)
            val to = from + 86_400_000L
            back to recs.count { it.t in from until to }
        }
    }

    fun line(c: Context, r: Rec): String {
        val rep = if (r.repeat >= 2) "  x${r.repeat}" else ""
        return "${stamp(r.t)}  ${label(c, r)}$rep\n${r.ctx}  -  ${outcomeLabel(r.outcome)}"
    }

    // --- Reports ---

    fun summary(c: Context, days: Int): String {
        val recs = within(c, days)
        if (recs.isEmpty()) return "No blocked attempts in the last $days days."
        val apps = appOnly(recs)
        val out = ArrayList<String>()
        val distinct = apps.map { it.pkg }.filter { it.isNotEmpty() }.toSet().size
        out.add("${apps.size} attempts on $distinct app(s) in $days days")
        val prev = appOnly(previous(c, days)).size
        if (prev > 0) {
            out.add(
                when {
                    apps.size < prev -> "Down ${(prev - apps.size) * 100 / prev}% on the $days days before (${apps.size} vs $prev)"
                    apps.size > prev -> "Up ${(apps.size - prev) * 100 / prev}% on the $days days before (${apps.size} vs $prev)"
                    else -> "Same as the $days days before ($prev)"
                }
            )
        }
        if (apps.isNotEmpty()) {
            val hours = IntArray(24).also { h -> apps.forEach { h[hourOf(it.t)]++ } }
            val peak = hours.indices.maxByOrNull { hours[it] } ?: 0
            out.add("Busiest hour: $peak:00 (${hours[peak]} attempts)")
            val wd = IntArray(7).also { w -> apps.forEach { w[cal(it.t).get(Calendar.DAY_OF_WEEK) - 1]++ } }
            val topDay = wd.indices.maxByOrNull { wd[it] } ?: 0
            out.add("Busiest weekday: ${dayNames[topDay]} (${wd[topDay]})")
            val daily = perDay(c, days)
            val worst = daily.maxByOrNull { it.second }
            if (worst != null && worst.second > 0) out.add("Worst day: ${Insights.dayLabel(worst.first)} (${worst.second})")
        }
        val persistent = apps.count { it.repeat >= 3 }
        if (persistent > 0) out.add("Persistent (3 or more tries in a minute): $persistent")
        burst(apps)?.let { out.add(it) }
        val tamper = recs.count { it.kind == "tamper" }
        if (tamper > 0) out.add("Settings guard hits: $tamper")
        val ai = recs.count { it.kind == "ai" }
        if (ai > 0) out.add("Stopped by AI Focus Control: $ai")
        val outcomes = apps.groupingBy { it.outcome }.eachCount()
        out.add("After the block: " + listOf("returned", "auto", "holdfast", "declined", "")
            .filter { (outcomes[it] ?: 0) > 0 }.joinToString(", ") { "${outcomeLabel(it)} ${outcomes[it]}" })
        val ctx = apps.groupingBy { it.ctx }.eachCount().toList().sortedByDescending { it.second }
        out.add("During: " + ctx.joinToString(", ") { "${it.first} ${it.second}" })
        return out.joinToString("\n")
    }

    /** The longest run of attempts with under 10 minutes between each, if it has 3 or more. */
    private fun burst(recs: List<Rec>): String? {
        if (recs.size < 3) return null
        var bestStart = 0L; var bestSize = 0
        var start = recs[0].t; var size = 1
        for (i in 1 until recs.size) {
            if (recs[i].t - recs[i - 1].t <= BURST_GAP_MS) size++ else { start = recs[i].t; size = 1 }
            if (size > bestSize) { bestSize = size; bestStart = start }
        }
        return if (bestSize >= 3) "Longest burst: $bestSize attempts close together from ${stamp(bestStart)}" else null
    }

    fun appDetail(c: Context, pkg: String, days: Int): String {
        val recs = within(c, days).filter { it.pkg == pkg }
        if (recs.isEmpty()) return "No attempts in $days days."
        val hours = IntArray(24).also { h -> recs.forEach { h[hourOf(it.t)]++ } }
        val peak = hours.indices.maxByOrNull { hours[it] } ?: 0
        val outcomes = recs.groupingBy { it.outcome }.eachCount()
        val ctx = recs.groupingBy { it.ctx }.eachCount().toList().sortedByDescending { it.second }
        return listOf(
            "${recs.size} attempts in $days days",
            "First: ${stamp(recs.first().t)}",
            "Latest: ${stamp(recs.last().t)}",
            "Busiest hour: $peak:00 (${hours[peak]})",
            "Persistent tries: ${recs.count { it.repeat >= 3 }}",
            "After the block: " + outcomes.toList().sortedByDescending { it.second }
                .joinToString(", ") { "${outcomeLabel(it.first)} ${it.second}" },
            "During: " + ctx.joinToString(", ") { "${it.first} ${it.second}" }
        ).joinToString("\n")
    }

    fun report(c: Context, days: Int): String {
        val out = ArrayList<String>()
        out.add("HOLDFAST DISTRACTION REPORT (last $days days)")
        out.add("")
        out.add(summary(c, days))
        val top = byApp(c, days).take(5)
        if (top.isNotEmpty()) {
            out.add("")
            out.add("Most attempted apps")
            top.forEach { out.add("${Insights.app(c, it.first)}: ${it.second}") }
        }
        val hours = byHour(c, days)
        val total = hours.sum()
        if (total >= 5) {
            val peak = hours.indices.maxByOrNull { hours[it] } ?: 0
            val share = hours[peak] * 100 / total
            out.add("")
            out.add("Notes")
            if (share >= 30) out.add("$share% of attempts happen around $peak:00. Plan something else for that hour.")
            val persistent = appOnly(within(c, days)).count { it.repeat >= 3 }
            if (persistent >= 3) out.add("You keep re-opening blocked apps. Log out of them before you study.")
            val auto = appOnly(within(c, days)).count { it.outcome == "auto" }
            if (auto * 2 > total) out.add("Most blocks ended with an automatic redirect. Try pressing Return to study yourself.")
            if (share < 30 && persistent < 3 && auto * 2 <= total) out.add("No strong pattern yet.")
        }
        out.add("")
        out.add("Recent attempts")
        val recent = within(c, days).takeLast(10).reversed()
        if (recent.isEmpty()) out.add("None") else recent.forEach { out.add(line(c, it).replace("\n", " - ")) }
        return out.joinToString("\n")
    }

    /** One line for the Sections cards. */
    fun todayLine(c: Context): String {
        val n = appOnly(within(c, 1)).size
        val week = appOnly(within(c, 7)).size
        return "$n attempt(s) today, $week in 7 days"
    }
}

/** Section 11 screen: summary, charts, per-app detail, recent attempts, share and clear. */
class AttemptsActivity : HoldfastScreen("Distraction tracking") {
    private var days = 7

    override fun build() {
        val sum = card("Summary")
        val d7 = UiTheme.pillButton(this, "7 days", if (days == 7) UiTheme.PillStyle.PRIMARY else UiTheme.PillStyle.SECONDARY, true) { days = 7; render() }
        val d30 = UiTheme.pillButton(this, "30 days", if (days == 30) UiTheme.PillStyle.PRIMARY else UiTheme.PillStyle.SECONDARY, true) { days = 30; render() }
        sum.addView(UiTheme.buttonRow(this, d7, d30, topMarginDp = 0))
        text(sum, Attempts.summary(this, days), false).setPadding(0, dp(12), 0, 0)

        val hourCard = card("Attempts by hour of day")
        val hours = Attempts.byHour(this, days)
        val hourDetail = text(hourCard, "Tap a bar for an hour.")
        chart(hourCard, hours.map { it.toFloat() }, (0..23).map { it.toString() }, ChartView.Mode.BARS) { i ->
            hourDetail.text = "$i:00 to $i:59 - ${hours[i]} attempts"
        }

        val dayCard = card("Attempts per day")
        val daily = Attempts.perDay(this, days)
        val dayDetail = text(dayCard, "Tap a point for a day.")
        chart(dayCard, daily.map { it.second.toFloat() }, daily.map { Insights.dayLabel(it.first) }, ChartView.Mode.LINE) { i ->
            dayDetail.text = "${Insights.dayLabel(daily[i].first)} - ${daily[i].second} attempts"
        }

        val apps = card("Apps (tap for detail)")
        val top = Attempts.byApp(this, days).take(8)
        if (top.isEmpty()) text(apps, "None recorded")
        for ((pkg, n) in top) line(apps, "${Insights.app(this, pkg)}   $n") {
            AlertDialog.Builder(this).setTitle(Insights.app(this, pkg))
                .setMessage(Attempts.appDetail(this, pkg, days)).setPositiveButton("Close", null).show()
        }

        val recent = card("Recent attempts")
        val last = Attempts.within(this, days).takeLast(25).reversed()
        if (last.isEmpty()) text(recent, "None recorded")
        for (r in last) line(recent, Attempts.line(this, r)) {
            AlertDialog.Builder(this).setTitle(if (r.pkg.isEmpty()) "Settings guard" else Insights.app(this, r.pkg))
                .setMessage(
                    "When: ${SimpleDateFormat("EEE, MMM d, h:mm:ss a", Locale.getDefault()).format(Date(r.t))}\n" +
                        "Type: ${Attempts.kindLabel(r.kind)}\n" +
                        "During: ${r.ctx}\nTries in a row: ${r.repeat}\nAfterwards: ${Attempts.outcomeLabel(r.outcome)}"
                ).setPositiveButton("Close", null).show()
        }

        val act = card("Report")
        text(act, "Stored on this device: ${Attempts.count(this)} of 1000 records. Included in backups.")
        button(act, "Share report", UiTheme.PillStyle.PRIMARY) {
            val body = Attempts.report(this, days)
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, body)
            try { startActivity(Intent.createChooser(send, "Share report")) } catch (_: Exception) { toast("Nothing can share this.") }
        }
        button(act, "Clear all records", UiTheme.PillStyle.DANGER) {
            if (Prefs.inRawSession(this)) toast("Locked during a focus session.")
            else AlertDialog.Builder(this).setMessage("Delete every attempt record? Daily totals in Analytics stay.")
                .setPositiveButton("Delete") { _, _ -> Attempts.clear(this); render() }
                .setNegativeButton("Cancel", null).show()
        }
    }
}
