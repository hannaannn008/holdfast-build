package com.lockin.app

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import java.util.concurrent.ConcurrentHashMap

/**
 * Intercepts and holds notifications from blocked apps during active study sessions,
 * dismissing them silently so they do not distract, then delivers them all together
 * when the study session ends and break time begins.
 */
class FocusNotificationListener : NotificationListenerService() {
    companion object {
        @Volatile var connected = false

        private class Call(val contact: Boolean, val ongoing: Boolean, val at: Long)
        private val calls = ConcurrentHashMap<String, Call>()

        /** A WhatsApp call is ringing (posted, not yet answered, within 90 s). */
        fun ringing(contactsOnly: Boolean): Boolean {
            val now = SystemClock.elapsedRealtime()
            return calls.values.any { !it.ongoing && now - it.at < 90_000L && (!contactsOnly || it.contact) }
        }

        /** Any WhatsApp call notification is active. */
        fun anyCall(contactsOnly: Boolean): Boolean = calls.values.any { !contactsOnly || it.contact }
    }

    private fun trackCall(sbn: StatusBarNotification) {
        if (!NotifRules.isWhatsApp(sbn.packageName)) return
        if (sbn.notification?.category != Notification.CATEGORY_CALL) return
        calls[sbn.key] = Call(NotifRules.fromContact(this, sbn), sbn.isOngoing, SystemClock.elapsedRealtime())
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn != null) calls.remove(sbn.key)
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        connected = true
        try { activeNotifications?.forEach { trackCall(it) } } catch (_: Exception) { }
        if (Prefs.inSession(this) && Prefs.notifBatchingEnabled(this)) {
            try {
                val blocked = Prefs.blocked(this)
                activeNotifications?.forEach { sbn ->
                    if (shouldIntercept(sbn, blocked)) {
                        intercept(sbn)
                    }
                }
            } catch (_: Exception) { }
        }
    }

    override fun onListenerDisconnected() {
        connected = false
        calls.clear()
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        trackCall(sbn)
        if (!Prefs.notifBatchingEnabled(this)) return
        if (!Prefs.inSession(this)) return
        val blocked = Prefs.blocked(this)
        if (shouldIntercept(sbn, blocked)) {
            intercept(sbn)
        }
    }

    private fun shouldIntercept(sbn: StatusBarNotification, blocked: Set<String>): Boolean {
        val pkg = sbn.packageName ?: return false
        if (pkg == packageName) return false
        when (Profiles.notifPolicy(this)) {
            "none" -> return false
            "all" -> if (pkg == "android" || pkg == "com.android.systemui" || pkg in Prefs.safePkgs(this)) return false
            else -> if (pkg !in blocked && pkg !in (Profiles.active(this)?.restricted ?: emptySet())) return false
        }
        if (sbn.isOngoing) return false
        if (NotifRules.exempt(this, sbn)) return false
        val flags = sbn.notification?.flags ?: 0
        if ((flags and Notification.FLAG_GROUP_SUMMARY) != 0) return false
        if ((flags and Notification.FLAG_FOREGROUND_SERVICE) != 0) return false
        return true
    }

    private fun intercept(sbn: StatusBarNotification) {
        try {
            val pkg = sbn.packageName ?: return
            val extras = sbn.notification?.extras
            val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim() ?: ""
            val bigText = extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim() ?: ""
            val normalText = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim() ?: ""
            val body = if (bigText.isNotEmpty()) bigText else normalText

            val appName = try {
                val ai = packageManager.getApplicationInfo(pkg, 0)
                packageManager.getApplicationLabel(ai).toString()
            } catch (_: Exception) {
                pkg
            }

            NotificationBatcher.hold(
                this,
                pkg = pkg,
                appName = appName,
                title = title,
                text = body,
                timeMs = if (sbn.postTime > 0L) sbn.postTime else System.currentTimeMillis()
            )
            cancelNotification(sbn.key)
        } catch (_: Exception) { }
    }
}
