package com.lockin.app

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.os.UserManager

/** Receiver that lets Holdfast be set as Device Owner. It does nothing until that is done by the user. */
class HoldfastAdminReceiver : DeviceAdminReceiver() {
    override fun onEnabled(context: Context, intent: Intent) {
        EventLog.add(context, "Device Owner mode is available")
    }
}

/**
 * Optional Device Owner mode (written from developer documentation; not tested on a device).
 * While a focus session runs and the option is on, it blocks changing date/time (Android 9+)
 * and blocks uninstalling Holdfast. Everything is released between sessions.
 * Setting it up needs an ADB command on a device with no accounts added; see [command].
 */
object DeviceOwner {
    private var lastCheck = 0L
    private var applied: Boolean? = null

    private fun sp(c: Context) = c.getSharedPreferences("focus", Context.MODE_PRIVATE)
    private fun dpm(c: Context) = c.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
    private fun admin(c: Context) = ComponentName(c, HoldfastAdminReceiver::class.java)

    fun command(c: Context) = "adb shell dpm set-device-owner ${c.packageName}/.HoldfastAdminReceiver"

    fun isOwner(c: Context): Boolean = try { dpm(c).isDeviceOwnerApp(c.packageName) } catch (_: Exception) { false }

    fun useWhenOwner(c: Context): Boolean = sp(c).getBoolean("device_owner_use", true)

    fun setUseWhenOwner(c: Context, on: Boolean) {
        if (Prefs.inRawSession(c)) return
        sp(c).edit().putBoolean("device_owner_use", on).apply()
        sync(c, force = true)
    }

    /** Applies or releases the restrictions to match the current session. Cheap when nothing changed. */
    fun sync(c: Context, force: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastCheck < 5_000L) return
        lastCheck = now
        if (!isOwner(c)) return
        val want = useWhenOwner(c) && Prefs.inRawSession(c)
        if (!force && applied == want) return
        apply(c, want)
    }

    private fun apply(c: Context, lock: Boolean) {
        try {
            val d = dpm(c)
            val a = admin(c)
            if (Build.VERSION.SDK_INT >= 28) {
                if (lock) d.addUserRestriction(a, UserManager.DISALLOW_CONFIG_DATE_TIME)
                else d.clearUserRestriction(a, UserManager.DISALLOW_CONFIG_DATE_TIME)
            }
            d.setUninstallBlocked(a, c.packageName, lock)
            applied = lock
            if (sp(c).getBoolean("device_owner_state", false) != lock) {
                sp(c).edit().putBoolean("device_owner_state", lock).apply()
                EventLog.add(c, if (lock) "Device Owner: date/time settings and uninstall locked"
                                else "Device Owner: restrictions released")
            }
        } catch (_: Exception) { }
    }

    /** Gives up Device Owner status. Only between sessions. */
    fun release(c: Context): Boolean {
        if (Prefs.inRawSession(c) || !isOwner(c)) return false
        apply(c, false)
        return try {
            @Suppress("DEPRECATION")
            dpm(c).clearDeviceOwnerApp(c.packageName)
            EventLog.add(c, "Device Owner mode released")
            true
        } catch (_: Exception) { false }
    }

    fun statusLine(c: Context): String = when {
        isOwner(c) && useWhenOwner(c) -> "Device Owner: active" + if (Prefs.inRawSession(c)) " (locked now)" else " (locks during sessions)"
        isOwner(c) -> "Device Owner: set up, switched off in Holdfast"
        else -> "Device Owner: not set up (optional)"
    }
}
