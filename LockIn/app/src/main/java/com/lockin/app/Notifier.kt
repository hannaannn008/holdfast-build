package com.lockin.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager

object Notifier {
    const val ASK_ID = 10
    const val BREAK_ID = 24
    const val DISTRACT_ID = 25

    const val CH_ASK = "ask_v2"
    const val CH_SESSION = "session_v2"
    const val CH_NUDGE = "nudge_v2"
    const val CH_GUARD = "guard"

    fun channels(c: Context) {
        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val audioAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        nm.createNotificationChannel(
            NotificationChannel(CH_ASK, "Daily morning schedule check", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Morning prompt with School Day and Holiday buttons."
                setSound(soundUri, audioAttrs)
                enableVibration(true)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_SESSION, "Study & break alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Alerts when a study window starts or break time begins."
                setSound(soundUri, audioAttrs)
                enableVibration(true)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_NUDGE, "Study discipline alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Distraction alerts and study check-ins."
                setSound(soundUri, audioAttrs)
                enableVibration(true)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_GUARD, "Backup monitor (Accessibility off)", NotificationManager.IMPORTANCE_MIN).apply {
                setShowBadge(false)
                description = "Used only when Accessibility service is disabled."
            }
        )
        // Clean up legacy silent/old channels
        for (old in listOf("control", "ask", "session", "nudge")) {
            try { nm.deleteNotificationChannel(old) } catch (_: Exception) { }
        }
    }

    private fun openAppIntent(c: Context, reqCode: Int): PendingIntent =
        PendingIntent.getActivity(
            c, reqCode, Intent(c, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun answer(c: Context, holiday: Boolean): PendingIntent {
        val i = Intent(c, AnswerReceiver::class.java).putExtra("holiday", holiday)
        return PendingIntent.getBroadcast(
            c, if (holiday) 11 else 12, i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /** Daily morning prompt with School Day & Holiday action buttons directly on the notification. */
    fun askToday(c: Context) {
        if (Prefs.isVacationActive(c) || Prefs.isAnswered(c)) return
        channels(c)
        val body = "Tap School Day or Holiday below to apply today's study timetable."
        val schoolAction = Notification.Action.Builder(null, "School Day", answer(c, false)).build()
        val holidayAction = Notification.Action.Builder(null, "Holiday", answer(c, true)).build()
        val n = Notification.Builder(c, CH_ASK)
            .setSmallIcon(R.drawable.ic_notif_lock)
            .setColor(Prefs.accentColor(c))
            .setContentTitle("Good morning — School day or Holiday?")
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setContentIntent(openAppIntent(c, 13))
            .setAutoCancel(true)
            .addAction(schoolAction)
            .addAction(holidayAction)
            .build()
        (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(ASK_ID, n)
    }

    fun notifyBreakStarted(c: Context) {
        if (Prefs.isVacationActive(c)) return
        channels(c)
        val nx = Schedule.next(c, Prefs.isHoliday(c))
        val body = if (nx != null) {
            "Study window complete. Take a proper break — next session starts at ${Schedule.fmt(nx.first)}."
        } else {
            "Study window complete. All scheduled sessions for today are done."
        }
        val n = Notification.Builder(c, CH_SESSION)
            .setSmallIcon(R.drawable.ic_notif_lock)
            .setColor(Prefs.accentColor(c))
            .setContentTitle("Break Time")
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setContentIntent(openAppIntent(c, 14))
            .setAutoCancel(true)
            .setTimeoutAfter(900000L)
            .build()
        (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(BREAK_ID, n)
    }

    fun notifyDistracted(c: Context) {
        channels(c)
        val n = Notification.Builder(c, CH_NUDGE)
            .setSmallIcon(R.drawable.ic_notif_lock)
            .setColor(Prefs.accentColor(c))
            .setContentTitle("Holdfast")
            .setContentText("Go study, you distracted!")
            .setContentIntent(openAppIntent(c, 15))
            .setAutoCancel(true)
            .setTimeoutAfter(300000L)
            .build()
        (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(DISTRACT_ID, n)
    }

    const val PROFILE_END_ID = 26

    /** End-of-profile notification, optionally with a +15 min button. */
    fun profileEnded(c: Context, name: String, offerExtend: Boolean) {
        channels(c)
        val body = "$name is finished. Take a short break."
        val b = Notification.Builder(c, CH_SESSION)
            .setSmallIcon(R.drawable.ic_notif_lock)
            .setColor(Prefs.accentColor(c))
            .setContentTitle("Focus session finished")
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setContentIntent(openAppIntent(c, 16))
            .setAutoCancel(true)
            .setTimeoutAfter(900000L)
        if (offerExtend) {
            val pi = PendingIntent.getBroadcast(
                c, 17, Intent(c, ProfileReceiver::class.java).putExtra("extend", 15),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            b.addAction(Notification.Action.Builder(null, "+15 min", pi).build())
        }
        (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(PROFILE_END_ID, b.build())
    }
}
