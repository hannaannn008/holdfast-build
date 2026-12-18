package com.lockin.app

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Plain statement of what Holdfast can and cannot do. */
object Limitations {
    val items = listOf(
        "Clock" to "Holdfast keeps its own trusted time, so moving the clock or time zone does not shorten a session. " +
            "A change made while the phone is off, before Holdfast first ran, cannot be detected. " +
            "To recover, turn on automatic date and time while online.",
        "Accessibility" to "Strong blocking needs the Accessibility service. If the system, a battery saver or the " +
            "phone maker stops it, the backup monitor takes over. It is slower, needs Usage access and can also be stopped. " +
            "A watchdog checks every 15 minutes and warns you if nothing is able to block.",
        "Settings guard" to "During sessions Holdfast watches the Settings screens for Force stop and Uninstall by reading " +
            "their text. This can miss other languages or unusual phone layouts. Outside a session you can still stop or " +
            "uninstall it. Safe mode, a factory reset and ADB are not covered.",
        "What is blocked" to "Only the apps you chose, the profile's extra apps and, if a profile says so, every app in your AI app list. " +
            "The same site opened in a browser, a second user or a work profile is not blocked.",
        "Notifications" to "Held notifications are removed from the shade and shown in the digest at break time. " +
            "An app may flash a notification for a moment before it is held.",
        "WhatsApp calls" to "The call screen is allowed while a call rings or the call screen shows, never the chats. " +
            "This relies on WhatsApp's notification type and screen names, which WhatsApp can change. " +
            "Without Accessibility only ringing calls are recognised.",
        "Statistics" to "App minutes need Usage access and are saved every five minutes. A study window counts as missed " +
            "when under half of it was protected. Windows that ended before tracking began are not counted. " +
            "All insights are simple rules that run on the device. They do not measure learning.",
        "AI Focus Control" to "Off until you switch it on. It counts time in AI apps from the app on screen, checked every 2 seconds, " +
            "so it needs the Accessibility service (or the backup monitor with Usage access). Time while the screen is off is not counted. " +
            "It only knows the AI apps in your list, not AI used inside a browser or inside other apps. " +
            "You can write anything as an objective: Holdfast does not check it. Loosening limits is locked during focus sessions, cooldowns and once the budget is used.",
        "Distraction records" to "Holdfast keeps the latest 1000 blocked attempts. What happened afterwards is only known when you used " +
            "a button on the block screen or it redirected you automatically; leaving some other way shows as no response. " +
            "A burst means attempts less than 10 minutes apart.",
        "Plans" to "A plan is only a suggestion until you confirm it. Future days assume the School Day timetable on " +
            "weekdays and the Holiday timetable at weekends.",
        "Backup" to "A backup is a .json file you save yourself. Android cloud backup is off. Restoring merges statistics " +
            "by keeping the larger value of each counter.",
        "Device Owner" to "Optional and not tested on a device. It can lock date and time settings and uninstalling during " +
            "sessions. Setting it up needs an ADB command on a phone with no accounts added."
    )
}

class LimitationsActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        title = "Limitations"
        render()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 40, 40, 40) }
        fun head(v: String) = box.addView(TextView(this).apply { text = v; textSize = 18f; setPadding(0, 28, 0, 6) })
        fun body(v: String) = box.addView(TextView(this).apply { text = v; textSize = 15f })
        body("Holdfast is a strong helper, not an unbreakable lock. These are its known limits.")
        for ((k, v) in Limitations.items) { head(k); body(v) }

        head("Device Owner mode")
        body(DeviceOwner.statusLine(this))
        if (DeviceOwner.isOwner(this)) {
            box.addView(Button(this).apply {
                text = if (DeviceOwner.useWhenOwner(context)) "Switch off locking" else "Switch on locking"
                setOnClickListener {
                    if (Prefs.inRawSession(context)) Toast.makeText(context, "Locked during a focus session.", Toast.LENGTH_SHORT).show()
                    else { DeviceOwner.setUseWhenOwner(context, !DeviceOwner.useWhenOwner(context)); render() }
                }
            })
            box.addView(Button(this).apply {
                text = "Release Device Owner"
                setOnClickListener {
                    if (Prefs.inRawSession(context)) {
                        Toast.makeText(context, "Locked during a focus session.", Toast.LENGTH_SHORT).show()
                        return@setOnClickListener
                    }
                    AlertDialog.Builder(context).setMessage("Give up Device Owner mode?")
                        .setPositiveButton("Release") { _, _ -> DeviceOwner.release(context); render() }
                        .setNegativeButton("Cancel", null).show()
                }
            })
        } else {
            body("To set it up, remove all accounts from the phone, connect it to a computer with USB debugging on, and run:")
            box.addView(TextView(this).apply {
                text = DeviceOwner.command(context)
                textSize = 13f
                setTextIsSelectable(true)
                setPadding(0, 12, 0, 12)
            })
        }
        setContentView(ScrollView(this).apply { fitsSystemWindows = true; addView(box) })
    }
}
