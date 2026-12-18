package com.lockin.app

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.media.RingtoneManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Section 7. Smart focus timer: presets, pause/resume, progress ring, summaries, sound. */
object TimerState {
    data class Preset(val name: String, val focusMin: Int, val breakMin: Int)
    val presets = listOf(Preset("Pomodoro", 25, 5), Preset("Deep work", 50, 10), Preset("JEE block", 90, 15), Preset("Quick sprint", 15, 3))
    const val NOTIF_ID = 40

    private fun sp(c: Context) = c.getSharedPreferences("timer", Context.MODE_PRIVATE)
    fun phase(c: Context): String = sp(c).getString("phase", "") ?: ""        // "", "focus", "break"
    fun preset(c: Context): Preset = presets[sp(c).getInt("preset", 0).coerceIn(0, presets.size - 1)]
    fun totalMs(c: Context) = sp(c).getLong("total", 0L)
    fun running(c: Context) = sp(c).getLong("since", 0L) > 0L

    fun remainingMs(c: Context): Long {
        val p = sp(c)
        val since = p.getLong("since", 0L)
        val rem = p.getLong("rem", 0L)
        if (since <= 0L) return rem
        val now = SystemClock.elapsedRealtime()
        if (since > now) return rem // phone restarted; treated as paused
        return maxOf(0L, rem - (now - since))
    }

    fun progress(c: Context): Float = if (totalMs(c) <= 0L) 0f else 1f - remainingMs(c).toFloat() / totalMs(c)

    private fun alarm(c: Context, on: Boolean) {
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = PendingIntent.getBroadcast(c, 40, Intent(c, TimerReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        if (on) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + remainingMs(c) + 500L, pi) else am.cancel(pi)
    }

    private fun begin(c: Context, phase: String, minutes: Int) {
        sp(c).edit().putString("phase", phase).putLong("total", minutes * 60_000L).putLong("rem", minutes * 60_000L)
            .putLong("since", SystemClock.elapsedRealtime()).putLong("phase_start", TrustedClock.now()).apply()
        alarm(c, true)
    }

    fun start(c: Context, index: Int) {
        sp(c).edit().putInt("preset", index).apply()
        begin(c, "focus", presets[index].focusMin)
    }

    fun pause(c: Context) {
        if (!running(c)) return
        sp(c).edit().putLong("rem", remainingMs(c)).putLong("since", 0L).apply()
        alarm(c, false)
    }

    fun resume(c: Context) {
        if (phase(c).isEmpty() || running(c)) return
        sp(c).edit().putLong("since", SystemClock.elapsedRealtime()).apply()
        alarm(c, true)
    }

    private fun elapsedSec(c: Context) = (totalMs(c) - remainingMs(c)) / 1000L

    /** Ends the timer early. A focus stretch of a minute or more is saved as not completed. */
    fun stop(c: Context) {
        if (phase(c) == "focus" && elapsedSec(c) >= 60L) {
            Db.addSession(c, "focus", elapsedSec(c), false, preset(c).name)
            Stats.add(c, "timer_focus_sec", elapsedSec(c))
        }
        sp(c).edit().putString("phase", "").putLong("rem", 0L).putLong("since", 0L).putLong("total", 0L).apply()
        alarm(c, false)
    }

    /** When time ran out: saves the stretch, rings, and starts the break (or ends after a break). True if it finished. */
    @Synchronized
    fun finishIfDone(c: Context): Boolean {
        if (phase(c).isEmpty() || !running(c) || remainingMs(c) > 0L) return false
        val ph = phase(c)
        if (ph == "focus") {
            val secs = totalMs(c) / 1000L
            Db.addSession(c, "focus", secs, true, preset(c).name)
            Stats.add(c, "timer_focus_sec", secs)
            Stats.add(c, "timer_done")
            EventLog.add(c, "Timer finished: ${preset(c).name} (${secs / 60} min)")
            begin(c, "break", preset(c).breakMin)
        } else {
            sp(c).edit().putString("phase", "").putLong("rem", 0L).putLong("since", 0L).putLong("total", 0L).apply()
            alarm(c, false)
        }
        ring(c)
        return true
    }

    fun ring(c: Context) {
        try { RingtoneManager.getRingtone(c, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)).play() } catch (_: Exception) { }
    }

