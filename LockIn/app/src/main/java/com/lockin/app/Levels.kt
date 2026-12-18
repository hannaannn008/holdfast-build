package com.lockin.app

import android.content.Context
import android.widget.ProgressBar
import kotlin.math.sqrt

/** Section 8. Mission Manager: daily and weekly targets, achievements, XP and levels. */
object Progress {
    val DAILY_MIN = listOf(60, 120, 180, 240, 300, 360)
    val WEEKLY_MIN = listOf(300, 600, 900, 1200, 1500, 2000)
    val DAILY_MISSIONS = listOf(1, 2, 3, 5)
    private val titles = listOf("Starter", "Focused", "Steady", "Disciplined", "Relentless", "Scholar", "Master", "Legend")

    data class Ach(val id: String, val title: String, val desc: String, val test: (Context) -> Boolean)

    private fun sp(c: Context) = c.getSharedPreferences("progress", Context.MODE_PRIVATE)
    fun dailyMin(c: Context) = sp(c).getInt("daily_min", 240)
    fun weeklyMin(c: Context) = sp(c).getInt("weekly_min", 1200)
    fun dailyMissions(c: Context) = sp(c).getInt("daily_missions", 2)
    fun setDailyMin(c: Context, v: Int) { sp(c).edit().putInt("daily_min", v).apply() }
    fun setWeeklyMin(c: Context, v: Int) { sp(c).edit().putInt("weekly_min", v).apply() }
    fun setDailyMissions(c: Context, v: Int) { sp(c).edit().putInt("daily_missions", v).apply() }

    fun protectedToday(c: Context) = Stats.sum(c, "protected", 1) / 60
    fun protectedWeek(c: Context) = Stats.sum(c, "protected", 7) / 60
    fun missionsToday(c: Context) = Stats.sum(c, "missions", 1)

    /** 1 XP per protected minute, 20 per mission done, 15 per completed timer stretch. */
    fun xp(c: Context): Long = Stats.sum(c, "protected", 365) / 60 + Stats.sum(c, "missions", 365) * 20 + Db.completedFocus(c) * 15
    fun level(xp: Long): Int = sqrt(xp / 100.0).toInt() + 1
    fun nextAt(level: Int): Long = 100L * level * level
    fun startAt(level: Int): Long = 100L * (level - 1) * (level - 1)
    fun title(level: Int) = titles[minOf(level - 1, titles.size - 1)]

    private fun best(c: Context) = (0 until 60).maxOf { Stats.read(c, it).optLong("protected") } / 60

    val achievements = listOf(
        Ach("first", "First step", "Protect any study time") { Stats.sum(it, "protected", 365) > 0 },
        Ach("hour", "Full hour", "60 protected minutes in one day") { best(it) >= 60 },
        Ach("day4h", "Four-hour day", "240 protected minutes in one day") { best(it) >= 240 },
        Ach("streak3", "Three in a row", "3-day streak") { Insights.streak(it) >= 3 },
        Ach("streak7", "Week streak", "7-day streak") { Insights.streak(it) >= 7 },
        Ach("streak30", "Month streak", "30-day streak") { Insights.streak(it) >= 30 },
        Ach("hours100", "100 hours", "100 protected hours in total") { Stats.sum(it, "protected", 365) >= 360_000 },
        Ach("missions10", "Mission runner", "Complete 10 missions") { Stats.sum(it, "missions", 365) >= 10 },
        Ach("timer10", "Timer habit", "Complete 10 timer stretches") { Db.completedFocus(it) >= 10 },
        Ach("cleanweek", "Clean week", "7 active days, no bypass") {
            (0 until 7).all { d -> Stats.read(it, d).optLong("protected") > 0 } && Stats.sum(it, "bypass", 7) == 0L
        },
        Ach("target", "Target hit", "Reach today's protected-minute target") { protectedToday(it) >= dailyMin(it) }
    )

    private var lastCheck = 0L

    /** Unlocks what has been earned; returns the new titles. Throttled to every 10 minutes unless forced. */
    @Synchronized
    fun check(c: Context, force: Boolean = false): List<String> {
        val now = android.os.SystemClock.elapsedRealtime()
        if (!force && lastCheck != 0L && now - lastCheck < 600_000L) return emptyList()
        lastCheck = now
        val fresh = ArrayList<String>()
        val have = Db.unlocked(c)
        for (a in achievements) {
            if (a.id in have) continue
            val earned = try { a.test(c) } catch (_: Exception) { false }
            if (earned && Db.unlock(c, a.id)) { fresh.add(a.title); EventLog.add(c, "Achievement unlocked: ${a.title}") }
        }
        return fresh
    }

