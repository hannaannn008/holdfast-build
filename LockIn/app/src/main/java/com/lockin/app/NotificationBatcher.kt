package com.lockin.app

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Holds notifications intercepted from blocked apps during active study sessions
 * and delivers them all at once when the session ends and break time begins.
 */
object NotificationBatcher {
    private const val PREF = "lockin_notif_batch"
    private const val KEY_HELD = "held_json"
    private const val KEY_DELIVERED = "delivered_json"
    private const val KEY_WAS_IN_SESSION = "was_in_session"
    private const val MAX_ITEMS = 80
    const val BATCH_NOTIF_ID = 40

    data class HeldNotif(
        val pkg: String,
        val appName: String,
        val title: String,
        val text: String,
        val timeMs: Long
    )

    private fun sp(c: Context) = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    @Synchronized
    fun hold(c: Context, pkg: String, appName: String, title: String, text: String, timeMs: Long) {
        val list = heldList(c).toMutableList()
        // Avoid storing exact back-to-back duplicate updates from the same app within 3 seconds
        val dup = list.firstOrNull {
            it.pkg == pkg && it.title == title && it.text == text && kotlin.math.abs(timeMs - it.timeMs) < 3000L
        }
        if (dup != null) return

        list.add(0, HeldNotif(pkg, appName, title, text, timeMs))
        val trimmed = if (list.size > MAX_ITEMS) list.subList(0, MAX_ITEMS) else list
        sp(c).edit().putString(KEY_HELD, encode(trimmed)).apply()
    }

    @Synchronized
    fun heldList(c: Context): List<HeldNotif> = decode(sp(c).getString(KEY_HELD, "") ?: "")

    @Synchronized
    fun heldCount(c: Context): Int = heldList(c).size

    @Synchronized
    fun deliveredList(c: Context): List<HeldNotif> = decode(sp(c).getString(KEY_DELIVERED, "") ?: "")

    @Synchronized
    fun removeDeliveredItem(c: Context, target: HeldNotif) {
        val list = deliveredList(c).toMutableList()
        val idx = list.indexOfFirst {
            it.pkg == target.pkg && it.timeMs == target.timeMs && it.title == target.title && it.text == target.text
        }
        if (idx >= 0) {
            list.removeAt(idx)
            sp(c).edit().putString(KEY_DELIVERED, encode(list)).apply()
        }
    }

    @Synchronized
    fun clearDelivered(c: Context) {
        sp(c).edit().remove(KEY_DELIVERED).apply()
    }

    /**
     * Tracks session state transitions and delivers all held notifications
     * the instant an active study session (scheduled or instant) ends.
     */
    @Synchronized
    fun tickTransition(c: Context) {
        val nowInSession = Prefs.inSession(c)
        val wasInSession = sp(c).getBoolean(KEY_WAS_IN_SESSION, false)
        if (wasInSession != nowInSession) {
            sp(c).edit().putBoolean(KEY_WAS_IN_SESSION, nowInSession).apply()
        }
        if (wasInSession && !nowInSession) {
            deliverBatch(c)
        }
    }

    @Synchronized
    fun deliverBatch(c: Context) {
        val held = heldList(c)
        if (held.isEmpty()) return

        // Move held items into the delivered digest and clear the pending queue
        val existingDelivered = deliveredList(c)
        val combined = (held + existingDelivered).take(MAX_ITEMS).sortedBy { it.appName } // grouped by app
        sp(c).edit()
            .putString(KEY_DELIVERED, encode(combined))
            .remove(KEY_HELD)
            .apply()

        EventLog.add(c, "Delivered ${held.size} batched notification(s) at break")

        Notifier.channels(c)
        val openDigest = PendingIntent.getActivity(
            c, 4040,
            Intent(c, MainActivity::class.java).apply {
                putExtra("open_digest", true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val count = held.size
        val distinctApps = held.map { it.appName }.distinct()
        val summaryLine = if (distinctApps.size <= 3) {
            "From " + distinctApps.joinToString(", ")
        } else {
            "From ${distinctApps.take(3).joinToString(", ")} +${distinctApps.size - 3} more"
        }

        val inbox = Notification.InboxStyle()
            .setBigContentTitle("$count held notification${if (count == 1) "" else "s"} from study session")
            .setSummaryText("Tap to view all in Holdfast")

        val tf = SimpleDateFormat("h:mm a", Locale.getDefault())
        for (item in held.take(7)) {
            val content = when {
                item.title.isNotEmpty() && item.text.isNotEmpty() -> "${item.title}: ${item.text}"
                item.title.isNotEmpty() -> item.title
                item.text.isNotEmpty() -> item.text
                else -> "New notification"
            }
            inbox.addLine("${item.appName} (${tf.format(Date(item.timeMs))}) — $content")
        }
        if (count > 7) {
            inbox.addLine("+ ${count - 7} more — tap to view all")
        }

        val n = Notification.Builder(c, Notifier.CH_SESSION)
            .setSmallIcon(R.drawable.ic_notif_lock)
            .setColor(Prefs.accentColor(c))
            .setContentTitle("Break Time — $count held notification${if (count == 1) "" else "s"}")
            .setContentText(summaryLine)
            .setStyle(inbox)
            .setContentIntent(openDigest)
            .setAutoCancel(true)
            .build()

        (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(BATCH_NOTIF_ID, n)
    }

    private fun encode(list: List<HeldNotif>): String {
        val arr = JSONArray()
        for (n in list) {
            arr.put(
                JSONObject()
                    .put("pkg", n.pkg)
                    .put("app", n.appName)
                    .put("title", n.title)
                    .put("text", n.text)
                    .put("ts", n.timeMs)
            )
        }
        return arr.toString()
    }

    private fun decode(raw: String): List<HeldNotif> {
        if (raw.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<HeldNotif>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    HeldNotif(
                        pkg = o.optString("pkg", ""),
                        appName = o.optString("app", "App"),
                        title = o.optString("title", ""),
                        text = o.optString("text", ""),
                        timeMs = o.optLong("ts", 0L)
                    )
                )
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }
}
