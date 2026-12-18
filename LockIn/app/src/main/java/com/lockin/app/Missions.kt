package com.lockin.app

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.content.Context
import android.os.Bundle
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/** Revision task list: add, tick off, remove, with optional deadline, priority and planned slot. */
object Missions {
    data class Item(
        val index: Int, val title: String, val done: Boolean,
        val due: Int, val pri: Int, val planDay: Int, val planWin: Int
    ) {
        val priLabel get() = when (pri) { 3 -> "high"; 1 -> "low"; else -> "normal" }
    }

    private fun sp(c: Context) = c.getSharedPreferences("focus", Context.MODE_PRIVATE)

    fun list(c: Context): JSONArray =
        try { JSONArray(sp(c).getString("revision_missions", "[]")) } catch (_: Exception) { JSONArray() }

    fun save(c: Context, a: JSONArray) { sp(c).edit().putString("revision_missions", a.toString()).apply() }

    fun openCount(c: Context): Int {
        val a = list(c)
        return (0 until a.length()).count { a.optJSONObject(it)?.optBoolean("done") == false }
    }

    fun items(c: Context): List<Item> {
        val a = list(c)
        return (0 until a.length()).mapNotNull { i ->
            a.optJSONObject(i)?.let {
                Item(i, it.optString("title"), it.optBoolean("done"), it.optInt("due", 0),
                    it.optInt("pri", 2).coerceIn(1, 3), it.optInt("plan_day", 0), it.optInt("plan_win", -1))
            }
        }
    }

    fun add(c: Context, title: String) {
        if (title.isBlank()) return
        save(c, list(c).put(JSONObject().put("title", title.trim()).put("done", false)))
        EventLog.add(c, "Added revision mission: ${title.trim()}")
    }

    fun setDone(c: Context, index: Int, done: Boolean) {
        val a = list(c)
        val item = a.getJSONObject(index).put("done", done)
        save(c, a)
        Stats.add(c, "missions", if (done) 1L else -1L)
        if (done) EventLog.add(c, "Completed revision mission: ${item.optString("title")}")
    }

    fun remove(c: Context, index: Int) {
        val a = list(c)
        a.remove(index)
        save(c, a)
    }

    private fun edit(c: Context, index: Int, change: (JSONObject) -> Unit) {
        val a = list(c)
        val o = a.optJSONObject(index) ?: return
        change(o)
        save(c, a)
    }

    fun setDue(c: Context, index: Int, ymd: Int) = edit(c, index) { it.put("due", ymd) }
    fun setPriority(c: Context, index: Int, pri: Int) = edit(c, index) { it.put("pri", pri.coerceIn(1, 3)) }
    fun setPlan(c: Context, index: Int, day: Int, win: Int) = edit(c, index) { it.put("plan_day", day).put("plan_win", win) }

    /** Whole days from today to a YYYYMMDD date; negative when overdue. */
    fun daysUntil(ymd: Int): Int {
        val d = Calendar.getInstance().apply { set(ymd / 10000, (ymd % 10000) / 100 - 1, ymd % 100, 12, 0, 0) }
        val t = TrustedClock.calendar().apply { set(Calendar.HOUR_OF_DAY, 12); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0) }
        return Math.round((d.timeInMillis - t.timeInMillis) / 86_400_000.0).toInt()
    }

    private fun urgent(i: Item) = i.due > 0 && daysUntil(i.due) <= 2

    /** Open missions, most pressing first: due within 2 days (or overdue), then priority, then earliest deadline. */
    fun sortedOpen(c: Context): List<Item> = items(c).filter { !it.done }.sortedWith(
        compareBy<Item>({ if (urgent(it)) 0 else 1 }, { -it.pri }, { if (it.due > 0) it.due else Int.MAX_VALUE }, { it.index })
    )

    fun describe(i: Item): String {
        val bits = ArrayList<String>()
        if (i.due > 0) {
            val d = daysUntil(i.due)
            bits.add(when {
                d < 0 -> "overdue since ${Prefs.fmtYmd(i.due)}"
                d == 0 -> "due today"
                d == 1 -> "due tomorrow"
                else -> "due ${Prefs.fmtYmd(i.due)}"
            })
        }
        if (i.pri != 2) bits.add("${i.priLabel} priority")
        if (!i.done && i.planDay > 0 && i.planWin >= 0) bits.add("planned ${Prefs.fmtYmd(i.planDay)} ${Schedule.fmt(i.planWin)}")
        return if (bits.isEmpty()) i.title else "${i.title}  (${bits.joinToString(", ")})"
    }
}

/** Proposes and, once confirmed, records which mission goes in which study window. */
object Planner {
    data class Slot(val ymd: Int, val win: Int)
    data class Entry(val item: Missions.Item, val slot: Slot?, val late: Boolean)

    private const val DAYS = 7

    private fun ymdOf(cal: Calendar) =
        cal.get(Calendar.YEAR) * 10000 + (cal.get(Calendar.MONTH) + 1) * 100 + cal.get(Calendar.DAY_OF_MONTH)

