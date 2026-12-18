package com.lockin.app

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * Android Quick Settings tile (swipe-down shade):
 * Shows live LockIn status and opens LockIn when tapped.
 */
class LockInTileService : TileService() {
    companion object {
        fun requestUpdate(c: Context) {
            try {
                requestListeningState(c, ComponentName(c, LockInTileService::class.java))
            } catch (_: Exception) { }
        }
    }

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        refreshTile()
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                val pi = PendingIntent.getActivity(
                    this, 8801, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                startActivityAndCollapse(pi)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        } catch (_: Exception) {
            try { startActivity(intent) } catch (_: Exception) { }
        }
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        tile.label = "Holdfast"
        val st = FocusEngine.state(this)
        tile.state = if (st.active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        setSub(tile, when (st.kind) {
            FocusEngine.Kind.INSTANT -> "${st.title} (${Prefs.instantRemainingMinutes(this)}m)"
            FocusEngine.Kind.BYPASS -> "Bypass (${Prefs.bypassRemainingMinutes(this)}m)"
            FocusEngine.Kind.BREAK -> "Break \u2022 ${st.detail.replaceFirstChar { it.uppercase() }}"
            else -> st.line.replaceFirstChar { it.uppercase() }
        })
        tile.updateTile()
    }

    private fun setSub(tile: Tile, text: String) {
        if (Build.VERSION.SDK_INT >= 29) {
            tile.subtitle = text
        }
    }
}
