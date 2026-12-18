package com.lockin.app

import android.content.Context
import android.content.Intent
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

object Prefs {
    const val MAX_WEEKLY_BYPASSES = 5
    const val BYPASS_DURATION_MS = 30L * 60L * 1000L
    const val DEFAULT_ACCENT = 0xFF35D0F2.toInt() // Holdfast Cyan

    private fun sp(c: Context) = c.getSharedPreferences("focus", Context.MODE_PRIVATE)

    private fun today(): String {
        val c = TrustedClock.calendar()
        return "${c.get(Calendar.YEAR)}-${c.get(Calendar.DAY_OF_YEAR)}"
    }

    fun todayYmd(): Int {
        val c = TrustedClock.calendar()
        return c.get(Calendar.YEAR) * 10000 + (c.get(Calendar.MONTH) + 1) * 100 + c.get(Calendar.DAY_OF_MONTH)
    }

    fun fmtYmd(ymd: Int): String {
        if (ymd <= 0) return ""
        val y = ymd / 10000
        val m = (ymd % 10000) / 100
        val d = ymd % 100
        val cal = Calendar.getInstance().apply { set(y, m - 1, d, 0, 0, 0) }
        return SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(cal.time)
    }

    private fun weekKey(): String {
        val c = TrustedClock.calendar().apply {
            firstDayOfWeek = Calendar.MONDAY
            minimalDaysInFirstWeek = 4
        }
        return "${c.weekYear}-W${c.get(Calendar.WEEK_OF_YEAR)}"
    }

    fun isAnswered(c: Context) = sp(c).getString("day", "") == today()
    fun isHoliday(c: Context) = isAnswered(c) && sp(c).getBoolean("holiday", false)

    // --- Vacation Mode (inclusive start..end date range in YYYYMMDD) ---

    fun vacationStart(c: Context): Int = sp(c).getInt("vac_start", 0)
    fun vacationEnd(c: Context): Int = sp(c).getInt("vac_end", 0)

    fun setVacation(c: Context, startYmd: Int, endYmd: Int) {
        sp(c).edit().putInt("vac_start", startYmd).putInt("vac_end", endYmd).apply()
    }

    fun clearVacation(c: Context) {
        sp(c).edit().putInt("vac_start", 0).putInt("vac_end", 0).apply()
    }

    fun isVacationActive(c: Context): Boolean {
        val s = vacationStart(c)
        val e = vacationEnd(c)
        if (s <= 0 || e < s) return false
        val t = todayYmd()
        return t in s..e
    }

    fun hasUpcomingOrActiveVacation(c: Context): Boolean {
        val s = vacationStart(c)
        val e = vacationEnd(c)
        if (s <= 0 || e < s) return false
        return todayYmd() <= e
    }

    // --- Instant Focus Session (can be cancelled with 1 click; scheduled sessions cannot) ---

    fun instantSessionUntil(c: Context): Long = sp(c).getLong("instant_until", 0L)

    fun isInstantSessionActive(c: Context): Boolean = TrustedClock.now() < instantSessionUntil(c)

    fun instantRemainingMinutes(c: Context): Int {
        val rem = instantSessionUntil(c) - TrustedClock.now()
        if (rem <= 0L) return 0
        return ((rem + 59999L) / 60000L).toInt()
    }

    fun startInstantSession(c: Context, minutes: Int) {
        val until = TrustedClock.now() + minutes.toLong() * 60000L
        sp(c).edit().putLong("instant_until", until).apply()
    }

    fun cancelInstantSession(c: Context) {
        sp(c).edit().putLong("instant_until", 0L).apply()
    }

    /** True when inside a scheduled timetable window (and not on vacation). Cannot be 1-click cancelled. */
    fun inScheduledSession(c: Context) = !isVacationActive(c) && Schedule.current(c, isHoliday(c)) != null

    /** True whenever locked by either a scheduled window or an active instant focus session. */
    fun inRawSession(c: Context) = inScheduledSession(c) || isInstantSessionActive(c)

    /** True when blocking should actively enforce restrictions. */
    fun inSession(c: Context) = (inScheduledSession(c) && !isBypassActive(c)) || isInstantSessionActive(c)

    /** Once answered for today (School Day or Holiday), day mode is locked for the rest of the day. */
    fun setDay(c: Context, holiday: Boolean): Boolean {
        if (isAnswered(c)) return false
        sp(c).edit().putString("day", today()).putBoolean("holiday", holiday).apply()
        return true
    }

    // --- Emergency Bypass (5 per week, 30 min each, no waiting period) ---

    fun bypassesUsedThisWeek(c: Context): Int = sp(c).getInt("bypass_wk_" + weekKey(), 0)

    fun bypassesRemainingThisWeek(c: Context): Int =
        maxOf(0, MAX_WEEKLY_BYPASSES - bypassesUsedThisWeek(c))

    fun bypassUntil(c: Context): Long = sp(c).getLong("bypass_until", 0L)

    fun isBypassActive(c: Context): Boolean = TrustedClock.now() < bypassUntil(c)

    fun bypassRemainingMinutes(c: Context): Int {
        val rem = bypassUntil(c) - TrustedClock.now()
        if (rem <= 0L) return 0
        return ((rem + 59999L) / 60000L).toInt()
    }

