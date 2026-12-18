package com.lockin.app

import android.app.Activity
import android.content.Context
import android.os.SystemClock
import android.widget.Toast

/** Single place that starts, ends, describes and enforces focus sessions. */
object FocusEngine {
    enum class Kind { INSTANT, SCHEDULED, BYPASS, VACATION, BREAK }

    /**
     * What Holdfast is doing now. [title] and [detail] are the short form (tile, sections);
     * [badge] and [body] are the wording for the home screen status card.
     */
    data class State(
        val kind: Kind, val title: String, val detail: String, val active: Boolean,
        val badge: String = title, val body: String = detail
    ) {
        val line: String get() = if (detail.isEmpty()) title else "$title - $detail"
    }

    private var lastHousekeeping = 0L

    /** True when blocking must be enforced right now. Also drives the per-tick housekeeping. */
    fun enforcing(c: Context): Boolean {
        val on = Prefs.inSession(c)
        Stats.sample(c, on)
        val now = SystemClock.elapsedRealtime()
        if (now - lastHousekeeping > 5_000L) {
            lastHousekeeping = now
            try { Profiles.tick(c) } catch (_: Exception) { }
            try { Tracking.tick(c) } catch (_: Exception) { }
            try { DeviceOwner.sync(c) } catch (_: Exception) { }
        }
        // A bounded, signature-protected status pulse keeps JARVIS aligned with
        // Hold Fast focus/break transitions without granting it enforcement control.
        JarvisStatusPublisher.publish(c)
        return on
    }

    fun shouldBlock(c: Context, pkg: String, blocked: Set<String>, cls: String? = null): Boolean =
        pkg != c.packageName && pkg != "com.android.systemui" && !MusicPass.handles(c, pkg) && enforcing(c) &&
            Profiles.isRestricted(c, pkg, blocked) && !NotifRules.callAllowed(c, pkg, cls)

    /** One description of what Holdfast is doing now, used by the home screen, sections and tile. */
    fun state(c: Context): State {
        val hol = Prefs.isHoliday(c)
        return when {
            Prefs.isInstantSessionActive(c) -> {
                val name = Profiles.active(c)?.name ?: "Instant Focus"
                val s = maxOf(0L, (Prefs.instantSessionUntil(c) - TrustedClock.now()) / 1000)
                val how = when (cancelPolicy(c)) {
                    "locked" -> "This session cannot be ended early."
                    "questions" -> "Ending early needs the emergency questions."
                    else -> "Tap Cancel Instant anytime to end."
                }
                State(
                    Kind.INSTANT, name, "%d:%02d left".format(s / 60, s % 60), true,
                    badge = "$name Active",
                    body = "${Prefs.instantRemainingMinutes(c)}m remaining  \u2022  $how"
                )
            }
            Prefs.isVacationActive(c) -> State(
                Kind.VACATION, "Vacation mode", "blocking paused", false,
                badge = "Vacation Mode",
                body = "All blocking is paused until ${Prefs.fmtYmd(Prefs.vacationEnd(c))}.\nEnjoy your time off."
            )
            Prefs.inScheduledSession(c) && Prefs.isBypassActive(c) -> {
                val end = Schedule.current(c, hol)?.second
                State(
                    Kind.BYPASS, "Emergency bypass", "${Prefs.bypassRemainingMinutes(c)} min left", false,
                    badge = "Emergency Bypass Active",
                    body = "Apps unlocked for ${Prefs.bypassRemainingMinutes(c)}m" +
                        if (end != null) "  \u2022  Window ends at ${Schedule.fmt(end)}" else ""
                )
            }
            Prefs.inScheduledSession(c) -> {
                val end = Schedule.current(c, hol)?.second
                val left = if (end != null) end - Schedule.minutesNow() else 0
                State(
                    Kind.SCHEDULED, "Scheduled focus", if (end != null) "until ${Schedule.fmt(end)}" else "", true,
                    badge = "Focus Active",
                    body = (if (end != null) "Until ${Schedule.fmt(end)} (${left / 60}h ${left % 60}m left)\n" else "") +
                        "Apps, timetable, vacation, and day mode are locked."
                )
            }
            else -> {
                val nx = Schedule.next(c, hol)
                State(
                    Kind.BREAK, "Break", if (nx != null) "next ${Schedule.fmt(nx.first)}" else "no more windows today", false,
                    badge = "Break Time",
                    body = if (nx != null) "Next session at ${Schedule.fmt(nx.first)}" else "No more sessions today"
                )
            }
        }
    }

    /** Starts an Instant Focus session, optionally owned by a profile. */
    fun startInstant(c: Context, minutes: Int, profile: Profile? = null): Boolean {
        if (Prefs.inRawSession(c)) return false
        Prefs.startInstantSession(c, minutes)
        Profiles.attach(c, profile)
        if (profile != null) {
            Stats.add(c, "profile:${profile.name}")
            EventLog.add(c, "Started ${profile.name} ($minutes min)")
        } else {
            Stats.add(c, "profile:Instant Focus")
            EventLog.add(c, "Started Instant Focus ($minutes min)")
        }
        afterChange(c)
        return true
    }

    /** What the running instant session asks for before it may end early: free, questions or locked. */
    fun cancelPolicy(c: Context): String = Profiles.active(c)?.emergencyPolicy ?: "free"

    /** Ends an instant session after the profile policy has been satisfied. */
    fun cancelInstant(c: Context): Boolean {
        if (!Prefs.isInstantSessionActive(c)) return false
        Prefs.cancelInstantSession(c)
        NotificationBatcher.tickTransition(c)
        EventLog.add(c, "Instant focus session cancelled")
        afterChange(c)
        return true
    }

    /** Applies the session's end-early policy, then ends it. Returns after asking if needed. */
    fun requestCancel(a: Activity, done: () -> Unit) {
        when (cancelPolicy(a)) {
            "locked" -> Toast.makeText(a, "This profile cannot be ended early.", Toast.LENGTH_LONG).show()
            "questions" -> EmergencyBypass.launch(a, endsSession = true, onUnlocked = { if (cancelInstant(a)) done() })
            else -> if (cancelInstant(a)) done()
        }
    }

    private fun afterChange(c: Context) {
        JarvisStatusPublisher.publish(c, force = true)
        LockInTileService.requestUpdate(c)
        GuardService.start(c)
        try { DeviceOwner.sync(c, force = true) } catch (_: Exception) { }
    }
}
