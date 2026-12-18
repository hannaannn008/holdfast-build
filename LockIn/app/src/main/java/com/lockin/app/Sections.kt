package com.lockin.app

import android.app.Activity
import android.app.AlarmManager
import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.*
import kotlin.math.abs

/** Six-section navigation and the panels behind it. */
class Sections(private val a: Activity, private val open: (String) -> Unit) {
    private val names = listOf("COMMAND", "FOCUS", "MISSIONS", "ANALYTICS", "INTEL", "SYSTEM")
    private val box = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(24), dp(18), dp(24)) }
    val panel = ScrollView(a).apply { setBackgroundColor(UiTheme.BG) }
    val bar = LinearLayout(a)
    var tab = 0
        private set
    private var status: TextView? = null
    private val ticker = object : Runnable {
        override fun run() {
            status?.text = statusLine()
            panel.postDelayed(this, 1000)
        }
    }

    init {
        val width = minOf(a.resources.displayMetrics.widthPixels, dp(640))
        panel.addView(box, FrameLayout.LayoutParams(width, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL))
        bar.setBackgroundColor(UiTheme.SURFACE)
        names.forEachIndexed { i, name ->
            bar.addView(TextView(a).apply {
                text = name
                textSize = 10f
                gravity = Gravity.CENTER
                maxLines = 1
                setOnClickListener { show(i) }
            }, LinearLayout.LayoutParams(0, dp(56), 1f))
        }
    }

    private fun dp(v: Int) = UiTheme.dp(a, v)

    private fun highlight() {
        for (i in names.indices) (bar.getChildAt(i) as TextView)
            .setTextColor(if (i == tab) UiTheme.accent(a) else UiTheme.TEXT_TERTIARY)
    }

    fun hide() {
        panel.removeCallbacks(ticker)
        panel.visibility = View.GONE
    }

    fun show(i: Int) {
        tab = i
        highlight()
        box.removeAllViews()
        status = null
        panel.removeCallbacks(ticker)
        panel.visibility = View.VISIBLE
        panel.scrollTo(0, 0)
        text(names[i], 22f, UiTheme.accent(a))
        when (i) {
            0 -> command()
            1 -> focus()
            2 -> missions()
            3 -> analytics()
            4 -> intelligence()
            else -> system()
        }
        panel.alpha = 0f
        panel.animate().alpha(1f).setDuration(180L).start()
    }

    private fun text(value: String, size: Float, color: Int) = TextView(a).also {
        it.text = value
        it.textSize = size
        it.setTextColor(color)
        it.typeface = UiTheme.typeface(a, size > 18f)
        box.addView(it)
    }

    private fun card(title: String, body: String, click: (() -> Unit)? = null): TextView {
        val glass = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply {
                setColor(0xCC111A2C.toInt())
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), 0x5535D0F2)
            }
            if (click != null) setOnClickListener { click() }
        }
        fun line(v: String, size: Float, color: Int) = TextView(a).also {
            it.text = v; it.textSize = size; it.setTextColor(color)
            it.typeface = UiTheme.typeface(a, false); glass.addView(it)
        }
        line(title, 13f, UiTheme.TEXT_SECONDARY)
        val value = line(body, 16f, UiTheme.TEXT_PRIMARY)
        box.addView(glass, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        return value
    }

    private fun statusLine(): String = FocusEngine.state(a).line

    private fun command() {
        box.addView(TextClock(a).apply {
            format12Hour = "EEE, d MMM  h:mm a"
            format24Hour = "EEE, d MMM  HH:mm"
            textSize = 16f
            setTextColor(UiTheme.TEXT_SECONDARY)
        })
        status = card("Focus status", statusLine())
        panel.postDelayed(ticker, 1000)
        val total = Missions.list(a).length()
        val done = total - Missions.openCount(a)
        box.addView(ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = maxOf(total, 1); progress = done
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        card("Revision missions", "$done of $total completed") { show(2) }
        card("Quick action", "Session controls, Instant Focus and bypass") { open("HOME") }
        card("Quick action", "Open timetable") { open("TIMETABLE") }
        card("Quick action", "System health") { show(5) }
        card("AI budget", AiControl.statusLine(a)) { a.startActivity(Intent(a, AiControlActivity::class.java)) }
        card("Distraction attempts", Attempts.todayLine(a)) { a.startActivity(Intent(a, AttemptsActivity::class.java)) }
    }

    private fun focus() {
        card("Status", statusLine())
        card("Open", "Session controls") { open("HOME") }
        card("Focus timer", TimerState.todaySummary(a).lines().first()) { a.startActivity(Intent(a, TimerActivity::class.java)) }
        card("Open", "Focus profiles") { a.startActivity(Intent(a, ProfilesActivity::class.java)) }
        card("Open", "Timetable") { open("TIMETABLE") }
        card("Music pass", MusicPass.summary(a)) { a.startActivity(Intent(a, MusicPassActivity::class.java)) }
        card("Open", "Blocked and approved apps") { open("APPS") }
        card("Open", "Vacation mode") { open("VACATION") }
        card("Open", "Notification digest") { open("DIGEST") }
        card("Open", "Notification exceptions") { a.startActivity(Intent(a, NotifRulesActivity::class.java)) }
        card("AI Focus Control", AiControl.statusLine(a) + "\nTap to set the budget, limits and AI apps") {
            a.startActivity(Intent(a, AiControlActivity::class.java))
        }
    }

    private fun missions() {
        card("Open", "Revision missions (${Missions.openCount(a)} open)") { a.startActivity(Intent(a, MissionsActivity::class.java)) }
        card("Level and targets", Progress.summary(a) + "\nToday: ${Progress.protectedToday(a)} of ${Progress.dailyMin(a)} min") {
            a.startActivity(Intent(a, LevelsActivity::class.java))
        }
        card("Open", "Study missions and discipline") { open("DISCIPLINE") }
    }

    private fun intelligence() {
        card("Patterns (14 days)", Insights.patterns(a))
        card("Missed sessions", Insights.missedSessions(a))
        card("AI app patterns", Insights.aiPatterns(a))
        card("Deadlines and priorities", Insights.deadlines(a))
        card("Recommendations", Insights.advice(a))
        card("Suggested plan for today", Insights.plan(a))
        card("Redistribute missions", "Spread open missions over the next 7 days\nTap to preview. Nothing changes until you confirm.") { redistribute() }
        val input = EditText(a).apply {
            hint = "Ask: protected time today?"
            setTextColor(UiTheme.TEXT_PRIMARY); setHintTextColor(UiTheme.TEXT_TERTIARY)
        }
        box.addView(input)
        var reply: TextView? = null
        card("Local assistant", "Tap here to answer") { reply?.text = Insights.answer(a, input.text.toString()) }
            .also { reply = it }
    }

    /** Shows the proposed plan and saves it only after the person confirms. */
    private fun redistribute() {
        val entries = Planner.proposal(a)
        if (entries.isEmpty()) {
            Toast.makeText(a, "No open missions.", Toast.LENGTH_SHORT).show()
            return
        }
        android.app.AlertDialog.Builder(a)
            .setTitle("Proposed plan")
            .setMessage(Planner.text(entries) + Insights.slippedNote(a) +
                "\n\nFuture days assume the School Day timetable on weekdays and Holiday at weekends.")
            .setPositiveButton("Confirm") { _, _ ->
                Planner.apply(a, entries)
                Toast.makeText(a, "Plan saved.", Toast.LENGTH_SHORT).show()
                show(tab)
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun analytics() {
        for ((name, days) in listOf("Today" to 1, "Last 7 days" to 7, "Last 30 days" to 30)) card(name,
            "${Stats.sum(a, "protected", days) / 60} min protected\n${Stats.sum(a, "blocks", days)} blocked attempts\n" +
            "${Stats.sum(a, "missions", days)} missions done\n${Stats.sum(a, "bypass", days)} bypasses")
        card("App use today", "Approved: ${Stats.appMinutes(a, Prefs.approved(a))} min\nRestricted: ${Stats.appMinutes(a, Prefs.blocked(a))} min")
        val week = (6 downTo 0).map { it to Stats.read(a, it).optLong("protected") / 60 }
        val detail = card("Protected minutes, 7 days", "Tap a bar for details")
        chart(week.map { it.second.toFloat() }, week.map { Insights.dayLabel(it.first) }, ChartView.Mode.BARS) { i ->
            val back = week[i].first
            val d = Stats.read(a, back)
            detail.text = "${Insights.dayLabel(back)}: ${week[i].second} min, ${d.optLong("blocks")} blocks, ${d.optLong("missions")} missions"
        }
        card("Heatmap, last 28 days", "Brighter means more protected time")
        val grid = GridLayout(a).apply { columnCount = 7 }
        for (back in 27 downTo 0) {
            val m = Stats.read(a, back).optLong("protected") / 60
            grid.addView(View(a).apply {
                setBackgroundColor(UiTheme.accent(a))
                alpha = 0.12f + 0.88f * minOf(m / 240f, 1f)
                setOnClickListener { Toast.makeText(a, "${Insights.dayLabel(back)}: $m min", Toast.LENGTH_SHORT).show() }
            }, GridLayout.LayoutParams().apply { width = dp(32); height = dp(32); setMargins(dp(3), dp(3), dp(3), dp(3)) })
        }
        box.addView(grid)
        val trendDetail = card("Distraction trend, 30 days", Insights.distractionTrend(a) + "\nTap a point for a day.")
        val blocks30 = (29 downTo 0).map { it to Stats.read(a, it).optLong("blocks") }
        chart(blocks30.map { it.second.toFloat() }, blocks30.map { Insights.dayLabel(it.first) }, ChartView.Mode.LINE) { i ->
            trendDetail.text = "${Insights.dayLabel(blocks30[i].first)}: ${blocks30[i].second} blocked attempts"
        }
        card("Session consistency", Insights.consistency(a))
        val kept = (13 downTo 0).map { back ->
            val d = Stats.read(a, back)
            val total = d.optLong("sessions")
            back to if (total == 0L) 0L else (total - d.optLong("sessions_missed")) * 100 / total
        }
        val keptDetail = card("Windows kept per day, 14 days (%)", "Tap a bar for a day. Empty means no finished windows.")
        chart(kept.map { it.second.toFloat() }, kept.map { Insights.dayLabel(it.first) }, ChartView.Mode.BARS) { i ->
            keptDetail.text = "${Insights.dayLabel(kept[i].first)}: ${kept[i].second}% of windows kept"
        }
        card("Approved-app history", Insights.approvedHistory(a))
        val appr = (13 downTo 0).map { it to Stats.read(a, it).optLong("approved_min") }
        val apprDetail = card("Approved app minutes, 14 days", "Tap a bar for a day.")
        chart(appr.map { it.second.toFloat() }, appr.map { Insights.dayLabel(it.first) }, ChartView.Mode.BARS) { i ->
            apprDetail.text = "${Insights.dayLabel(appr[i].first)}: ${appr[i].second} min in approved apps"
        }
        card("AI app patterns", Insights.aiPatterns(a))
        card("AI Focus Control", AiControl.summary(a, 7) + "\nTap for limits, apps and the AI report") {
            a.startActivity(Intent(a, AiControlActivity::class.java))
        }
        card("Distraction tracking", Attempts.summary(a, 7) + "\nTap for charts, per-app detail and the report") {
            a.startActivity(Intent(a, AttemptsActivity::class.java))
        }
        card("Weekly report", "Tap to read and share your weekly report") { report() }
        card("Top distractions, 30 days", Stats.top(a, "app:", 30).take(5)
            .joinToString("\n") { "${Insights.app(a, it.first)}: ${it.second}" }.ifEmpty { "None recorded" })
        card("Profile starts, 30 days", Stats.top(a, "profile:", 30)
            .joinToString("\n") { "${it.first}: ${it.second}" }.ifEmpty { "None recorded" })
        val total = Missions.list(a).length()
        card("Mission completion rate", if (total == 0) "No missions" else "${(total - Missions.openCount(a)) * 100 / total}%")
        card("Productivity score", Insights.score(a) + "\n40% days with protection (of 7), 40% missions completed, 20% approved vs restricted app time today. Missing parts are left out. It does not measure learning.")
        card("Open", "Full event history") { open("LOG") }
    }

    private fun report() {
        val text = Insights.weeklyReport(a)
        android.app.AlertDialog.Builder(a).setTitle("Weekly report").setMessage(text)
            .setPositiveButton("Share") { _, _ ->
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                try { a.startActivity(Intent.createChooser(send, "Share report")) } catch (_: Exception) { }
            }
            .setNegativeButton("Close", null).show()
    }

    private fun chart(values: List<Float>, labels: List<String>, mode: ChartView.Mode, pick: (Int) -> Unit) {
        box.addView(ChartView(a).also {
            it.set(values, labels, mode)
            it.onPick = pick
        }, LinearLayout.LayoutParams(-1, dp(150)).apply { topMargin = dp(6); bottomMargin = dp(6) })
    }

    private fun system() {
        fun check(name: String, ok: Boolean, action: String) =
            card(name, if (ok) "OK" else "Needs attention - tap to fix") {
                try { a.startActivity(Intent(action)) } catch (_: Exception) { }
            }
        val secure = { key: String -> Settings.Secure.getString(a.contentResolver, key)?.contains(a.packageName) == true }
        @Suppress("DEPRECATION")
        val usage = (a.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager)
            .checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), a.packageName) == AppOpsManager.MODE_ALLOWED
        check("Accessibility", secure("enabled_accessibility_services"), Settings.ACTION_ACCESSIBILITY_SETTINGS)
        check("Usage access", usage, Settings.ACTION_USAGE_ACCESS_SETTINGS)
        check("Notification access", secure("enabled_notification_listeners"), Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        check("Overlay permission", Settings.canDrawOverlays(a), Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
        check("Battery optimisation off",
            (a.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(a.packageName),
            Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        check("Exact alarms",
            Build.VERSION.SDK_INT < 31 || (a.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms(),
            Settings.ACTION_SETTINGS)
        check("Notifications",
            (a.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).areNotificationsEnabled(),
            Settings.ACTION_SETTINGS)
        check("Clock integrity", abs(TrustedClock.now() - System.currentTimeMillis()) < 1000, Settings.ACTION_DATE_SETTINGS)
        val health = ServiceHealth.report(a)
        card("Service health", (if (health.level == 0) "OK" else if (health.level == 1) "Degraded" else "Cannot block apps") +
            "\n" + health.lines.joinToString("\n")) { show(5) }
        card("Schedule status", scheduleStatus())
        card("Database status", databaseStatus())
        card("Backup status", backupStatus()) { open("SETTINGS") }
        card(DeviceOwner.statusLine(a), "Optional extra lock. Tap for details.") { a.startActivity(Intent(a, LimitationsActivity::class.java)) }
        card("Open", "Limitations: what Holdfast cannot do") { a.startActivity(Intent(a, LimitationsActivity::class.java)) }
        card("Open", "Settings, backup and changelog") { open("SETTINGS") }
    }

    private fun scheduleStatus(): String {
        val hol = Prefs.isHoliday(a)
        val day = when {
            Prefs.isVacationActive(a) -> "Vacation"
            !Prefs.isAnswered(a) -> "Not set yet (School Day timetable in use)"
            hol -> "Holiday"
            else -> "School Day"
        }
        val windows = Schedule.windows(a, hol)
        val list = windows.joinToString(", ") { "${Schedule.fmt(it.first)}-${Schedule.fmt(it.second)}" }.ifEmpty { "none" }
        return "Day: $day\nNow: ${FocusEngine.state(a).line}\nWindows today (${windows.size}): $list\n" +
            "Finished today: ${Stats.sum(a, "sessions", 1)}, missed: ${Stats.sum(a, "sessions_missed", 1)}\n" +
            "Bypasses left this week: ${Prefs.bypassesRemainingThisWeek(a)}"
    }

    private fun databaseStatus(): String {
        val since = Tracking.trackingSince(a)
        return "Storage: ${Db.status(a)}; settings and statistics in preferences\n" +
            "Statistics days: ${Stats.dayCount(a)}\nEvent log entries: ${EventLog.list(a).size} of 100\n" +
            "Missions: ${Missions.list(a).length()}\nHeld notifications: ${NotificationBatcher.heldCount(a)}\n" +
            "Tracking since: " + if (since == 0L) "not started" else java.text.SimpleDateFormat("MMM d, yyyy", java.util.Locale.getDefault()).format(java.util.Date(since))
    }

    private fun backupStatus(): String {
        val fmt = java.text.SimpleDateFormat("MMM d, yyyy h:mm a", java.util.Locale.getDefault())
        val last = BackupManager.lastExport(a)
        val restored = BackupManager.lastRestore(a)
        val age = if (last == 0L) -1 else ((TrustedClock.now() - last) / 86_400_000L).toInt()
        return "Last export: " + (if (last == 0L) "never" else fmt.format(java.util.Date(last)) + " ($age days ago)") +
            (if (restored != 0L) "\nLast restore: " + fmt.format(java.util.Date(restored)) else "") +
            when {
                last == 0L -> "\nExport a backup from Settings. Statistics are included."
                age >= 7 -> "\nYour last backup is over a week old. Tap to open Settings."
                else -> "\nBackup is recent."
            }
    }
}