    /**
     * Free windows over the next days. Today uses the chosen day type; later days assume the School Day
     * timetable on weekdays and the Holiday timetable on weekends. Vacation days are skipped.
     */
    fun slots(c: Context): List<Slot> {
        val out = ArrayList<Slot>()
        val nowMin = Schedule.minutesNow()
        for (d in 0 until DAYS) {
            val cal = TrustedClock.calendar().apply { add(Calendar.DAY_OF_YEAR, d) }
            val ymd = ymdOf(cal)
            if (ymd in Prefs.vacationStart(c)..Prefs.vacationEnd(c) && Prefs.vacationStart(c) > 0) continue
            val weekend = cal.get(Calendar.DAY_OF_WEEK).let { it == Calendar.SATURDAY || it == Calendar.SUNDAY }
            val holiday = if (d == 0 && Prefs.isAnswered(c)) Prefs.isHoliday(c) else weekend
            for (w in Schedule.windows(c, holiday)) if (d > 0 || w.first > nowMin) out.add(Slot(ymd, w.first))
        }
        return out
    }

    fun proposal(c: Context): List<Entry> {
        val free = slots(c).toMutableList()
        return Missions.sortedOpen(c).map { m ->
            val s = if (free.isEmpty()) null else free.removeAt(0)
            Entry(m, s, s != null && m.due > 0 && s.ymd > m.due)
        }
    }

    fun text(entries: List<Entry>): String {
        if (entries.isEmpty()) return "No open missions."
        return entries.joinToString("\n") { e ->
            val where = e.slot?.let { "${Prefs.fmtYmd(it.ymd)} ${Schedule.fmt(it.win)}" } ?: "no free window in the next $DAYS days"
            "$where - ${e.item.title}" + if (e.late) "  (after its deadline)" else ""
        }
    }

    /** Writes the confirmed plan. Missions without a slot lose any old plan. */
    fun apply(c: Context, entries: List<Entry>) {
        for (e in entries) Missions.setPlan(c, e.item.index, e.slot?.ymd ?: 0, e.slot?.win ?: -1)
        EventLog.add(c, "Confirmed revision plan (${entries.count { it.slot != null }} of ${entries.size} missions placed)")
    }

    /** Open missions whose planned day has passed. */
    fun slipped(c: Context): List<Missions.Item> =
        Missions.items(c).filter { !it.done && it.planDay in 1 until Prefs.todayYmd() }
}

class MissionsActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        title = "Revision missions"
        render()
    }

    private fun render() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 40, 40, 40) }
        val input = EditText(this).apply { hint = "What will you revise?"; setSingleLine() }
        box.addView(input)
        box.addView(Button(this).apply {
            text = "Add mission"
            setOnClickListener { Missions.add(this@MissionsActivity, input.text.toString()); render() }
        })
        val all = Missions.items(this)
        for (finished in listOf(false, true)) {
            val rows = (if (finished) all.filter { it.done } else Missions.sortedOpen(this))
            box.addView(TextView(this).apply {
                text = (if (finished) "Completed" else "To do") + " (${rows.size})"
                setPadding(0, 32, 0, 8)
            })
            for (m in rows) box.addView(CheckBox(this).apply {
                text = if (finished) m.title else Missions.describe(m)
                isChecked = finished
                setOnClickListener { Missions.setDone(this@MissionsActivity, m.index, isChecked); render() }
                setOnLongClickListener { menu(m); true }
            })
        }
        box.addView(TextView(this).apply {
            text = "Hold a mission to set a deadline or priority, or to remove it."
            setPadding(0, 32, 0, 0)
        })
        setContentView(ScrollView(this).apply { fitsSystemWindows = true; addView(box) })
    }

    private fun menu(m: Missions.Item) {
        val items = arrayOf("Set deadline", "Clear deadline", "Set priority", "Remove")
        AlertDialog.Builder(this).setTitle(m.title).setItems(items) { _, i ->
            when (i) {
                0 -> pickDate(m)
                1 -> { Missions.setDue(this, m.index, 0); render() }
                2 -> pickPriority(m)
                else -> confirmRemove(m.index)
            }
        }.show()
    }

    private fun pickDate(m: Missions.Item) {
        val cal = TrustedClock.calendar()
        DatePickerDialog(this, { _, y, mo, d ->
            Missions.setDue(this, m.index, y * 10000 + (mo + 1) * 100 + d)
            render()
        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
    }

    private fun pickPriority(m: Missions.Item) {
        val labels = arrayOf("High", "Normal", "Low")
        val values = intArrayOf(3, 2, 1)
        AlertDialog.Builder(this).setTitle("Priority").setItems(labels) { _, i ->
            Missions.setPriority(this, m.index, values[i]); render()
        }.show()
    }

    private fun confirmRemove(index: Int) {
        AlertDialog.Builder(this).setMessage("Remove this mission?")
            .setPositiveButton("Remove") { _, _ -> Missions.remove(this, index); render() }
            .setNegativeButton("Cancel", null).show()
    }
}
