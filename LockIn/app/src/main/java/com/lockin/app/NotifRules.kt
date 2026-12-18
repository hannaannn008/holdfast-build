package com.lockin.app

import android.app.Activity
import android.app.AlertDialog
import android.app.Notification
import android.content.Context
import android.os.Bundle
import android.provider.Telephony
import android.service.notification.StatusBarNotification
import android.telecom.TelecomManager
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject

/** Decides which notifications are never held. */
object NotifRules {
    private val defaults = listOf("أمي 🤍", "اَبِي 🤍", "Jaffar mamen")
    private val whatsapp = setOf("com.whatsapp", "com.whatsapp.w4b")
    val categories = listOf(
        Notification.CATEGORY_REMINDER to "Reminders",
        Notification.CATEGORY_EVENT to "Calendar events",
        Notification.CATEGORY_NAVIGATION to "Navigation"
    )
    private fun sp(c: Context) = c.getSharedPreferences("focus", Context.MODE_PRIVATE)

    fun contacts(c: Context): List<String> {
        val raw = sp(c).getString("notif_contacts", null) ?: return defaults
        val a = JSONArray(raw)
        return (0 until a.length()).map { a.getString(it) }
    }

    fun setContacts(c: Context, list: List<String>) {
        sp(c).edit().putString("notif_contacts", JSONArray(list).toString()).apply()
    }

    fun allowed(c: Context): Set<String> = sp(c).getStringSet("notif_categories", emptySet()) ?: emptySet()
    fun setAllowed(c: Context, set: Set<String>) { sp(c).edit().putStringSet("notif_categories", set).apply() }

    /** Ignores emoji, Arabic vowel marks, spacing, case and a "(2 messages)" suffix. */
    private fun clean(name: String) = name.replace(Regex("\\s*\\([^()]*\\)\\s*$"), "")
        .filter { it.isLetterOrDigit() }.lowercase()

    fun isWhatsApp(pkg: String?) = pkg in whatsapp

    /** True when a WhatsApp notification's title or conversation matches a priority contact. */
    fun fromContact(c: Context, sbn: StatusBarNotification): Boolean {
        val n = sbn.notification ?: return false
        val names = contacts(c).map { clean(it) }.filter { it.isNotEmpty() }.toSet()
        return listOf(Notification.EXTRA_CONVERSATION_TITLE, Notification.EXTRA_TITLE)
            .mapNotNull { n.extras.getCharSequence(it)?.toString() }
            .any { clean(it) in names }
    }

    // --- WhatsApp calls while WhatsApp is blocked: all | contacts | none ---

    fun callMode(c: Context): String = sp(c).getString("wa_calls", "all") ?: "all"
    fun setCallMode(c: Context, mode: String) { sp(c).edit().putString("wa_calls", mode).apply() }
    val callModes = listOf("all" to "Every caller", "contacts" to "Priority contacts only", "none" to "Never")

    /**
     * True when the WhatsApp call screen may stay open although WhatsApp is blocked: while a call
     * is ringing, or while the call screen itself is showing (needs Accessibility to see the screen).
     * Chat screens stay blocked.
     */
    fun callAllowed(c: Context, pkg: String, cls: String?): Boolean {
        if (pkg !in whatsapp) return false
        val mode = callMode(c)
        if (mode == "none") return false
        val contactsOnly = mode == "contacts"
        if (FocusNotificationListener.ringing(contactsOnly)) return true
        val callScreen = cls != null && cls.contains("voipcalling", ignoreCase = true)
        return callScreen && FocusNotificationListener.anyCall(contactsOnly)
    }

    fun exempt(c: Context, sbn: StatusBarNotification): Boolean {
        val n = sbn.notification ?: return false
        // Emergency communication is never held.
        if (n.category == Notification.CATEGORY_CALL || n.category == Notification.CATEGORY_ALARM) return true
        val dialer = (c.getSystemService(Context.TELECOM_SERVICE) as TelecomManager).defaultDialerPackage
        if (sbn.packageName == dialer || sbn.packageName == Telephony.Sms.getDefaultSmsPackage(c)) return true
        if (n.category in allowed(c)) return true
        if (sbn.packageName !in whatsapp) return false
        return fromContact(c, sbn)
    }

