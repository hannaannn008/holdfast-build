package com.lockin.app

import android.content.Context
import android.content.Intent

/**
 * Publishes only Hold Fast's current focus state to the paired JARVIS app.
 * The receiver is protected by JARVIS's signature permission; both release apps
 * must be signed with the same owner-controlled certificate.
 */
object JarvisStatusPublisher {
    private const val ACTION = "com.nexora.jarvis.action.HOLDFAST_STATUS"
    private const val JARVIS_PACKAGE = "com.nexora.jarvis"
    private const val RECEIVE_PERMISSION = "com.nexora.jarvis.permission.RECEIVE_NEXORA_STATUS"
    private const val MIN_INTERVAL_MS = 30_000L

    @Volatile private var lastPublishedAt = 0L

    fun publish(context: Context, force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastPublishedAt < MIN_INTERVAL_MS) return
        val state = FocusEngine.state(context)
        val status = Intent(ACTION).apply {
            setPackage(JARVIS_PACKAGE)
            putExtra("schema_version", 1)
            putExtra("focus_active", state.active)
            putExtra("focus_title", state.title.take(160))
            putExtra("focus_detail", state.detail.take(240))
            putExtra("focus_kind", state.kind.name.take(24))
            putExtra("checked_at_ms", now)
        }
        try {
            context.sendBroadcast(status, RECEIVE_PERMISSION)
            lastPublishedAt = now
        } catch (_: SecurityException) {
            // A missing or differently signed JARVIS install is a normal disconnected state.
        } catch (_: Exception) {
            // Never interfere with Hold Fast's own enforcement path.
        }
    }
}
