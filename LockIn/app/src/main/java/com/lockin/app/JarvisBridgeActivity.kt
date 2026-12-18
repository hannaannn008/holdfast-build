package com.lockin.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle

/**
 * Narrow, user-visible companion bridge for the separate JARVIS app.
 *
 * Only the installed com.nexora.jarvis package may call this activity for a result.
 * STATUS returns a read-only snapshot. INTERVENTION displays a prompt and never silently
 * changes focus policy, blocks an app, or modifies device administration.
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
        const val ACTION_INTERVENTION = "com.nexora.jarvis.action.MENTOR_INTERVENTION"

        const val EXTRA_CONNECTED = "holdfast_connected"
        const val EXTRA_ACTIVE = "focus_active"
        const val EXTRA_TITLE = "focus_title"
        const val EXTRA_DETAIL = "focus_detail"
        const val EXTRA_KIND = "focus_kind"
        const val EXTRA_CHECKED_AT = "checked_at"
        const val EXTRA_MESSAGE = "mentor_message"
        const val EXTRA_INTERVENTION_SHOWN = "intervention_shown"
    }
}
