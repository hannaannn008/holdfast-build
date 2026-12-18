package com.lockin.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Choices for each profile policy: key to label. The first entry is the default. */
object Policy {
    val start = listOf("now" to "Start immediately", "confirm" to "Ask me to confirm first")
    val end = listOf(
        "notify" to "Notify when finished",
        "silent" to "End silently",
        "extend" to "Notify, with a +15 min button"
    )
    val emergency = listOf(
        "free" to "End early with one tap",
        "questions" to "End early only after the emergency questions",
        "locked" to "No early end"
    )
    val notif = listOf(
        "blocked" to "Hold notifications from blocked apps",
        "all" to "Hold every notification except exceptions",
        "none" to "Do not hold notifications"
    )
    val ai = listOf("allow" to "AI apps allowed", "block" to "Block known AI apps")

    fun label(list: List<Pair<String, String>>, key: String) =
        (list.firstOrNull { it.first == key } ?: list[0]).second

    fun valid(list: List<Pair<String, String>>, key: String?) =
        if (list.any { it.first == key }) key!! else list[0].first
}

/** Well-known AI assistant apps. Only installed ones matter. */
object AiApps {
    val packages = setOf(
        "com.openai.chatgpt", "com.anthropic.claude", "com.google.android.apps.bard",
        "com.microsoft.copilot", "ai.perplexity.app.android", "com.deepseek.chat", "ai.x.grok"
    )
    fun isAi(pkg: String) = pkg in packages
}

data class Profile(
    val id: String, val name: String, val description: String,
    var minutes: Int, var enabled: Boolean = true,
    var restricted: Set<String> = emptySet(), var allowed: Set<String> = emptySet(),
    var startPolicy: String = "now", var endPolicy: String = "notify",
    var emergencyPolicy: String = "free", var notifPolicy: String = "blocked",
    var aiPolicy: String = "allow"
)

object Profiles {
    private fun sp(c: Context) = c.getSharedPreferences("focus", Context.MODE_PRIVATE)
    private fun defaults() = listOf(
        Profile("jee", "JEE Deep Focus", "Long study block", 90),
        Profile("revision", "Revision Mode", "Revision and reference reading", 45),
        Profile("custom", "Custom Focus", "Your own rules", 60)
    )

    private fun JSONObject.set(key: String): Set<String> {
        val a = optJSONArray(key) ?: return emptySet()
        return (0 until a.length()).map { a.getString(it) }.toSet()
    }

    private fun Profile.json(): JSONObject = JSONObject().put("minutes", minutes).put("enabled", enabled)
        .put("restricted", JSONArray(restricted)).put("allowed", JSONArray(allowed))
        .put("start", startPolicy).put("end", endPolicy).put("emergency", emergencyPolicy)
        .put("notif", notifPolicy).put("ai", aiPolicy)

    fun all(c: Context): List<Profile> {
        val saved = try { JSONObject(sp(c).getString("profiles", "{}") ?: "{}") } catch (_: Exception) { JSONObject() }
        return defaults().map { p ->
            saved.optJSONObject(p.id)?.let { o ->
                p.minutes = o.optInt("minutes", p.minutes).coerceIn(5, 360)
                p.enabled = o.optBoolean("enabled", true)
                p.restricted = o.set("restricted")
                p.allowed = o.set("allowed")
                p.startPolicy = Policy.valid(Policy.start, o.optString("start", null))
                p.endPolicy = Policy.valid(Policy.end, o.optString("end", null))
                p.emergencyPolicy = Policy.valid(Policy.emergency, o.optString("emergency", null))
                p.notifPolicy = Policy.valid(Policy.notif, o.optString("notif", null))
                p.aiPolicy = Policy.valid(Policy.ai, o.optString("ai", null))
            }
            p
        }
    }

    fun toJson(c: Context): JSONObject = JSONObject().also { root ->
        all(c).forEach { root.put(it.id, it.json()) }
    }

    fun restore(c: Context, o: JSONObject) {
        if (!Prefs.inRawSession(c)) sp(c).edit().putString("profiles", o.toString()).apply()
    }

    fun save(c: Context, p: Profile) {
        if (Prefs.inRawSession(c)) return
        val root = toJson(c)
        root.put(p.id, p.json())
        sp(c).edit().putString("profiles", root.toString()).apply()
    }

    fun start(c: Context, p: Profile): Boolean {
        if (!p.enabled) return false
        return FocusEngine.startInstant(c, p.minutes, p)
    }

    /** Called by the engine when it starts a session: links (or unlinks) the owning profile. */
    fun attach(c: Context, p: Profile?) {
        val e = sp(c).edit()
        if (p == null) e.remove("profile_id").putLong("profile_until", -1L)
        else e.putString("profile_id", p.id).putLong("profile_until", Prefs.instantSessionUntil(c))
        e.apply()
    }

    /** The profile that owns the running instant session, if any. */
    fun active(c: Context): Profile? {
        if (!Prefs.isInstantSessionActive(c)) return null
        if (sp(c).getLong("profile_until", -1L) != Prefs.instantSessionUntil(c)) return null
        val id = sp(c).getString("profile_id", null)
        return all(c).firstOrNull { it.id == id }
    }

    /** Notification policy of the running profile; the plain default when none runs. */
    fun notifPolicy(c: Context): String = active(c)?.notifPolicy ?: "blocked"

    /** Allowed apps never weaken a scheduled timetable window. */
    fun isRestricted(c: Context, pkg: String, base: Set<String>): Boolean {
        val p = active(c) ?: return pkg in base
        if (pkg in p.allowed && !Prefs.inScheduledSession(c)) return false
        if (p.aiPolicy == "block" && AiControl.isAi(c, pkg)) return true
        return pkg in base || pkg in p.restricted
    }

    // --- End-of-session policy ---

    /** Extends the owning profile's session by [minutes]. Used by the +15 min notification button. */
    fun extend(c: Context, minutes: Int) {
        val id = sp(c).getString("profile_id", null) ?: return
        val until = Prefs.instantSessionUntil(c)
        // Only a session that just ended naturally (or is still running) can be extended.
        if (until != sp(c).getLong("profile_until", -1L)) return
        val newUntil = maxOf(until, TrustedClock.now()) + minutes * 60_000L
        c.getSharedPreferences("focus", Context.MODE_PRIVATE).edit().putLong("instant_until", newUntil).apply()
        sp(c).edit().putLong("profile_until", newUntil).putLong("profile_end_done", 0L).apply()
        EventLog.add(c, "Extended profile $id by $minutes min")
        LockInTileService.requestUpdate(c)
        GuardService.start(c)
    }

    /** Cheap check, called from the engine: posts the end-of-session notification once. */
    fun tick(c: Context) {
        val until = sp(c).getLong("profile_until", -1L)
        if (until <= 0L || TrustedClock.now() < until) return
        if (sp(c).getLong("profile_end_done", 0L) == until) return
        sp(c).edit().putLong("profile_end_done", until).apply()
        // Cancelled sessions have instant_until reset to 0, so they never reach here as "finished".
        if (Prefs.instantSessionUntil(c) != until) return
        val p = all(c).firstOrNull { it.id == sp(c).getString("profile_id", null) } ?: return
        EventLog.add(c, "${p.name} finished")
        Stats.add(c, "profile_done")
        if (p.endPolicy != "silent") Notifier.profileEnded(c, p.name, p.endPolicy == "extend")
    }
}