    fun toJson(c: Context): JSONObject =
        JSONObject().put("contacts", JSONArray(contacts(c))).put("categories", JSONArray(allowed(c)))
            .put("whatsappCalls", callMode(c))

    fun restore(c: Context, o: JSONObject) {
        if (Prefs.inRawSession(c)) return
        o.optJSONArray("contacts")?.let { a -> setContacts(c, (0 until a.length()).map { a.getString(it) }) }
        o.optString("whatsappCalls", "").takeIf { m -> callModes.any { it.first == m } }?.let { setCallMode(c, it) }
        o.optJSONArray("categories")?.let { a -> setAllowed(c, (0 until a.length()).map { a.getString(it) }.toSet()) }
    }
}

class NotifRulesActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        title = "Notification exceptions"
        render()
    }

    private fun locked(): Boolean {
        if (!Prefs.inRawSession(this)) return false
        Toast.makeText(this, "Locked during a focus session.", Toast.LENGTH_SHORT).show()
        return true
    }

    private fun render() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 40, 40, 40) }
        fun label(v: String) = box.addView(TextView(this).apply { text = v; setPadding(0, 24, 0, 12) })
        label("WhatsApp contacts that are never held. Tap one to remove it.")
        for (name in NotifRules.contacts(this)) box.addView(Button(this).apply {
            text = name
            isAllCaps = false
            setOnClickListener { if (!locked()) confirm("Remove $name?") {
                NotifRules.setContacts(context, NotifRules.contacts(context) - name)
            } }
        })
        val input = EditText(this).apply { hint = "Name exactly as shown in WhatsApp" }
        box.addView(input)
        box.addView(Button(this).apply {
            text = "Add contact"
            setOnClickListener {
                val name = input.text.toString().trim()
                if (name.isNotEmpty() && !locked()) {
                    NotifRules.setContacts(context, (NotifRules.contacts(context) + name).distinct())
                    render()
                }
            }
        })
        label("Calls, alarms, your phone app and SMS app always come through. Also allow:")
        for ((key, name) in NotifRules.categories) box.addView(CheckBox(this).apply {
            text = name
            isChecked = key in NotifRules.allowed(context)
            setOnClickListener {
                if (locked()) isChecked = !isChecked
                else NotifRules.setAllowed(context, if (isChecked) NotifRules.allowed(context) + key else NotifRules.allowed(context) - key)
            }
        })
        label("If WhatsApp is blocked, its call screen may stay open for:")
        box.addView(Button(this).apply {
            val mode = NotifRules.callMode(context)
            text = NotifRules.callModes.first { it.first == mode }.second
            setOnClickListener {
                if (locked()) return@setOnClickListener
                val i = (NotifRules.callModes.indexOfFirst { it.first == mode } + 1) % NotifRules.callModes.size
                NotifRules.setCallMode(context, NotifRules.callModes[i].first)
                render()
            }
        })
        box.addView(TextView(this).apply {
            text = "Only the call screen is allowed, never chats. It works best with Accessibility on."
            setPadding(0, 8, 0, 16)
        })
        box.addView(Button(this).apply {
            text = "Clear notification history"
            setOnClickListener { confirm("Clear delivered history?") { NotificationBatcher.clearDelivered(context) } }
        })
        setContentView(ScrollView(this).apply { fitsSystemWindows = true; addView(box) })
    }

    private fun confirm(message: String, action: () -> Unit) {
        AlertDialog.Builder(this).setMessage(message)
            .setPositiveButton("Yes") { _, _ -> action(); render() }
            .setNegativeButton("Cancel", null).show()
    }
}
