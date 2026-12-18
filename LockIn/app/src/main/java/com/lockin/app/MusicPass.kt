package com.lockin.app

import android.content.Context
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Spotify (and Spotify Lite) during study sessions: the music keeps playing from outside the app,
 * and the app may be opened only briefly to change the song. Each visit and the day's total are
 * capped, a short pause follows an over-long visit, and screens that look like video are blocked.
 * Holdfast never kills these apps' processes, so playback is not interrupted.
 * Applies only while a focus session is enforcing.
 */
object MusicPass {
    val packages = setOf("com.spotify.music", "com.spotify.lite")
    val VISITS = listOf(30, 45, 60, 90)
    val DAILY = listOf(5, 10, 15, 20)
    private const val PAUSE_MS = 3 * 60_000L

    private fun sp(c: Context) = c.getSharedPreferences("music", Context.MODE_PRIVATE)
    fun enabled(c: Context) = sp(c).getBoolean("on", true)
    fun setEnabled(c: Context, v: Boolean) { sp(c).edit().putBoolean("on", v).apply() }
    fun visitSec(c: Context) = sp(c).getInt("visit", 60)
    fun setVisitSec(c: Context, v: Int) { sp(c).edit().putInt("visit", v).apply() }
    fun dailyMin(c: Context) = sp(c).getInt("daily", 10)
    fun setDailyMin(c: Context, v: Int) { sp(c).edit().putInt("daily", v).apply() }

    fun handles(c: Context, pkg: String) = pkg in packages && enabled(c)
    fun usedTodaySec(c: Context): Long = Stats.read(c, 0).optLong("music_sec")
    fun pauseLeftSec(c: Context): Long = maxOf(0L, (sp(c).getLong("pause_until", 0L) - TrustedClock.now()) / 1000L)

    private var lastTick = 0L
    private var lastSeen = 0L
    private var carryMs = 0L
    private var visit = 0L
    @Volatile private var lastGuard = 0L

    fun deny(c: Context, pkg: String, reason: String) {
        Stats.add(c, "music_denied")
        Blocker.after(c, pkg, false, reason, "music")
    }

    /** On opening the app: refuse during a pause or once the day's time is used. True when it refused. */
    fun guard(c: Context, pkg: String): Boolean {
        if (!handles(c, pkg) || BlockActivity.isVisible) return false
        val now = SystemClock.elapsedRealtime()
        if (now - lastGuard < 1200L) return false
        val pause = pauseLeftSec(c)
        val reason = when {
            pause > 0L -> "Song switching is paused for ${pause / 60}m ${pause % 60}s. Your music keeps playing."
            usedTodaySec(c) >= dailyMin(c) * 60L -> "Today's ${dailyMin(c)} min of song switching is used. Your music keeps playing."
            else -> return false
        }
        lastGuard = now
        deny(c, pkg, reason)
        return true
    }

    /** Every 2 seconds while a session enforces, with the window on screen. */
    @Synchronized
    fun sweep(c: Context, root: AccessibilityNodeInfo?) {
        val now = SystemClock.elapsedRealtime()
        val dt = if (lastTick == 0L) 0L else now - lastTick
        lastTick = now
        val pkg = root?.packageName?.toString() ?: ""
        if (!handles(c, pkg)) {
            if (now - lastSeen > 5_000L) visit = 0L
            return
        }
        lastSeen = now
        if (looksLikeVideo(root)) {
            deny(c, pkg, "Videos are blocked while you study. Music only.")
            return
        }
        if (dt in 1L..10_000L) {
            carryMs += dt
            val s = carryMs / 1000L
            if (s > 0L) { carryMs -= s * 1000L; visit += s; Stats.add(c, "music_sec", s) }
        }
        if (visit >= visitSec(c) || usedTodaySec(c) >= dailyMin(c) * 60L) {
            visit = 0L
            sp(c).edit().putLong("pause_until", TrustedClock.now() + PAUSE_MS).apply()
            deny(c, pkg, "Song-switching time is up. Pick your song, then back to study. Your music keeps playing.")
        }
    }

    /** Heuristic: the screen text mentions video. It can miss video screens or flag a screen by mistake. */
    private fun looksLikeVideo(root: AccessibilityNodeInfo?): Boolean {
        val sb = StringBuilder()
        collect(root, sb, 0)
        val t = sb.toString().lowercase()
        return t.contains("video") || t.contains("watch ") || t.contains("clips")
    }

    private fun collect(n: AccessibilityNodeInfo?, sb: StringBuilder, depth: Int) {
        if (n == null || depth > 15 || sb.length > 6000) return
        n.text?.let { sb.append(it).append(' ') }
        n.contentDescription?.let { sb.append(it).append(' ') }
        for (i in 0 until n.childCount) collect(n.getChild(i), sb, depth + 1)
    }

    fun summary(c: Context): String =
        "${usedTodaySec(c) / 60} of ${dailyMin(c)} min of song switching used today\n" +
            "Each visit: ${visitSec(c)} seconds" + if (pauseLeftSec(c) > 0L) "\nPaused for ${pauseLeftSec(c) / 60}m ${pauseLeftSec(c) % 60}s" else ""
}

class MusicPassActivity : HoldfastScreen("Music pass") {
    private fun pick(title: String, labels: List<String>, current: Int, done: (Int) -> Unit) {
        android.app.AlertDialog.Builder(this).setTitle(title)
            .setSingleChoiceItems(labels.toTypedArray(), current) { d, i -> d.dismiss(); done(i) }.show()
    }

    private fun change(loosens: Boolean, action: () -> Unit) {
        if (loosens && Prefs.inRawSession(this)) toast("Locked during a focus session.") else { action(); render() }
    }

    override fun build() {
        val on = MusicPass.enabled(this)
        val st = card("Spotify during study")
        text(st, "Music keeps playing from outside the app. You may open Spotify briefly to change the song. " +
            "Long visits are cut off and video screens are blocked. Holdfast never stops your music.")
        text(st, MusicPass.summary(this), false).setPadding(0, dp(12), 0, 0)
        button(st, if (on) "Music pass: on" else "Music pass: off", if (on) UiTheme.PillStyle.PRIMARY else UiTheme.PillStyle.SECONDARY) {
            change(on) { MusicPass.setEnabled(this, !on) }
        }
        val lim = card("Limits")
        button(lim, "Each visit: ${MusicPass.visitSec(this)} seconds") {
            val old = MusicPass.visitSec(this)
            pick("Each visit", MusicPass.VISITS.map { "$it seconds" }, MusicPass.VISITS.indexOf(old)) { i ->
                val v = MusicPass.VISITS[i]; change(v > old) { MusicPass.setVisitSec(this, v) }
            }
        }
        button(lim, "Song switching per day: ${MusicPass.dailyMin(this)} min") {
            val old = MusicPass.dailyMin(this)
            pick("Per day", MusicPass.DAILY.map { "$it min" }, MusicPass.DAILY.indexOf(old)) { i ->
                val v = MusicPass.DAILY[i]; change(v > old) { MusicPass.setDailyMin(this, v) }
            }
        }
        text(lim, "After an over-long visit, Spotify is closed to you for 3 minutes. " +
            "Video detection reads on-screen words, so it can miss some video screens. " +
            "Applies only during focus sessions. Needs Accessibility.").setPadding(0, dp(10), 0, 0)
    }
}