    fun notifyDone(c: Context) {
        Notifier.channels(c)
        val body = if (phase(c) == "break") "Focus stretch done. Take a ${preset(c).breakMin} min break." else "Break over. Back to it."
        val open = PendingIntent.getActivity(c, 41, Intent(c, TimerActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(c, Notifier.CH_SESSION).setSmallIcon(R.drawable.ic_notif_lock).setColor(Prefs.accentColor(c))
            .setContentTitle("Focus timer").setContentText(body).setContentIntent(open).setAutoCancel(true).build()
        (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(NOTIF_ID, n)
    }

    fun todaySummary(c: Context): String {
        val day = Stats.day(0).apply { set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0) }.timeInMillis
        val week = day - 6 * 86_400_000L
        return "Today: ${Db.focusSeconds(c, day) / 60} min focused, ${Db.completedSince(c, day)} completed\n" +
            "7 days: ${Db.focusSeconds(c, week) / 60} min, ${Db.completedSince(c, week)} completed\nAll time: ${Db.completedFocus(c)} completed"
    }
}

class TimerReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { if (TimerState.finishIfDone(c)) TimerState.notifyDone(c) }
}

/** Circular progress ring. */
class RingView(c: Context) : View(c) {
    var progress = 0f
    var color = UiTheme.accent(c)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    override fun onDraw(canvas: Canvas) {
        val d = resources.displayMetrics.density
        p.strokeWidth = 12 * d
        val m = 16 * d
        val box = RectF(m, m, width - m, height - m)
        p.color = UiTheme.SURFACE_ALT
        canvas.drawArc(box, 0f, 360f, false, p)
        p.color = color
        canvas.drawArc(box, -90f, 360f * progress.coerceIn(0f, 1f), false, p)
    }
}

class TimerActivity : HoldfastScreen("Focus timer") {
    private val h = Handler(Looper.getMainLooper())
    private var ring: RingView? = null
    private var clock: TextView? = null
    private val tick = object : Runnable {
        override fun run() {
            if (TimerState.finishIfDone(this@TimerActivity)) { render() }
            else update()
            h.postDelayed(this, 500L)
        }
    }

    private fun update() {
        val rem = TimerState.remainingMs(this) / 1000L
        clock?.text = "%d:%02d".format(rem / 60, rem % 60)
        ring?.progress = TimerState.progress(this)
        ring?.invalidate()
    }

    override fun onResume() { super.onResume(); h.post(tick) }
    override fun onPause() { h.removeCallbacks(tick); super.onPause() }

    override fun build() {
        val ph = TimerState.phase(this)
        val main = card(if (ph.isEmpty()) "Choose a preset" else if (ph == "focus") "Focus: ${TimerState.preset(this).name}" else "Break")
        if (ph.isEmpty()) {
            for ((i, p) in TimerState.presets.withIndex())
                button(main, "${p.name}  ${p.focusMin} min + ${p.breakMin} min break", if (i == 2) UiTheme.PillStyle.PRIMARY else UiTheme.PillStyle.SECONDARY) {
                    TimerState.start(this, i); render()
                }
            text(main, "The timer does not block apps. Start a focus profile for that.").setPadding(0, dp(10), 0, 0)
        } else {
            val r = RingView(this)
            ring = r
            main.addView(r, android.widget.LinearLayout.LayoutParams(-1, dp(240)))
            val t = text(main, "", false, 34f)
            t.gravity = android.view.Gravity.CENTER
            clock = t
            if (TimerState.running(this)) button(main, "Pause") { TimerState.pause(this); render() }
            else button(main, "Resume", UiTheme.PillStyle.PRIMARY) { TimerState.resume(this); render() }
            button(main, if (ph == "focus") "Stop and save" else "Skip break", UiTheme.PillStyle.DANGER) { TimerState.stop(this); render() }
            update()
        }
        val sum = card("Summary")
        text(sum, TimerState.todaySummary(this), false)
        val fmt = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault())
        val recent = Db.recent(this, 8).filter { it[1] == "focus" }
        text(sum, "Recent focus stretches", false, 15f).setPadding(0, dp(10), 0, dp(4))
        if (recent.isEmpty()) text(sum, "None yet")
        for (r in recent) text(sum, "${fmt.format(Date(r[0].toLong()))}  ${r[4]}  ${r[2].toLong() / 60} min" + if (r[3] == "1") "" else "  (stopped early)")
    }
}
