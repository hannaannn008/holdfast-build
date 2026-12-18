package com.lockin.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/**
 * Narrow, user-visible companion bridge for the separate JARVIS app.
 *
 * Only com.nexora.jarvis may call this activity for a result. Data actions are
 * read-only snapshots; intervention is a visible prompt and never changes policy.
 */
class JarvisBridgeActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (callingActivity?.packageName != JARVIS_PACKAGE) {
            setResult(RESULT_CANCELED)
            finish()
            return
        }

        when (intent.action) {
            ACTION_STATUS -> returnStatus()
            ACTION_STUDY_CONTEXT -> returnStudyContext()
            ACTION_INTERVENTION -> showIntervention()
            else -> {
                setResult(RESULT_CANCELED)
                finish()
            }
        }
    }

    private fun returnStatus() {
        val state = FocusEngine.state(this)
        val result = Intent().apply {
            putExtra(EXTRA_CONNECTED, true)
            putExtra(EXTRA_ACTIVE, state.active)
            putExtra(EXTRA_TITLE, state.title)
            putExtra(EXTRA_DETAIL, state.detail)
            putExtra(EXTRA_KIND, state.kind.name)
            putExtra(EXTRA_CHECKED_AT, System.currentTimeMillis())
        }
        setResult(RESULT_OK, result)
        finish()
    }

    /**
     * Explicitly requested, read-only planning context. No database handles,
     * mutable preferences, policy controls or unrestricted activity data leave
     * Hold Fast. Payload size and list lengths are bounded.
     */
    private fun returnStudyContext() {
        val state = FocusEngine.state(this)
        val holiday = Prefs.isHoliday(this)
        val now = Schedule.minutesNow()
        val windows = JSONArray()
        Schedule.windows(this, holiday).take(12).forEach { (start, end) ->
            windows.put(JSONObject().put("start_minute", start).put("end_minute", end))
        }

        val missions = JSONArray()
        Missions.sortedOpen(this).take(MAX_MISSIONS).forEach { item ->
            missions.put(
                JSONObject()
                    .put("title", item.title.take(160))
                    .put("priority", item.priLabel)
                    .put("due_ymd", item.due)
                    .put("planned_day_ymd", item.planDay)
                    .put("planned_window_minute", item.planWin)
            )
        }

        val dayStart = TrustedClock.calendar().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val snapshot = JSONObject()
            .put("schema_version", STUDY_CONTEXT_SCHEMA)
            .put("generated_at_ms", System.currentTimeMillis())
            .put("focus", JSONObject()
                .put("active", state.active)
                .put("title", state.title.take(160))
                .put("detail", state.detail.take(240))
                .put("kind", state.kind.name))
            .put("timetable", JSONObject()
                .put("day_type", if (holiday) "holiday" else "school")
                .put("current_minute", now)
                .put("windows", windows))
            .put("missions", missions)
            .put("progress", JSONObject()
                .put("completed_focus_sessions_today", Db.completedSince(this, dayStart))
                .put("focus_seconds_today", Db.focusSeconds(this, dayStart))
                .put("protected_seconds_today", Stats.read(this, 0).optLong("protected"))
                .put("completed_missions_today", Stats.read(this, 0).optLong("missions")))

        setResult(
            RESULT_OK,
            Intent().putExtra(EXTRA_STUDY_CONTEXT_JSON, snapshot.toString().take(MAX_PAYLOAD_CHARS))
                .putExtra(EXTRA_SCHEMA_VERSION, STUDY_CONTEXT_SCHEMA)
        )
        finish()
    }

    private fun showIntervention() {
        val message = intent.getStringExtra(EXTRA_MESSAGE)
            ?.trim()
            ?.take(500)
            ?.takeIf { it.isNotEmpty() }
            ?: "Return to the study mission you selected."

        AlertDialog.Builder(this)
            .setTitle("JARVIS · AI Mentor")
            .setMessage(message)
            .setPositiveButton("Open Hold Fast") { _, _ ->
                setResult(RESULT_OK, Intent().putExtra(EXTRA_INTERVENTION_SHOWN, true))
                startActivity(Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                })
                finish()
            }
            .setNegativeButton("Dismiss") { _, _ ->
                setResult(RESULT_OK, Intent().putExtra(EXTRA_INTERVENTION_SHOWN, true))
                finish()
            }
            .setOnCancelListener {
                setResult(RESULT_CANCELED)
                finish()
            }
            .show()
    }

    companion object {
        const val JARVIS_PACKAGE = "com.nexora.jarvis"
        const val ACTION_STATUS = "com.nexora.jarvis.action.HOLDFAST_STATUS"
        const val ACTION_STUDY_CONTEXT = "com.nexora.jarvis.action.STUDY_CONTEXT"
        const val ACTION_INTERVENTION = "com.nexora.jarvis.action.MENTOR_INTERVENTION"

        const val EXTRA_CONNECTED = "holdfast_connected"
        const val EXTRA_ACTIVE = "focus_active"
        const val EXTRA_TITLE = "focus_title"
        const val EXTRA_DETAIL = "focus_detail"
        const val EXTRA_KIND = "focus_kind"
        const val EXTRA_CHECKED_AT = "checked_at"
        const val EXTRA_STUDY_CONTEXT_JSON = "study_context_json"
        const val EXTRA_SCHEMA_VERSION = "schema_version"
        const val EXTRA_MESSAGE = "mentor_message"
        const val EXTRA_INTERVENTION_SHOWN = "intervention_shown"

        private const val STUDY_CONTEXT_SCHEMA = 1
        private const val MAX_MISSIONS = 15
        private const val MAX_PAYLOAD_CHARS = 8_000
    }
}
