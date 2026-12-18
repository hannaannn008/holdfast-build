package com.lockin.app

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock

object Blocker {
    private val recent = HashMap<String, MutableList<Long>>()

    /** Counts blocks of one app in the last minute. */
    private fun repeats(pkg: String): Int = synchronized(recent) {
        val now = SystemClock.elapsedRealtime()
        val l = recent.getOrPut(pkg) { mutableListOf() }
        l.removeAll { now - it > 60_000L }
        l.add(now)
        l.size
    }

    /**
     * Shows the calm full-screen BlockActivity immediately and terminates the blocked app's
     * background process. Never kicks the user to the homescreen.
     */
    fun after(c: Context, pkg: String?, tamper: Boolean = false, aiReason: String? = null, kind: String = "ai") {
        val n = if (tamper || pkg == null) 0 else repeats(pkg)
        if (!tamper) {
            Prefs.addBlock(c)
            Stats.add(c, "blocks")
            if (pkg != null) Stats.add(c, "app:$pkg")
            if (pkg != null && AiControl.isAi(c, pkg)) Stats.add(c, "ai_blocks")
            Stats.add(c, "hour:${TrustedClock.calendar().get(java.util.Calendar.HOUR_OF_DAY)}")
            val appName = resolveLabel(c, pkg)
            EventLog.add(c, if (aiReason == null) "Blocked $appName" else if (kind == "music") "Music pass: $appName time ended" else "AI Focus Control stopped $appName")
            Attempts.record(c, pkg, if (aiReason != null) kind else "block", n)
        } else {
            EventLog.add(c, "Guarded Holdfast settings during study window")
            Attempts.record(c, null, "tamper", 1)
        }
        showBlockCard(c, pkg, tamper, aiReason)
        if (pkg != null) {
            kill(c, pkg)
            Handler(Looper.getMainLooper()).postDelayed({ kill(c, pkg) }, 350)
            if (n >= 3) {
                // Persistent re-opening: kill again later in case the app restarted itself.
                Handler(Looper.getMainLooper()).postDelayed({ kill(c, pkg) }, 1500)
                if (n == 3) {
                    Stats.add(c, "persist")
                    EventLog.add(c, "Repeated attempts to open ${resolveLabel(c, pkg)}")
                }
            }
        }
    }

    private fun showBlockCard(c: Context, blockedPkg: String?, tamper: Boolean, aiReason: String?) {
        try {
            val i = Intent(c, BlockActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION
                )
                if (blockedPkg != null) putExtra("blocked_pkg", blockedPkg)
                putExtra("tamper", tamper)
                if (aiReason != null) putExtra("ai_reason", aiReason)
            }
            c.startActivity(i)
        } catch (_: Exception) { }
    }

    private fun resolveLabel(c: Context, pkg: String?): String {
        if (pkg.isNullOrEmpty()) return "app"
        return try {
            val ai = c.packageManager.getApplicationInfo(pkg, 0)
            c.packageManager.getApplicationLabel(ai).toString()
        } catch (_: Exception) {
            pkg
        }
    }

    fun kill(c: Context, pkg: String) {
        if (MusicPass.handles(c, pkg)) return // never stop the music
        try {
            (c.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).killBackgroundProcesses(pkg)
        } catch (_: Exception) { }
    }
}
