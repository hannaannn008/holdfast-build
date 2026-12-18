package com.lockin.app

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * User-enabled accessibility service. During study windows only (never during vacation or bypass):
 *  1) shows the calm BlockActivity over blocked apps and terminates their background process,
 *  2) guards Settings Force-Stop / Uninstall screens for LockIn without ever kicking to Home,
 *  3) never triggers on SystemUI (notification shade / Quick Settings) or LockIn itself.
 */
class FocusAccessibilityService : AccessibilityService() {
    companion object { @Volatile var connected = false }

    private val h = Handler(Looper.getMainLooper())
    private var blockedCache: Set<String> = emptySet()
    private var lastAct = 0L
    @Volatile private var lastClass: String? = null
    @Volatile private var lastClassPkg: String? = null
    private val settingsGuards = setOf(
        "com.android.settings",
        "com.google.android.packageinstaller",
        "com.android.packageinstaller"
    )

    private val sweep = object : Runnable {
        override fun run() {
            try {
                blockedCache = Prefs.blocked(this@FocusAccessibilityService)
                try { Discipline.tick(this@FocusAccessibilityService) } catch (_: Exception) { }
                ServiceHealth.beat(this@FocusAccessibilityService, "a11y")
                if (AiControl.enabled(this@FocusAccessibilityService)) {
                    val front = try { rootInActiveWindow?.packageName?.toString() ?: "" } catch (_: Exception) { "" }
                    try { AiControl.tick(this@FocusAccessibilityService, front) } catch (_: Exception) { }
                }
                if (FocusEngine.enforcing(this@FocusAccessibilityService) && !BlockActivity.isVisible) {
                    try { MusicPass.sweep(this@FocusAccessibilityService, rootInActiveWindow) } catch (_: Exception) { }
                    scanActiveBlocked()
                    for (p in blockedCache) Blocker.kill(this@FocusAccessibilityService, p)
                }
            } catch (_: Exception) { }
            h.postDelayed(this, 2000)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        connected = true
        blockedCache = Prefs.blocked(this)
        stopService(Intent(this, GuardService::class.java))
        h.removeCallbacks(sweep)
        h.post(sweep)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        connected = false
        h.removeCallbacks(sweep)
        GuardService.start(this)
        return super.onUnbind(intent)
    }

    override fun onInterrupt() { }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        if (e == null) return
        val pkg = e.packageName?.toString() ?: return
        if (e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            Discipline.setFg(pkg)
            lastClassPkg = pkg
            lastClass = e.className?.toString()
        }
        if (pkg == packageName || pkg == "com.android.systemui") return
        // AI Focus Control works inside and outside study windows, so it runs before the enforcing check.
        if (e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            try { if (AiControl.guard(this, pkg)) return } catch (_: Exception) { }
        }
        if (!FocusEngine.enforcing(this)) return
        if (BlockActivity.isVisible) return

        try {
            if (MusicPass.guard(this, pkg)) return
            if (FocusEngine.shouldBlock(this, pkg, blockedCache, if (pkg == lastClassPkg) lastClass else null)) {
                hit(pkg, false)
            } else if (pkg in settingsGuards && tampering()) {
                hit(null, true)
            }
        } catch (_: Exception) { }
    }

    private fun hit(pkg: String?, tamper: Boolean) {
        val now = System.currentTimeMillis()
        if (now - lastAct < 1200) return
        lastAct = now
        Blocker.after(this, pkg, tamper)
    }

    private fun scanActiveBlocked() {
        val activePkg = rootInActiveWindow?.packageName?.toString() ?: return
        if (activePkg == packageName || activePkg == "com.android.systemui") return
        if (FocusEngine.shouldBlock(this, activePkg, blockedCache, if (activePkg == lastClassPkg) lastClass else null)) {
            hit(activePkg, false)
        }
    }

    private fun tampering(): Boolean {
        val root = rootInActiveWindow ?: return false
        val t = collect(root, StringBuilder(), 0).toString().lowercase()
        if (!t.contains("holdfast")) return false
        return t.contains("force stop") || t.contains("uninstall") || t.contains("use holdfast")
    }

    private fun collect(n: AccessibilityNodeInfo?, sb: StringBuilder, depth: Int): StringBuilder {
        if (n == null || depth > 20) return sb
        n.text?.let { sb.append(it).append(' ') }
        n.contentDescription?.let { sb.append(it).append(' ') }
        for (i in 0 until n.childCount) collect(n.getChild(i), sb, depth + 1)
        return sb
    }
}