    fun activateBypass(c: Context): Boolean {
        val used = bypassesUsedThisWeek(c)
        if (used >= MAX_WEEKLY_BYPASSES) return false
        Stats.add(c, "bypass")
        val until = TrustedClock.now() + BYPASS_DURATION_MS
        sp(c).edit()
            .putInt("bypass_wk_" + weekKey(), used + 1)
            .putLong("bypass_until", until)
            .apply()
        return true
    }

    fun cancelBypass(c: Context) {
        sp(c).edit().putLong("bypass_until", 0L).apply()
    }

    // --- Block Screen Auto-Redirect Settings ---

    fun notifBatchingEnabled(c: Context): Boolean = sp(c).getBoolean("notif_batching", true)

    fun setNotifBatchingEnabled(c: Context, enabled: Boolean) {
        sp(c).edit().putBoolean("notif_batching", enabled).apply()
    }

    fun autoRedirectEnabled(c: Context): Boolean = sp(c).getBoolean("auto_redirect", true)

    fun setAutoRedirectEnabled(c: Context, enabled: Boolean) {
        sp(c).edit().putBoolean("auto_redirect", enabled).apply()
    }

    fun defaultStudyApp(c: Context): String = sp(c).getString("default_study_app", "") ?: ""

    fun setDefaultStudyApp(c: Context, pkg: String) {
        sp(c).edit().putString("default_study_app", pkg).apply()
    }

    fun resolveStudyAppPkg(c: Context): String? {
        val configured = defaultStudyApp(c)
        if (configured.isNotEmpty() && c.packageManager.getLaunchIntentForPackage(configured) != null) {
            return configured
        }
        return approved(c).firstOrNull { c.packageManager.getLaunchIntentForPackage(it) != null }
    }

    // --- Appearance preferences (font + accent color) ---

    fun fontKey(c: Context): String = sp(c).getString("font_key", "times") ?: "times"

    fun setFontKey(c: Context, key: String) {
        sp(c).edit().putString("font_key", key).apply()
    }

    fun accentColor(c: Context): Int = sp(c).getInt("accent_color", DEFAULT_ACCENT)

    fun setAccentColor(c: Context, color: Int) {
        sp(c).edit().putInt("accent_color", color).apply()
    }

    fun hueShiftEnabled(c: Context): Boolean = sp(c).getBoolean("hue_shift", false)

    fun setHueShiftEnabled(c: Context, enabled: Boolean) {
        sp(c).edit().putBoolean("hue_shift", enabled).apply()
    }

    // --- Blocked & Approved Apps ---

    fun blocked(c: Context): MutableSet<String> =
        HashSet<String>(sp(c).getStringSet("blocked", emptySet()) ?: emptySet<String>())
    fun setBlocked(c: Context, s: Set<String>) {
        sp(c).edit().putStringSet("blocked", HashSet<String>(s)).apply()
    }

    fun addBlock(c: Context) {
        val k = "blk_" + today()
        sp(c).edit().putInt(k, sp(c).getInt(k, 0) + 1).apply()
    }
    fun blocksToday(c: Context) = sp(c).getInt("blk_" + today(), 0)

    /** First run only: pre-tick well-known distraction apps that are installed. */
    fun seed(c: Context, installed: Set<String>) {
        if (sp(c).getBoolean("seeded", false)) return
        val known = listOf(
            "com.google.android.youtube", "com.instagram.android", "com.facebook.katana",
            "com.facebook.lite", "com.snapchat.android", "com.zhiliaoapp.musically",
            "com.ss.android.ugc.trill", "com.twitter.android", "com.netflix.mediaclient",
            "com.reddit.frontpage", "in.startv.hotstar", "com.amazon.avod.thirdpartyclient",
            "com.discord"
        )
        val s = blocked(c)
        for (p in known) if (p in installed) s.add(p)
        setBlocked(c, s)
        sp(c).edit().putBoolean("seeded", true).apply()
    }

    fun approved(c: Context): MutableSet<String> =
        HashSet<String>(sp(c).getStringSet("approved", emptySet()) ?: emptySet<String>())
    fun setApproved(c: Context, s: Set<String>) {
        sp(c).edit().putStringSet("approved", HashSet<String>(s)).apply()
    }

    /** First run: tick Marks JEE & NEET Prep, NEXORA JEE, MyExams if installed (matched by app name). */
    fun seedApproved(c: Context, apps: List<Pair<String, String>>) {
        if (sp(c).getBoolean("apprSeeded", false)) return
        val s = approved(c)
        for (a in apps) {
            val l = a.second.lowercase()
            val n = l.replace(" ", "")
            if ((l.contains("marks") && (l.contains("jee") || l.contains("neet"))) || l.contains("nexora jee") || n.contains("myexams")) s.add(a.first)
        }
        setApproved(c, s)
        sp(c).edit().putBoolean("apprSeeded", true).apply()
    }

    /** Apps that can never be blocked (settings, launcher, dialer, installer, this app). */
    fun safePkgs(c: Context): Set<String> {
        val s = hashSetOf(
            c.packageName, "android", "com.android.settings", "com.android.systemui",
            "com.android.dialer", "com.google.android.dialer", "com.android.phone",
            "com.android.emergency", "com.android.packageinstaller",
            "com.google.android.packageinstaller", "com.android.permissioncontroller",
            "com.android.permissioncontroller"
        )
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        for (r in c.packageManager.queryIntentActivities(home, 0)) s.add(r.activityInfo.packageName)
        return s
    }
}
