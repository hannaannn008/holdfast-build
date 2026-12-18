package com.lockin.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.telecom.TelecomManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class ProfilesActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        title = "Focus profiles"
        render()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 40, 40, 40) }
        val running = Profiles.active(this)
        box.addView(TextView(this).apply {
            text = if (running != null) "Active: ${running.name}" else "Tap a profile to start or edit it."
        })
        for (p in Profiles.all(this)) box.addView(Button(this).apply {
            text = "${p.name} - ${p.minutes} min${if (p.enabled) "" else " (off)"}\n${p.description}"
            setOnClickListener { menu(p) }
        })
        box.addView(Button(this).apply {
            text = "Revision missions (${Missions.openCount(this@ProfilesActivity)} open)"
            setOnClickListener { startActivity(Intent(this@ProfilesActivity, MissionsActivity::class.java)) }
        })
        setContentView(ScrollView(this).apply { fitsSystemWindows = true; addView(box) })
    }

    private fun menu(p: Profile) {
        if (Prefs.inRawSession(this)) {
            Toast.makeText(this, "Profiles are locked during a focus session.", Toast.LENGTH_SHORT).show()
            return
        }
        val items = arrayOf("Start", "Duration", "Extra blocked apps", "Allowed apps", "Policies",
            if (p.enabled) "Disable" else "Enable")
        AlertDialog.Builder(this).setTitle(p.name).setItems(items) { _, i ->
            when (i) {
                0 -> start(p)
                1 -> duration(p)
                2 -> apps("Extra blocked apps", p.restricted) { p.restricted = it; p.allowed = p.allowed - it; save(p) }
                3 -> apps("Allowed apps", p.allowed) { p.allowed = it; p.restricted = p.restricted - it; save(p) }
                4 -> policies(p)
                else -> { p.enabled = !p.enabled; save(p) }
            }
        }.show()
    }

    private fun start(p: Profile) {
        val go = {
            if (Profiles.start(this, p)) {
                if (p.id == "revision") startActivity(Intent(this, MissionsActivity::class.java))
                finish()
            }
        }
        if (p.startPolicy == "confirm") {
            AlertDialog.Builder(this).setTitle("Start ${p.name}?")
                .setMessage("${p.minutes} min. ${Policy.label(Policy.emergency, p.emergencyPolicy)}.")
                .setPositiveButton("Start") { _, _ -> go() }
                .setNegativeButton("Cancel", null).show()
        } else go()
    }

    private fun policies(p: Profile) {
        val labels = arrayOf(
            "Start: ${Policy.label(Policy.start, p.startPolicy)}",
            "When it ends: ${Policy.label(Policy.end, p.endPolicy)}",
            "Ending early: ${Policy.label(Policy.emergency, p.emergencyPolicy)}",
            "Notifications: ${Policy.label(Policy.notif, p.notifPolicy)}",
            "AI apps: ${Policy.label(Policy.ai, p.aiPolicy)}"
        )
        AlertDialog.Builder(this).setTitle("${p.name} policies").setItems(labels) { _, i ->
            when (i) {
                0 -> choose("Start", Policy.start, p.startPolicy) { p.startPolicy = it; save(p) }
                1 -> choose("When it ends", Policy.end, p.endPolicy) { p.endPolicy = it; save(p) }
                2 -> choose("Ending early", Policy.emergency, p.emergencyPolicy) { p.emergencyPolicy = it; save(p) }
                3 -> choose("Notifications", Policy.notif, p.notifPolicy) { p.notifPolicy = it; save(p) }
                else -> choose("AI apps", Policy.ai, p.aiPolicy) { p.aiPolicy = it; save(p) }
            }
        }.setNegativeButton("Close", null).show()
    }

    private fun choose(title: String, list: List<Pair<String, String>>, current: String, done: (String) -> Unit) {
        AlertDialog.Builder(this).setTitle(title)
            .setSingleChoiceItems(list.map { it.second }.toTypedArray(), list.indexOfFirst { it.first == current }.coerceAtLeast(0)) { d, i ->
                done(list[i].first)
                d.dismiss()
            }.show()
    }

    private fun save(p: Profile) { Profiles.save(this, p); render() }

    private fun duration(p: Profile) {
        val values = intArrayOf(15, 25, 45, 50, 60, 90, 120, 180, 240)
        AlertDialog.Builder(this).setTitle("Duration")
            .setItems(values.map { "$it min" }.toTypedArray()) { _, i -> p.minutes = values[i]; save(p) }.show()
    }

    private fun apps(title: String, selected: Set<String>, done: (Set<String>) -> Unit) {
        val dialer = (getSystemService(TELECOM_SERVICE) as TelecomManager).defaultDialerPackage
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val list = packageManager.queryIntentActivities(query, 0)
            .map { it.activityInfo.packageName to it.loadLabel(packageManager).toString() }
            .distinctBy { it.first }
            .filter { it.first != packageName && it.first != dialer && it.first != "com.android.settings" }
            .sortedBy { it.second.lowercase() }
        val checked = BooleanArray(list.size) { list[it].first in selected }
        AlertDialog.Builder(this).setTitle(title)
            .setMultiChoiceItems(list.map { it.second }.toTypedArray(), checked) { _, i, on -> checked[i] = on }
            .setPositiveButton("Save") { _, _ -> done(list.filterIndexed { i, _ -> checked[i] }.map { it.first }.toSet()) }
            .setNegativeButton("Cancel", null).show()
    }
}
