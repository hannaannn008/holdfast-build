package com.lockin.app

import android.app.Notification
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper

/**
 * Backup foreground monitor used ONLY when Accessibility service is turned off.
 * When Accessibility is active, this service stops itself so no persistent notification appears.
 */
class GuardService : Service() {
    companion object {
        @Volatile var running = false
        fun start(c: Context) {
            if (FocusAccessibilityService.connected) {
                try { c.stopService(Intent(c, GuardService::class.java)) } catch (_: Exception) { }
                return
            }
            try { c.startForegroundService(Intent(c, GuardService::class.java)) } catch (_: Exception) { }
        }
    }

    private val h = Handler(Looper.getMainLooper())
    private var cur = ""
    private var last = System.currentTimeMillis() - 60000
    private var lastBlock = 0L
    private var lastAiPkg = ""
    private var lastAiTick = 0L
    private lateinit var safe: Set<String>
    private val tick = object : Runnable {
        override fun run() {
            if (FocusAccessibilityService.connected) {
                stopSelf()
                return
            }
            try { check() } catch (_: Exception) { }
            h.postDelayed(this, 500)
        }
    }

    override fun onCreate() {
        super.onCreate()
        running = true
        safe = Prefs.safePkgs(this)
        Notifier.channels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (FocusAccessibilityService.connected) {
            stopSelf()
            return START_NOT_STICKY
        }
        val n = Notification.Builder(this, "guard")
            .setSmallIcon(R.drawable.ic_notif_lock)
            .setColor(Prefs.accentColor(this))
            .setContentTitle("Holdfast backup active")
            .setContentText("Enable Accessibility in Holdfast to run silently without this notification.")
            .setOngoing(true)
            .build()
        startForeground(2, n)
        h.removeCallbacks(tick)
        h.post(tick)
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        h.removeCallbacks(tick)
        super.onDestroy()
    }

    override fun onBind(i: Intent?): IBinder? = null

    private fun poll() {
        val um = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val now = System.currentTimeMillis()
        val ev = um.queryEvents(last, now)
        val e = UsageEvents.Event()
        while (ev.hasNextEvent()) {
            ev.getNextEvent(e)
            if (e.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND) cur = e.packageName
            else if (e.eventType == UsageEvents.Event.MOVE_TO_BACKGROUND && e.packageName == cur) cur = ""
        }
        last = now - 2000
    }

    private fun check() {
        poll()
        ServiceHealth.beat(this, "guard")
        if (cur.isNotEmpty()) Discipline.setFg(cur)
        try { Discipline.tick(this) } catch (_: Exception) { }
        if (cur in MusicPass.packages) { try { MusicPass.guard(this, cur) } catch (_: Exception) { } }
        if (AiControl.enabled(this)) {
            try {
                if (cur != lastAiPkg) { lastAiPkg = cur; if (cur.isNotEmpty() && cur !in safe) AiControl.guard(this, cur) }
                if (System.currentTimeMillis() - lastAiTick >= 2000L) {
                    lastAiTick = System.currentTimeMillis()
                    AiControl.tick(this, cur)
                }
            } catch (_: Exception) { }
        }
        if (!FocusEngine.enforcing(this)) return
        if (cur.isEmpty() || cur in safe) return
        val now = System.currentTimeMillis()
        if (FocusEngine.shouldBlock(this, cur, Prefs.blocked(this)) && now - lastBlock > 1000) {
            lastBlock = now
            Blocker.after(this, cur, false)
        }
    }
}