    fun summary(c: Context): String { val x = xp(c); val l = level(x); return "Level $l ${title(l)}, $x XP" }
}

class LevelsActivity : HoldfastScreen("Missions and levels") {
    private fun pick(title: String, labels: List<String>, current: Int, done: (Int) -> Unit) {
        android.app.AlertDialog.Builder(this).setTitle(title)
            .setSingleChoiceItems(labels.toTypedArray(), current) { d, i -> d.dismiss(); done(i) }.show()
    }

    /** Raising a target is always fine; lowering one is locked during a focus session. */
    private fun set(old: Int, new: Int, apply: () -> Unit) {
        if (new < old && Prefs.inRawSession(this)) toast("Targets cannot be lowered during a focus session.") else { apply(); render() }
    }

    private fun bar(parent: android.widget.LinearLayout, value: Long, max: Int) {
        parent.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            this.max = maxOf(max, 1); progress = minOf(value, max.toLong()).toInt()
        }, android.widget.LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
    }

    override fun build() {
        val fresh = Progress.check(this, true)
        if (fresh.isNotEmpty()) toast("Unlocked: " + fresh.joinToString())
        val x = Progress.xp(this)
        val l = Progress.level(x)
        val lv = card("Level $l  ${Progress.title(l)}")
        text(lv, "$x XP. Next level at ${Progress.nextAt(l)} XP.\n1 XP per protected minute, 20 per mission, 15 per completed timer stretch.", false)
        bar(lv, x - Progress.startAt(l), (Progress.nextAt(l) - Progress.startAt(l)).toInt())

        val t = card("Targets")
        text(t, "Today: ${Progress.protectedToday(this)} of ${Progress.dailyMin(this)} protected min", false)
        bar(t, Progress.protectedToday(this), Progress.dailyMin(this))
        text(t, "Last 7 days: ${Progress.protectedWeek(this)} of ${Progress.weeklyMin(this)} protected min", false).setPadding(0, dp(12), 0, 0)
        bar(t, Progress.protectedWeek(this), Progress.weeklyMin(this))
        text(t, "Missions today: ${Progress.missionsToday(this)} of ${Progress.dailyMissions(this)}", false).setPadding(0, dp(12), 0, 0)
        bar(t, Progress.missionsToday(this), Progress.dailyMissions(this))
        button(t, "Daily target: ${Progress.dailyMin(this)} min") {
            val o = Progress.dailyMin(this)
            pick("Daily target", Progress.DAILY_MIN.map { "$it min" }, Progress.DAILY_MIN.indexOf(o)) { i -> set(o, Progress.DAILY_MIN[i]) { Progress.setDailyMin(this, Progress.DAILY_MIN[i]) } }
        }
        button(t, "Weekly target: ${Progress.weeklyMin(this)} min") {
            val o = Progress.weeklyMin(this)
            pick("Weekly target", Progress.WEEKLY_MIN.map { "$it min" }, Progress.WEEKLY_MIN.indexOf(o)) { i -> set(o, Progress.WEEKLY_MIN[i]) { Progress.setWeeklyMin(this, Progress.WEEKLY_MIN[i]) } }
        }
        button(t, "Missions per day: ${Progress.dailyMissions(this)}") {
            val o = Progress.dailyMissions(this)
            pick("Missions per day", Progress.DAILY_MISSIONS.map { "$it" }, Progress.DAILY_MISSIONS.indexOf(o)) { i -> set(o, Progress.DAILY_MISSIONS[i]) { Progress.setDailyMissions(this, Progress.DAILY_MISSIONS[i]) } }
        }

        val a = card("Achievements")
        val got = Db.unlocked(this)
        for (ac in Progress.achievements) text(a, (if (ac.id in got) "[x] " else "[ ] ") + ac.title + " - " + ac.desc, ac.id !in got).setPadding(0, dp(4), 0, dp(4))
        button(a, "Open revision missions") { startActivity(android.content.Intent(this, MissionsActivity::class.java)) }
    }
}
