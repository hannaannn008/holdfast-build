package com.lockin.app

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.AlertDialog
import android.app.AppOpsManager
import android.app.DatePickerDialog
import android.app.Dialog
import android.app.NotificationManager
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.animation.DecelerateInterpolator
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {
    companion object {
        private const val REQ_EXPORT_BACKUP = 9001
        private const val REQ_RESTORE_BACKUP = 9002
    }

    private enum class Page { HOME, TIMETABLE, APPS, DISCIPLINE, VACATION, LOG, DIGEST, SETTINGS, CHANGELOG }
    private enum class AppFilter { ALL, BLOCKED, UNBLOCKED }

    private var currentPage = Page.HOME
    private var savedHomeScrollY = 0
    private var hueTickCounter = 0

    private lateinit var outerFrame: FrameLayout
    private lateinit var pageHost: FrameLayout
    private lateinit var sections: Sections
    private val pageViews = HashMap<Page, ScrollView>()

    // Home widgets
    private lateinit var settingsIconBtn: ImageButton
    private lateinit var statusBadge: TextView
    private lateinit var statusDetail: TextView
    private lateinit var protectionText: TextView
    private lateinit var bypassBtn: Button
    private lateinit var relockBtn: Button
    private lateinit var startInstantBtn: Button
    private lateinit var cancelInstantBtn: Button
    private lateinit var dayText: TextView
    private lateinit var btnHoliday: Button
    private lateinit var btnSchool: Button
    private lateinit var homeStatsText: TextView
    private lateinit var navDigestBtn: Button
    private lateinit var homeLogPreview: TextView
    private val homeCards = ArrayList<View>()

    // Timetable page widgets
    private lateinit var tabSchoolBtn: Button
    private lateinit var tabHolidayBtn: Button
    private lateinit var timetableLockNote: TextView
    private lateinit var timetableList: LinearLayout
    private lateinit var addSlotBtn: Button
    private var editingHolidaySchedule = false
    private var lastScheduleEditable: Boolean? = null

    // Apps page widgets
    private lateinit var appSearchEdit: EditText
    private lateinit var filterAllBtn: Button
    private lateinit var filterBlockedBtn: Button
    private lateinit var filterUnblockedBtn: Button
    private lateinit var appsLockNote: TextView
    private lateinit var appsListContainer: LinearLayout
    private var currentAppFilter = AppFilter.ALL
    private var allInstalledApps: List<Pair<String, String>> = emptyList()
    private val boxes = ArrayList<CheckBox>()

    // Discipline page widgets
    private lateinit var discStateText: TextView
    private lateinit var discLockNote: TextView
    private lateinit var btnDesk: Button
    private lateinit var btnElse: Button
    private lateinit var btnNot: Button
    private lateinit var btnBreak: Button
    private lateinit var missionEdit: EditText
    private lateinit var saveMissionBtn: Button

    // Vacation page widgets
    private lateinit var vacationStatusText: TextView
    private lateinit var vacationLockNote: TextView
    private lateinit var btnSetVacation: Button
    private lateinit var btnClearVacation: Button

    // Event Log & Digest widgets
    private lateinit var fullLogContainer: LinearLayout
    private lateinit var digestStatusText: TextView
    private lateinit var digestListContainer: LinearLayout

    // Settings widgets
    private lateinit var themeSettingBtn: Button
    private lateinit var fontSettingBtn: Button
    private lateinit var autoRedirectBtn: Button
    private lateinit var defaultStudyAppBtn: Button
    private lateinit var batchNotifBtn: Button
    private lateinit var exportBackupBtn: Button
    private lateinit var restoreBackupBtn: Button
    private val perms = ArrayList<Triple<Button, String, () -> Boolean>>()

    private val h = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            refresh()
            if (Prefs.hueShiftEnabled(this@MainActivity)) {
                hueTickCounter++
                if (hueTickCounter % 5 == 0) {
                    applyAccentColorsSilently()
                }
            }
            h.postDelayed(this, 1000)
        }
    }

    private fun dp(v: Int) = UiTheme.dp(this, v)

    private fun usageOk(): Boolean {
        val a = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        return a.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName) == AppOpsManager.MODE_ALLOWED
    }
    private fun overlayOk() = Settings.canDrawOverlays(this)
    private fun notifOk() = (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).areNotificationsEnabled()
    private fun batteryOk() = (getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(packageName)
    private fun alarmOk() = Build.VERSION.SDK_INT < 31 || (getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()
    private fun accessOk(): Boolean {
        val v = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return v.contains("$packageName/")
    }
    private fun notifListenerOk(): Boolean {
        val v = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: return false
        return v.contains("$packageName/")
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Notifier.channels(this)
        window.statusBarColor = UiTheme.BG
        window.navigationBarColor = UiTheme.BG

        loadInstalledApps()

        outerFrame = FrameLayout(this).apply { setBackgroundColor(UiTheme.BG) }
        pageHost = FrameLayout(this)
        sections = Sections(this) { showPage(Page.valueOf(it), animate = true) }
        val body = FrameLayout(this).apply { addView(pageHost); addView(sections.panel) }
        outerFrame.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            addView(body, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(sections.bar, LinearLayout.LayoutParams(-1, -2))
        })

        buildHomePage()
        buildTimetablePage()
        buildAppsPage()
        buildDisciplinePage()
        buildVacationPage()
        buildLogPage()
        buildDigestPage()
        buildSettingsPage()
        buildChangelogPage()

        val startPage = if (intent.getBooleanExtra("open_digest", false)) Page.DIGEST else Page.HOME
        showPage(startPage, animate = false)
        if (startPage == Page.HOME) sections.show(0)
        setContentView(outerFrame)

        Alarms.scheduleQuestion(this)
        Alarms.scheduleWatchdog(this)
        if (!Prefs.isAnswered(this) && !Prefs.isVacationActive(this) && Schedule.minutesNow() >= 285 && notifOk()) {
            val sp = getSharedPreferences("focus", Context.MODE_PRIVATE)
            if (sp.getInt("asked_ymd", 0) != Prefs.todayYmd()) {
                sp.edit().putInt("asked_ymd", Prefs.todayYmd()).apply()
                Notifier.askToday(this)
            }
        }
        LockInTileService.requestUpdate(this)
        if (Build.VERSION.SDK_INT >= 33 && !notifOk()) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }

        if (b == null) {
            for (c in homeCards) {
                c.alpha = 0f
                c.translationY = dp(14).toFloat()
            }
            val splash = LockSplashOverlay(this) {
                outerFrame.removeViewAt(outerFrame.childCount - 1)
                animateHomeIn()
            }
            outerFrame.addView(
                splash,
                FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
            )
            splash.play()
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent?.getBooleanExtra("open_digest", false) == true) {
            showPage(Page.DIGEST, animate = true)
        }
    }

    // --- Page Container & Scroll-Preserving Navigation ---

    private fun makePageRoot(page: Page): LinearLayout {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(36))
            layoutTransition = UiTheme.smoothLayoutTransition()
        }
        val sv = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_ALWAYS
            visibility = View.GONE
            addView(content)
        }
        pageViews[page] = sv
        pageHost.addView(sv, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        return content
    }

    private fun addSubPageHeader(container: LinearLayout, titleText: String, backTarget: Page = Page.HOME) {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(18))
        }
        val backBtn = UiTheme.iconButton(this, R.drawable.ic_back_arrow, "Back") {
            showPage(backTarget, animate = true)
        }
        val title = TextView(this).apply {
            text = titleText
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 23f)
            setTextColor(UiTheme.TEXT_PRIMARY)
            tag = "bold"
            typeface = UiTheme.typeface(this@MainActivity, true)
            setPadding(dp(14), 0, 0, 0)
        }
        bar.addView(backBtn)
        bar.addView(title)
        container.addView(bar)
    }

    private fun showPage(target: Page, animate: Boolean = true) {
        sections.hide()
        val prev = currentPage
        // Preserve Home scroll position before navigating away
        if (prev == Page.HOME && target != Page.HOME) {
            savedHomeScrollY = pageViews[Page.HOME]?.scrollY ?: savedHomeScrollY
        }
        currentPage = target

        if (target == Page.APPS) renderFilteredApps()
        if (target == Page.TIMETABLE) rebuildTimetableList()
        if (target == Page.LOG) renderFullLog()
        if (target == Page.DIGEST) renderDigest()
        refresh()

        for ((p, sv) in pageViews) {
            if (p == target) {
                sv.visibility = View.VISIBLE
                if (target == Page.HOME) {
                    val y = savedHomeScrollY
                    sv.post { sv.scrollTo(0, y) }
                } else {
                    sv.scrollTo(0, 0)
                }
                if (animate && prev != target) {
                    val slideFrom = if (target == Page.HOME || (prev == Page.CHANGELOG && target == Page.SETTINGS)) {
                        -dp(18).toFloat()
                    } else {
                        dp(18).toFloat()
                    }
                    sv.alpha = 0f
                    sv.translationX = slideFrom
                    sv.animate()
                        .alpha(1f)
                        .translationX(0f)
                        .setDuration(200L)
                        .setInterpolator(DecelerateInterpolator())
                        .start()
                } else {
                    sv.alpha = 1f
                    sv.translationX = 0f
                }
            } else {
                sv.visibility = View.GONE
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (sections.panel.visibility == View.VISIBLE) {
            if (sections.tab != 0) sections.show(0) else super.onBackPressed()
            return
        }
        when (currentPage) {
            Page.CHANGELOG -> showPage(Page.SETTINGS, animate = true)
            Page.HOME -> sections.show(0)
            else -> showPage(Page.HOME, animate = true)
        }
    }

    // --- Page 1: Clean Main Home Screen ---

    private fun buildHomePage() {
        val root = makePageRoot(Page.HOME)

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), 0, dp(4), dp(18))
        }
        val titleStack = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val title = TextView(this).apply {
            text = "Holdfast"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f)
            setTextColor(UiTheme.TEXT_PRIMARY)
            tag = "bold"
            typeface = UiTheme.typeface(this@MainActivity, true)
            letterSpacing = 0.02f
        }
        val subtitle = UiTheme.bodyText(this, "Minimal study focus guard", secondary = true, sizeSp = 13.5f)
        titleStack.addView(title)
        titleStack.addView(subtitle)

        settingsIconBtn = UiTheme.iconButton(this, R.drawable.ic_settings, "Settings") {
            showPage(Page.SETTINGS)
        }
        header.addView(titleStack)
        header.addView(settingsIconBtn)
        root.addView(header)

        // Card 1: Status + Instant Focus + Holiday/School Day
        val statusCard = UiTheme.card(this)
        statusBadge = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 21f)
            setTextColor(UiTheme.TEXT_PRIMARY)
            tag = "bold"
            typeface = UiTheme.typeface(this@MainActivity, true)
            setPadding(0, 0, 0, dp(6))
        }
        statusDetail = UiTheme.bodyText(this, "", secondary = false, sizeSp = 14.5f)
        protectionText = UiTheme.bodyText(this, "", secondary = true, sizeSp = 13f).apply {
            setPadding(0, dp(10), 0, dp(4))
        }
        statusCard.addView(statusBadge)
        statusCard.addView(statusDetail)
        statusCard.addView(protectionText)

        bypassBtn = UiTheme.pillButton(this, "Emergency Bypass", UiTheme.PillStyle.DANGER) {
            EmergencyBypass.launch(this, onUnlocked = {
                LockInTileService.requestUpdate(this)
                refresh()
            })
        }
        relockBtn = UiTheme.pillButton(this, "Re-lock Now", UiTheme.PillStyle.PRIMARY) {
            Prefs.cancelBypass(this)
            EventLog.add(this, "Re-locked early")
            LockInTileService.requestUpdate(this)
            Toast.makeText(this, "Holdfast re-engaged.", Toast.LENGTH_SHORT).show()
            refresh()
        }
        statusCard.addView(bypassBtn, UiTheme.fullWidthLp(this, topMarginDp = 14))
        statusCard.addView(relockBtn, UiTheme.fullWidthLp(this, topMarginDp = 10))

        startInstantBtn = UiTheme.pillButton(this, "Instant Focus", UiTheme.PillStyle.PRIMARY, compact = true) {
            if (Prefs.inScheduledSession(this)) {
                Toast.makeText(this, "Already in a scheduled focus session.", Toast.LENGTH_SHORT).show()
            } else {
                showInstantFocusPicker()
            }
        }
        cancelInstantBtn = UiTheme.pillButton(this, "Cancel Instant", UiTheme.PillStyle.DANGER, compact = true) {
            if (Prefs.isInstantSessionActive(this)) {
                FocusEngine.requestCancel(this) {
                    Toast.makeText(this, "Instant focus cancelled.", Toast.LENGTH_SHORT).show()
                    refresh()
                }
            } else {
                Toast.makeText(this, "Only sessions started via Instant Focus can be cancelled.", Toast.LENGTH_SHORT).show()
            }
        }
        statusCard.addView(UiTheme.buttonRow(this, startInstantBtn, cancelInstantBtn, topMarginDp = 14))

        val profilesBtn = UiTheme.pillButton(this, "Focus Profiles", UiTheme.PillStyle.SECONDARY) {
            startActivity(android.content.Intent(this, ProfilesActivity::class.java))
        }
        statusCard.addView(profilesBtn, UiTheme.fullWidthLp(this, topMarginDp = 10))

        dayText = UiTheme.bodyText(this, "", secondary = true, sizeSp = 13.5f).apply {
            setPadding(0, dp(16), 0, dp(4))
        }
        statusCard.addView(dayText)

        btnHoliday = UiTheme.pillButton(this, "Holiday", UiTheme.PillStyle.SECONDARY) {
            if (Prefs.setDay(this, true)) {
                EventLog.add(this, "Day mode set to Holiday")
                LockInTileService.requestUpdate(this)
                refresh()
            }
        }
        btnSchool = UiTheme.pillButton(this, "School Day", UiTheme.PillStyle.SECONDARY) {
            if (Prefs.setDay(this, false)) {
                EventLog.add(this, "Day mode set to School Day")
                LockInTileService.requestUpdate(this)
                refresh()
            }
        }
        statusCard.addView(UiTheme.buttonRow(this, btnHoliday, btnSchool, topMarginDp = 10))
        addHomeCard(root, statusCard)

        // Card 2: Today's Stats
        val statsCard = UiTheme.card(this)
        statsCard.addView(UiTheme.sectionTitle(this, "Today's Stats"))
        homeStatsText = UiTheme.bodyText(this, "", secondary = true, sizeSp = 13.5f)
        statsCard.addView(homeStatsText)
        addHomeCard(root, statsCard)

        // Card 3: Dedicated Areas (Navigation Buttons)
        val navCard = UiTheme.card(this)
        navCard.addView(UiTheme.sectionTitle(this, "Controls"))
        val navTimetable = UiTheme.pillButton(this, "Timetable", UiTheme.PillStyle.SECONDARY) {
            showPage(Page.TIMETABLE)
        }
        val navApps = UiTheme.pillButton(this, "Blocked Apps", UiTheme.PillStyle.SECONDARY) {
            showPage(Page.APPS)
        }
        val navDisc = UiTheme.pillButton(this, "Discipline", UiTheme.PillStyle.SECONDARY) {
            showPage(Page.DISCIPLINE)
        }
        val navVac = UiTheme.pillButton(this, "Vacation Mode", UiTheme.PillStyle.SECONDARY) {
            showPage(Page.VACATION)
        }
        navCard.addView(UiTheme.buttonRow(this, navTimetable, navApps, topMarginDp = 6))
        navCard.addView(UiTheme.buttonRow(this, navDisc, navVac, topMarginDp = 10))
        navDigestBtn = UiTheme.pillButton(this, "Notification Digest", UiTheme.PillStyle.SECONDARY) {
            showPage(Page.DIGEST)
        }
        navCard.addView(navDigestBtn, UiTheme.fullWidthLp(this, topMarginDp = 10))
        val navAi = UiTheme.pillButton(this, "AI Focus Control", UiTheme.PillStyle.SECONDARY) {
            startActivity(android.content.Intent(this, AiControlActivity::class.java))
        }
        val navAttempts = UiTheme.pillButton(this, "Distraction Report", UiTheme.PillStyle.SECONDARY) {
            startActivity(android.content.Intent(this, AttemptsActivity::class.java))
        }
        navCard.addView(UiTheme.buttonRow(this, navAi, navAttempts, topMarginDp = 10))
        val navTimer = UiTheme.pillButton(this, "Focus Timer", UiTheme.PillStyle.SECONDARY) {
            startActivity(android.content.Intent(this, TimerActivity::class.java))
        }
        val navLevels = UiTheme.pillButton(this, "Levels & Targets", UiTheme.PillStyle.SECONDARY) {
            startActivity(android.content.Intent(this, LevelsActivity::class.java))
        }
        navCard.addView(UiTheme.buttonRow(this, navTimer, navLevels, topMarginDp = 10))
        navCard.addView(UiTheme.pillButton(this, "Music Pass (Spotify)", UiTheme.PillStyle.SECONDARY) {
            startActivity(android.content.Intent(this, MusicPassActivity::class.java))
        }, UiTheme.fullWidthLp(this, topMarginDp = 10))
        addHomeCard(root, navCard)

        // Card 4: Recent Event Log Preview
        val logCard = UiTheme.card(this)
        val logHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(8))
        }
        val logTitle = UiTheme.sectionTitle(this, "Event Log").apply {
            setPadding(0, 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val fullLogBtn = UiTheme.pillButton(this, "Full Log", UiTheme.PillStyle.SECONDARY, compact = true) {
            showPage(Page.LOG)
        }
        logHeader.addView(logTitle)
        logHeader.addView(fullLogBtn)
        logCard.addView(logHeader)

        homeLogPreview = UiTheme.bodyText(this, "No events logged yet.", secondary = true, sizeSp = 13.5f)
        logCard.addView(homeLogPreview)
        addHomeCard(root, logCard)
    }

    private fun addHomeCard(root: LinearLayout, v: View) {
        homeCards.add(v)
        root.addView(v)
    }

    private fun animateHomeIn() {
        homeCards.forEachIndexed { idx, view ->
            view.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(idx * 55L)
                .setDuration(260L)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }
    }

    // --- Page 2: Dedicated Timetable Screen ---

    private fun buildTimetablePage() {
        val root = makePageRoot(Page.TIMETABLE)
        addSubPageHeader(root, "Study Timetable")

        val card = UiTheme.card(this)
        timetableLockNote = UiTheme.bodyText(this, "", secondary = true, sizeSp = 13.5f)
        card.addView(timetableLockNote)

        tabSchoolBtn = UiTheme.pillButton(this, "School Day", UiTheme.PillStyle.PRIMARY, compact = true) {
            editingHolidaySchedule = false
            updateTimetableTabs()
            rebuildTimetableList()
        }
        tabHolidayBtn = UiTheme.pillButton(this, "Holiday", UiTheme.PillStyle.SECONDARY, compact = true) {
            editingHolidaySchedule = true
            updateTimetableTabs()
            rebuildTimetableList()
        }
        card.addView(UiTheme.buttonRow(this, tabSchoolBtn, tabHolidayBtn, topMarginDp = 12))

        timetableList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutTransition = UiTheme.smoothLayoutTransition()
            setPadding(0, dp(10), 0, dp(4))
        }
        card.addView(timetableList)

        addSlotBtn = UiTheme.pillButton(this, "+ Add Study Window", UiTheme.PillStyle.PRIMARY) {
            if (Prefs.inRawSession(this)) {
                Toast.makeText(this, "Timetable can only be adjusted during break times.", Toast.LENGTH_SHORT).show()
            } else {
                pickSlotTime(null)
            }
        }
        card.addView(addSlotBtn, UiTheme.fullWidthLp(this, topMarginDp = 12))
        root.addView(card)

        editingHolidaySchedule = Prefs.isHoliday(this)
        updateTimetableTabs()
        rebuildTimetableList()
    }

    // --- Page 3: Dedicated Blocked & Unblocked Apps Screen ---

    private fun buildAppsPage() {
        val root = makePageRoot(Page.APPS)
        addSubPageHeader(root, "Blocked Apps")

        val card = UiTheme.card(this)
        appsLockNote = UiTheme.bodyText(this, "", secondary = true, sizeSp = 13.5f).apply {
            setPadding(0, 0, 0, dp(10))
        }
        card.addView(appsLockNote)

        appSearchEdit = UiTheme.styledInput(this, "Search apps...")
        appSearchEdit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                renderFilteredApps()
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        card.addView(appSearchEdit, UiTheme.fullWidthLp(this, topMarginDp = 2))

        filterAllBtn = UiTheme.pillButton(this, "All", UiTheme.PillStyle.PRIMARY, compact = true) {
            currentAppFilter = AppFilter.ALL
            updateAppFilterButtons()
            renderFilteredApps()
        }
        filterBlockedBtn = UiTheme.pillButton(this, "Blocked", UiTheme.PillStyle.SECONDARY, compact = true) {
            currentAppFilter = AppFilter.BLOCKED
            updateAppFilterButtons()
            renderFilteredApps()
        }
        filterUnblockedBtn = UiTheme.pillButton(this, "Unblocked", UiTheme.PillStyle.SECONDARY, compact = true) {
            currentAppFilter = AppFilter.UNBLOCKED
            updateAppFilterButtons()
            renderFilteredApps()
        }
        card.addView(UiTheme.buttonRow(this, filterAllBtn, filterBlockedBtn, filterUnblockedBtn, topMarginDp = 12))

        appsListContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10), 0, 0)
        }
        card.addView(appsListContainer)
        root.addView(card)
        updateAppFilterButtons()
    }

    // --- Page 4: Dedicated Study Discipline Screen (Clean: Check-in + Mission only) ---

    private fun buildDisciplinePage() {
        val root = makePageRoot(Page.DISCIPLINE)
        addSubPageHeader(root, "Study Discipline")

        val statusCard = UiTheme.card(this)
        statusCard.addView(UiTheme.sectionTitle(this, "Session Check-In"))
        discStateText = UiTheme.bodyText(this, "", secondary = false, sizeSp = 14.5f)
        discLockNote = UiTheme.bodyText(this, "", secondary = true, sizeSp = 13f).apply {
            setPadding(0, dp(6), 0, dp(4))
        }
        statusCard.addView(discStateText)
        statusCard.addView(discLockNote)

        fun setDisciplineStatus(code: String, label: String) {
            if (!Discipline.setStatus(this, code)) {
                Toast.makeText(this, "Available only during an active study window.", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Status: $label", Toast.LENGTH_SHORT).show()
                refresh()
            }
        }

        btnDesk = UiTheme.pillButton(this, "At Desk", UiTheme.PillStyle.SECONDARY, compact = true) {
            setDisciplineStatus("DESK", "At Desk")
        }
        btnElse = UiTheme.pillButton(this, "Elsewhere", UiTheme.PillStyle.SECONDARY, compact = true) {
            setDisciplineStatus("ELSE", "Elsewhere")
        }
        btnNot = UiTheme.pillButton(this, "Not Started", UiTheme.PillStyle.SECONDARY, compact = true) {
            setDisciplineStatus("NOT", "Not Started")
        }
        btnBreak = UiTheme.pillButton(this, "On Break", UiTheme.PillStyle.SECONDARY, compact = true) {
            setDisciplineStatus("BREAK", "On Break")
        }
        statusCard.addView(UiTheme.buttonRow(this, btnDesk, btnElse, topMarginDp = 12))
        statusCard.addView(UiTheme.buttonRow(this, btnNot, btnBreak, topMarginDp = 10))
        root.addView(statusCard)

        val missionCard = UiTheme.card(this)
        missionCard.addView(UiTheme.sectionTitle(this, "Study Mission"))
        missionEdit = UiTheme.styledInput(this, "Mission for this or next study window")
        missionCard.addView(missionEdit, UiTheme.fullWidthLp(this, topMarginDp = 4))
        saveMissionBtn = UiTheme.pillButton(this, "Save Mission", UiTheme.PillStyle.PRIMARY) {
            val txt = missionEdit.text.toString().trim()
            Discipline.saveMission(this, txt)
            EventLog.add(this, if (txt.isEmpty()) "Cleared study mission" else "Mission set: $txt")
            Toast.makeText(this, "Mission saved", Toast.LENGTH_SHORT).show()
            refresh()
        }
        missionCard.addView(saveMissionBtn, UiTheme.fullWidthLp(this, topMarginDp = 12))
        root.addView(missionCard)
    }

    // --- Page 5: Dedicated Vacation Mode Screen ---

    private fun buildVacationPage() {
        val root = makePageRoot(Page.VACATION)
        addSubPageHeader(root, "Vacation Mode")

        val card = UiTheme.card(this)
        card.addView(UiTheme.bodyText(
            this,
            "Schedule a vacation from a start date through the last day. Nothing is blocked and no morning prompts appear during vacation days.",
            secondary = true,
            sizeSp = 14f
        ).apply { setPadding(0, 0, 0, dp(14)) })

        vacationStatusText = UiTheme.bodyText(this, "", secondary = false, sizeSp = 15.5f)
        vacationLockNote = UiTheme.bodyText(this, "", secondary = true, sizeSp = 13f).apply {
            setPadding(0, dp(6), 0, dp(6))
        }
        card.addView(vacationStatusText)
        card.addView(vacationLockNote)

        btnSetVacation = UiTheme.pillButton(this, "Set Vacation Dates", UiTheme.PillStyle.PRIMARY) {
            pickVacationDates()
        }
        btnClearVacation = UiTheme.pillButton(this, "Clear", UiTheme.PillStyle.SECONDARY) {
            if (Prefs.inRawSession(this)) {
                Toast.makeText(this, "Vacation dates can only be changed during break times.", Toast.LENGTH_SHORT).show()
            } else {
                Prefs.clearVacation(this)
                EventLog.add(this, "Vacation cleared")
                LockInTileService.requestUpdate(this)
                Toast.makeText(this, "Vacation cleared.", Toast.LENGTH_SHORT).show()
                refresh()
            }
        }
        card.addView(UiTheme.buttonRow(this, btnSetVacation, btnClearVacation, topMarginDp = 14))
        root.addView(card)
    }

    // --- Page 6: Dedicated Event Log Screen ---

    private fun buildLogPage() {
        val root = makePageRoot(Page.LOG)
        addSubPageHeader(root, "Event Log")

        val card = UiTheme.card(this)
        val clearBtn = UiTheme.pillButton(this, "Clear Log", UiTheme.PillStyle.DANGER, compact = true) {
            EventLog.clear(this)
            renderFullLog()
            refresh()
            Toast.makeText(this, "Event log cleared.", Toast.LENGTH_SHORT).show()
        }
        card.addView(clearBtn, UiTheme.fullWidthLp(this, topMarginDp = 0))

        fullLogContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(14), 0, 0)
        }
        card.addView(fullLogContainer)
        root.addView(card)
    }

    private fun renderFullLog() {
        fullLogContainer.removeAllViews()
        val entries = EventLog.list(this)
        if (entries.isEmpty()) {
            fullLogContainer.addView(UiTheme.bodyText(this, "No events recorded yet.", secondary = true, sizeSp = 14f))
            return
        }
        for (item in entries) {
            val tv = UiTheme.bodyText(this, item, secondary = false, sizeSp = 13.5f).apply {
                background = UiTheme.cardDrawable(this@MainActivity, bg = UiTheme.SURFACE_ALT, stroke = UiTheme.STROKE_SOFT, radiusDp = 14)
                setPadding(dp(14), dp(10), dp(14), dp(10))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(8) }
            }
            fullLogContainer.addView(tv)
        }
    }

    // --- Page 7: Dedicated Notification Digest Screen ---

    private fun buildDigestPage() {
        val root = makePageRoot(Page.DIGEST)
        addSubPageHeader(root, "Notification Digest")

        val card = UiTheme.card(this)
        digestStatusText = UiTheme.bodyText(this, "", secondary = true, sizeSp = 13.5f).apply {
            setPadding(0, 0, 0, dp(10))
        }
        card.addView(digestStatusText)

        val clearBtn = UiTheme.pillButton(this, "Clear Delivered Digest", UiTheme.PillStyle.DANGER, compact = true) {
            NotificationBatcher.clearDelivered(this)
            renderDigest()
            refresh()
            Toast.makeText(this, "Notification digest cleared.", Toast.LENGTH_SHORT).show()
        }
        card.addView(clearBtn, UiTheme.fullWidthLp(this, topMarginDp = 2))

        digestListContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutTransition = UiTheme.smoothLayoutTransition()
            setPadding(0, dp(14), 0, 0)
        }
        card.addView(digestListContainer)
        root.addView(card)
    }

    private fun renderDigest() {
        val inFocus = Prefs.inSession(this)
        val delivered = NotificationBatcher.deliveredList(this)

        // Never reveal held count during active focus sessions
        digestStatusText.text = when {
            inFocus ->
                "Focus session active — incoming notifications from blocked apps are held quietly and will appear here at break."
            !notifListenerOk() ->
                "Enable Notification access in Settings to batch notifications from blocked apps."
            else ->
                "Tap a notification to open its app and clear it, or tap − to dismiss."
        }

        digestListContainer.removeAllViews()
        if (delivered.isEmpty()) {
            digestListContainer.addView(
                UiTheme.bodyText(this, "No delivered notifications.", secondary = true, sizeSp = 14f)
            )
            return
        }

        val tf = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault())
        for (item in delivered) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = UiTheme.cardDrawable(this@MainActivity, bg = UiTheme.SURFACE_ALT, stroke = UiTheme.STROKE_SOFT, radiusDp = 16)
                setPadding(dp(14), dp(12), dp(10), dp(12))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(8) }
            }

            val textCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    if (Prefs.inSession(this@MainActivity) && item.pkg in Prefs.blocked(this@MainActivity)) {
                        Toast.makeText(this@MainActivity, "App is locked during focus session.", Toast.LENGTH_SHORT).show()
                    } else {
                        NotificationBatcher.removeDeliveredItem(this@MainActivity, item)
                        renderDigest()
                        refresh()
                        val launch = packageManager.getLaunchIntentForPackage(item.pkg)
                        if (launch != null) {
                            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            try { startActivity(launch) } catch (_: Exception) { }
                        }
                    }
                }
            }

            val head = UiTheme.bodyText(this, "${item.appName}  •  ${tf.format(Date(item.timeMs))}", secondary = true, sizeSp = 12.5f).apply {
                setTextColor(UiTheme.accent(this@MainActivity))
            }
            val content = when {
                item.title.isNotEmpty() && item.text.isNotEmpty() -> "${item.title}\n${item.text}"
                item.title.isNotEmpty() -> item.title
                item.text.isNotEmpty() -> item.text
                else -> "Notification"
            }
            val body = UiTheme.bodyText(this, content, secondary = false, sizeSp = 14f).apply {
                setPadding(0, dp(4), 0, 0)
            }
            textCol.addView(head)
            textCol.addView(body)

            // Compact minus (−) dismiss button on the right
            val minusBtn = UiTheme.pillButton(this, "−", UiTheme.PillStyle.SECONDARY, compact = true) {
                NotificationBatcher.removeDeliveredItem(this, item)
                renderDigest()
                refresh()
            }.apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                minimumHeight = dp(34)
                val pH = dp(12)
                val pV = dp(4)
                setPadding(pH, pV, pH, pV)
            }

            row.addView(textCol)
            row.addView(minusBtn, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dp(10) })
            digestListContainer.addView(row)
        }
    }

    // --- Page 8: Dedicated Settings Screen ---

    private fun buildSettingsPage() {
        val root = makePageRoot(Page.SETTINGS)
        addSubPageHeader(root, "Settings")

        // Appearance card
        val appCard = UiTheme.card(this)
        appCard.addView(UiTheme.sectionTitle(this, "Appearance"))
        themeSettingBtn = UiTheme.pillButton(this, "Accent Theme", UiTheme.PillStyle.PRIMARY) {
            UiTheme.showThemePicker(this) { reapplyTheme() }
        }
        fontSettingBtn = UiTheme.pillButton(this, "Typography", UiTheme.PillStyle.SECONDARY) {
            showFontPicker()
        }
        appCard.addView(UiTheme.buttonRow(this, themeSettingBtn, fontSettingBtn, topMarginDp = 6))
        root.addView(appCard)

        // Block Screen & Notifications card
        val blockCard = UiTheme.card(this)
        blockCard.addView(UiTheme.sectionTitle(this, "Block Screen & Study Apps"))
        blockCard.addView(UiTheme.bodyText(
            this,
            "After 5 seconds on the block screen, Holdfast can automatically open your chosen study app.",
            secondary = true,
            sizeSp = 13.5f
        ).apply { setPadding(0, 0, 0, dp(10)) })

        autoRedirectBtn = UiTheme.pillButton(this, "", UiTheme.PillStyle.SECONDARY, compact = true) {
            val next = !Prefs.autoRedirectEnabled(this)
            Prefs.setAutoRedirectEnabled(this, next)
            EventLog.add(this, if (next) "Enabled 5s study auto-redirect" else "Disabled 5s study auto-redirect")
            updateRedirectButtons()
        }
        defaultStudyAppBtn = UiTheme.pillButton(this, "", UiTheme.PillStyle.SECONDARY, compact = true) {
            pickDefaultStudyApp()
        }
        blockCard.addView(UiTheme.buttonRow(this, autoRedirectBtn, defaultStudyAppBtn, topMarginDp = 6))

        batchNotifBtn = UiTheme.pillButton(this, "", UiTheme.PillStyle.SECONDARY, compact = true) {
            val next = !Prefs.notifBatchingEnabled(this)
            Prefs.setNotifBatchingEnabled(this, next)
            EventLog.add(this, if (next) "Enabled notification batching" else "Disabled notification batching")
            updateRedirectButtons()
        }
        val approvedBtn = UiTheme.pillButton(this, "Approved Study Apps", UiTheme.PillStyle.SECONDARY, compact = true) {
            editApproved()
        }
        blockCard.addView(UiTheme.buttonRow(this, batchNotifBtn, approvedBtn, topMarginDp = 12))
        updateRedirectButtons()
        root.addView(blockCard)

        // Backup & Restore (.json) card
        val backupCard = UiTheme.card(this)
        backupCard.addView(UiTheme.sectionTitle(this, "Backup & Restore"))
        backupCard.addView(UiTheme.bodyText(
            this,
            "Export or restore your timetables, blocked apps, theme, font, vacation, and event log as a .json file (backwards compatible with all earlier backups).",
            secondary = true,
            sizeSp = 13.5f
        ).apply { setPadding(0, 0, 0, dp(10)) })

        exportBackupBtn = UiTheme.pillButton(this, "Export (.json)", UiTheme.PillStyle.PRIMARY) {
            val i = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/json"
                putExtra(Intent.EXTRA_TITLE, "lockin-backup.json")
            }
            try {
                startActivityForResult(i, REQ_EXPORT_BACKUP)
            } catch (_: Exception) {
                Toast.makeText(this, "Unable to open file saver.", Toast.LENGTH_SHORT).show()
            }
        }
        restoreBackupBtn = UiTheme.pillButton(this, "Restore (.json)", UiTheme.PillStyle.SECONDARY) {
            if (Prefs.inScheduledSession(this)) {
                Toast.makeText(this, "Restore is locked during scheduled study windows.", Toast.LENGTH_SHORT).show()
                return@pillButton
            }
            val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }
            try {
                startActivityForResult(i, REQ_RESTORE_BACKUP)
            } catch (_: Exception) {
                Toast.makeText(this, "Unable to open file picker.", Toast.LENGTH_SHORT).show()
            }
        }
        backupCard.addView(UiTheme.buttonRow(this, exportBackupBtn, restoreBackupBtn, topMarginDp = 4))
        root.addView(backupCard)

        // Permissions card
        val permCard = UiTheme.card(this)
        permCard.addView(UiTheme.sectionTitle(this, "Permissions"))
        perm(permCard, "Step 1: App info > 3 dots > Allow restricted settings", { accessOk() },
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        perm(permCard, "Step 2: Accessibility > Holdfast > ON (required)", { accessOk() },
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        perm(permCard, "Display over other apps (recommended)", { overlayOk() },
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        perm(permCard, "Usage access (backup mode)", { usageOk() }, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        perm(permCard, "Notifications (required)", { notifOk() },
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
        perm(permCard, "Notification access (for notification batching)", { notifListenerOk() },
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        perm(permCard, "Battery: Unrestricted (recommended)", { batteryOk() },
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        perm(permCard, "Exact alarms (recommended)", { alarmOk() },
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
        root.addView(permCard)

        // Subtle small Changelog button at the bottom of Settings
        val footerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(8))
        }
        val changelogBtn = UiTheme.pillButton(
            this,
            "Changelog  •  ${Changelog.LATEST_VERSION}",
            UiTheme.PillStyle.SECONDARY,
            compact = true
        ) {
            showPage(Page.CHANGELOG)
        }
        val limitsBtn = UiTheme.pillButton(this, "Limitations", UiTheme.PillStyle.SECONDARY, compact = true) {
            startActivity(Intent(this, LimitationsActivity::class.java))
        }
        footerRow.addView(limitsBtn)
        footerRow.addView(changelogBtn)
        root.addView(footerRow)
    }

    // --- Page 9: Built-in Changelog Screen ---

    private fun buildChangelogPage() {
        val root = makePageRoot(Page.CHANGELOG)
        addSubPageHeader(root, "Changelog", backTarget = Page.SETTINGS)

        for (rel in Changelog.releases) {
            val card = UiTheme.card(this)
            val head = UiTheme.sectionTitle(this, "${rel.version}  —  ${rel.headline}").apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f)
                setPadding(0, 0, 0, dp(6))
            }
            card.addView(head)
            for (note in rel.notes) {
                card.addView(
                    UiTheme.bodyText(this, "•  $note", secondary = true, sizeSp = 13.5f).apply {
                        setPadding(0, dp(3), 0, dp(3))
                    }
                )
            }
            root.addView(card)
        }
    }

    // --- Shared Helpers ---

    private fun loadInstalledApps() {
        val pm = packageManager
        val safe = Prefs.safePkgs(this)
        allInstalledApps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { Pair(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
            .filter { it.first !in safe }
            .distinctBy { it.first }
            .sortedBy { it.second.lowercase() }
        Prefs.seed(this, allInstalledApps.map { it.first }.toSet())
        Prefs.seedApproved(this, allInstalledApps)
    }

    private fun applyAccentColorsSilently() {
        UiTheme.stylePill(this, themeSettingBtn, UiTheme.PillStyle.PRIMARY)
        UiTheme.stylePill(this, relockBtn, UiTheme.PillStyle.PRIMARY)
        UiTheme.stylePill(this, startInstantBtn, UiTheme.PillStyle.PRIMARY)
        UiTheme.stylePill(this, exportBackupBtn, UiTheme.PillStyle.PRIMARY)
        UiTheme.stylePill(this, btnSetVacation, UiTheme.PillStyle.PRIMARY)
        UiTheme.stylePill(this, addSlotBtn, UiTheme.PillStyle.PRIMARY)
        UiTheme.stylePill(this, saveMissionBtn, UiTheme.PillStyle.PRIMARY)
        updateTimetableTabs()
        updateAppFilterButtons()
        updateRedirectButtons()
        for (cb in boxes) UiTheme.styleCheckBox(this, cb)
    }

    private fun reapplyTheme() {
        pageHost.animate().alpha(0.45f).setDuration(110L).withEndAction {
            applyAccentColorsSilently()
            refresh()
            pageHost.animate().alpha(1f).setDuration(180L).start()
        }.start()
    }

    private fun showInstantFocusPicker() {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val card = UiTheme.card(this, bg = UiTheme.SURFACE, stroke = UiTheme.STROKE).apply {
            setPadding(dp(22), dp(20), dp(22), dp(20))
        }
        card.addView(UiTheme.sectionTitle(this, "Instant Focus Session"))
        card.addView(UiTheme.bodyText(
            this,
            "Choose a duration. Instant sessions can be cancelled with one click on the main screen. Focus profiles may ask for more.",
            secondary = true,
            sizeSp = 13.5f
        ))

        val durations = listOf(15, 30, 45, 60, 90, 120)
        for (pair in durations.chunked(2)) {
            val btns = pair.map { mins ->
                UiTheme.pillButton(this, "$mins min", UiTheme.PillStyle.SECONDARY) {
                    FocusEngine.startInstant(this, mins)
                    dialog.dismiss()
                    Toast.makeText(this, "Instant Focus started for $mins min.", Toast.LENGTH_SHORT).show()
                    refresh()
                }
            }
            card.addView(UiTheme.buttonRow(this, btns[0], btns[1], topMarginDp = 10))
        }

        val cancelBtn = UiTheme.pillButton(this, "Close", UiTheme.PillStyle.SECONDARY, compact = true) {
            dialog.dismiss()
        }
        card.addView(cancelBtn, UiTheme.fullWidthLp(this, topMarginDp = 14))

        val wrap = FrameLayout(this).apply {
            setPadding(dp(20), dp(20), dp(20), dp(20))
            addView(card)
        }
        dialog.setContentView(wrap)
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        dialog.show()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        when (requestCode) {
            REQ_EXPORT_BACKUP -> {
                val ok = BackupManager.writeToUri(this, uri)
                Toast.makeText(
                    this,
                    if (ok) "Backup exported successfully." else "Failed to export backup.",
                    Toast.LENGTH_LONG
                ).show()
                refresh()
            }
            REQ_RESTORE_BACKUP -> {
                val ok = BackupManager.restoreFromUri(this, uri)
                if (ok) {
                    UiTheme.applyFontTree(this, pageHost)
                    reapplyTheme()
                    rebuildTimetableList()
                    renderFilteredApps()
                    renderFullLog()
                    LockInTileService.requestUpdate(this)
                    Toast.makeText(this, "Backup restored successfully.", Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(this, "Invalid or unreadable backup file.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun showFontPicker() {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val card = UiTheme.card(this, bg = UiTheme.SURFACE, stroke = UiTheme.STROKE).apply {
            setPadding(dp(22), dp(20), dp(22), dp(20))
        }
        card.addView(UiTheme.sectionTitle(this, "Typography"))
        card.addView(UiTheme.bodyText(this, "20 classic web & editorial typefaces.", secondary = true, sizeSp = 13.5f))

        val current = Prefs.fontKey(this)
        for (cat in listOf("Serif", "Sans-Serif", "Monospace")) {
            val catFonts = UiTheme.fonts.filter { it.category == cat }
            if (catFonts.isEmpty()) continue
            card.addView(UiTheme.bodyText(this, cat, secondary = true, sizeSp = 12.5f).apply {
                setPadding(0, dp(14), 0, dp(2))
            })
            for (f in catFonts) {
                val isSel = f.key == current
                val btn = UiTheme.pillButton(
                    this,
                    if (isSel) "${f.label}  •  Active" else f.label,
                    if (isSel) UiTheme.PillStyle.PRIMARY else UiTheme.PillStyle.SECONDARY,
                    compact = true
                ) {
                    Prefs.setFontKey(this, f.key)
                    dialog.dismiss()
                    pageHost.animate().alpha(0.35f).setDuration(110L).withEndAction {
                        UiTheme.applyFontTree(this, pageHost)
                        pageHost.animate().alpha(1f).setDuration(180L).start()
                    }.start()
                }
                btn.typeface = if (f.boldAsset.isEmpty()) {
                    Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                } else {
                    try { Typeface.createFromAsset(assets, f.boldAsset) } catch (_: Exception) { Typeface.SERIF }
                }
                card.addView(btn, UiTheme.fullWidthLp(this, topMarginDp = 8))
            }
        }

        val sv = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            setPadding(dp(18), dp(18), dp(18), dp(18))
            addView(card)
        }
        dialog.setContentView(sv)
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        dialog.show()
    }

    private fun pickVacationDates() {
        if (Prefs.inRawSession(this)) {
            Toast.makeText(this, "Vacation dates can only be set during break times.", Toast.LENGTH_SHORT).show()
            return
        }
        val cal = Calendar.getInstance()
        val startPicker = DatePickerDialog(this, { _, sy, sm, sd ->
            val startYmd = sy * 10000 + (sm + 1) * 100 + sd
            val endPicker = DatePickerDialog(this, { _, ey, em, ed ->
                val endYmd = ey * 10000 + (em + 1) * 100 + ed
                if (endYmd < startYmd) {
                    Toast.makeText(this, "End date must be on or after start date.", Toast.LENGTH_SHORT).show()
                    return@DatePickerDialog
                }
                Prefs.setVacation(this, startYmd, endYmd)
                if (Prefs.isVacationActive(this)) {
                    (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(Notifier.ASK_ID)
                }
                EventLog.add(this, "Vacation set: ${Prefs.fmtYmd(startYmd)} – ${Prefs.fmtYmd(endYmd)}")
                LockInTileService.requestUpdate(this)
                Toast.makeText(
                    this,
                    "Vacation set: ${Prefs.fmtYmd(startYmd)} – ${Prefs.fmtYmd(endYmd)}",
                    Toast.LENGTH_LONG
                ).show()
                refresh()
            }, sy, sm, sd)
            val minEnd = Calendar.getInstance().apply { set(sy, sm, sd, 0, 0, 0) }
            endPicker.datePicker.minDate = minEnd.timeInMillis
            endPicker.setTitle("Vacation End Date (Last Day)")
            endPicker.show()
        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH))
        startPicker.datePicker.minDate = System.currentTimeMillis() - 86400000L
        startPicker.setTitle("Vacation Start Date")
        startPicker.show()
    }

    private fun updateRedirectButtons() {
        val on = Prefs.autoRedirectEnabled(this)
        autoRedirectBtn.text = if (on) "Auto-redirect: ON" else "Auto-redirect: OFF"
        UiTheme.stylePill(this, autoRedirectBtn, if (on) UiTheme.PillStyle.PRIMARY else UiTheme.PillStyle.SECONDARY)

        val pkg = Prefs.resolveStudyAppPkg(this)
        val label = if (pkg != null) {
            allInstalledApps.firstOrNull { it.first == pkg }?.second ?: "Study App"
        } else {
            "Not set"
        }
        defaultStudyAppBtn.text = "Study App: $label"

        val batchOn = Prefs.notifBatchingEnabled(this)
        batchNotifBtn.text = if (batchOn) "Batch Notifs: ON" else "Batch Notifs: OFF"
        UiTheme.stylePill(this, batchNotifBtn, if (batchOn) UiTheme.PillStyle.PRIMARY else UiTheme.PillStyle.SECONDARY)
    }

    private fun pickDefaultStudyApp() {
        if (allInstalledApps.isEmpty()) {
            Toast.makeText(this, "No launchable apps found.", Toast.LENGTH_SHORT).show()
            return
        }
        val names = allInstalledApps.map { it.second }.toTypedArray()
        val curPkg = Prefs.resolveStudyAppPkg(this)
        val checkedIdx = allInstalledApps.indexOfFirst { it.first == curPkg }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Default Study App (5s Redirect)")
            .setSingleChoiceItems(names, checkedIdx) { dialog, which ->
                Prefs.setDefaultStudyApp(this, allInstalledApps[which].first)
                EventLog.add(this, "Default study app set to ${allInstalledApps[which].second}")
                updateRedirectButtons()
                dialog.dismiss()
                Toast.makeText(this, "Redirect app set to ${allInstalledApps[which].second}", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun updateTimetableTabs() {
        UiTheme.stylePill(this, tabSchoolBtn, if (!editingHolidaySchedule) UiTheme.PillStyle.PRIMARY else UiTheme.PillStyle.SECONDARY)
        UiTheme.stylePill(this, tabHolidayBtn, if (editingHolidaySchedule) UiTheme.PillStyle.PRIMARY else UiTheme.PillStyle.SECONDARY)
    }

    private fun rebuildTimetableList() {
        val editable = !Prefs.inRawSession(this)
        lastScheduleEditable = editable
        timetableList.removeAllViews()

        val slots = Schedule.windows(this, editingHolidaySchedule)
        if (slots.isEmpty()) {
            timetableList.addView(
                UiTheme.bodyText(this, "No study windows scheduled for this day type.", secondary = true, sizeSp = 14f).apply {
                    setPadding(0, dp(8), 0, dp(8))
                }
            )
        } else {
            for ((index, slot) in slots.withIndex()) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = UiTheme.cardDrawable(this@MainActivity, bg = UiTheme.SURFACE_ALT, stroke = UiTheme.STROKE_SOFT, radiusDp = 16)
                    setPadding(dp(14), dp(10), dp(12), dp(10))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = dp(8) }
                }
                val label = UiTheme.bodyText(
                    this,
                    "${Schedule.fmt(slot.first)} – ${Schedule.fmt(slot.second)}",
                    secondary = false,
                    sizeSp = 14.5f
                ).apply {
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                val editBtn = UiTheme.pillButton(this, "Edit", UiTheme.PillStyle.SECONDARY, compact = true) {
                    pickSlotTime(index)
                }.apply { isEnabled = editable }
                val delBtn = UiTheme.pillButton(this, "Remove", UiTheme.PillStyle.DANGER, compact = true) {
                    val updated = Schedule.windows(this, editingHolidaySchedule).toMutableList()
                    if (index in updated.indices) {
                        val rem = updated.removeAt(index)
                        Schedule.saveWindows(this, editingHolidaySchedule, updated)
                        EventLog.add(this, "Removed window ${Schedule.fmt(rem.first)}–${Schedule.fmt(rem.second)}")
                        LockInTileService.requestUpdate(this)
                        rebuildTimetableList()
                        refresh()
                    }
                }.apply { isEnabled = editable }

                row.addView(label)
                row.addView(editBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(8) })
                row.addView(delBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(8) })
                timetableList.addView(row)
            }
        }
        addSlotBtn.isEnabled = editable
    }

    private fun pickSlotTime(editIndex: Int?) {
        if (Prefs.inRawSession(this)) {
            Toast.makeText(this, "Timetable is locked during study windows.", Toast.LENGTH_SHORT).show()
            return
        }
        val slots = Schedule.windows(this, editingHolidaySchedule).toMutableList()
        val existing = if (editIndex != null && editIndex in slots.indices) slots[editIndex] else (18 * 60 to 19 * 60)

        TimePickerDialog(this, { _, sh, sm ->
            val startMin = sh * 60 + sm
            val defaultEnd = if (existing.second > startMin) existing.second else minOf(23 * 60 + 55, startMin + 60)
            TimePickerDialog(this, { _, eh, em ->
                val endMin = eh * 60 + em
                if (endMin <= startMin) {
                    Toast.makeText(this, "End time must be after start time.", Toast.LENGTH_SHORT).show()
                    return@TimePickerDialog
                }
                if (editIndex != null && editIndex in slots.indices) {
                    slots[editIndex] = startMin to endMin
                    EventLog.add(this, "Edited window to ${Schedule.fmt(startMin)}–${Schedule.fmt(endMin)}")
                } else {
                    slots.add(startMin to endMin)
                    EventLog.add(this, "Added window ${Schedule.fmt(startMin)}–${Schedule.fmt(endMin)}")
                }
                Schedule.saveWindows(this, editingHolidaySchedule, slots)
                LockInTileService.requestUpdate(this)
                rebuildTimetableList()
                refresh()
            }, defaultEnd / 60, defaultEnd % 60, false).apply {
                setTitle("Select End Time")
                show()
            }
        }, existing.first / 60, existing.first % 60, false).apply {
            setTitle("Select Start Time")
            show()
        }
    }

    private fun perm(container: LinearLayout, label: String, ok: () -> Boolean, i: Intent) {
        val b = UiTheme.pillButton(this, label, UiTheme.PillStyle.SECONDARY, compact = true) {
            try {
                startActivity(i)
            } catch (_: Exception) {
                Toast.makeText(this, "Open this setting manually from Android Settings", Toast.LENGTH_LONG).show()
            }
        }.apply {
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            textAlignment = TextView.TEXT_ALIGNMENT_VIEW_START
        }
        perms.add(Triple(b, label, ok))
        container.addView(b, UiTheme.fullWidthLp(this, topMarginDp = 10))
    }

    private fun updateAppFilterButtons() {
        UiTheme.stylePill(this, filterAllBtn, if (currentAppFilter == AppFilter.ALL) UiTheme.PillStyle.PRIMARY else UiTheme.PillStyle.SECONDARY)
        UiTheme.stylePill(this, filterBlockedBtn, if (currentAppFilter == AppFilter.BLOCKED) UiTheme.PillStyle.PRIMARY else UiTheme.PillStyle.SECONDARY)
        UiTheme.stylePill(this, filterUnblockedBtn, if (currentAppFilter == AppFilter.UNBLOCKED) UiTheme.PillStyle.PRIMARY else UiTheme.PillStyle.SECONDARY)
    }

    private fun renderFilteredApps() {
        val query = appSearchEdit.text.toString().trim().lowercase()
        val blockedSet = Prefs.blocked(this)
        val canEdit = !Prefs.inRawSession(this)

        appsListContainer.removeAllViews()
        boxes.clear()

        val filtered = allInstalledApps.filter { (pkg, name) ->
            val matchesQuery = query.isEmpty() || name.lowercase().contains(query)
            val isBlocked = pkg in blockedSet
            val matchesFilter = when (currentAppFilter) {
                AppFilter.ALL -> true
                AppFilter.BLOCKED -> isBlocked
                AppFilter.UNBLOCKED -> !isBlocked
            }
            matchesQuery && matchesFilter
        }

        if (filtered.isEmpty()) {
            appsListContainer.addView(
                UiTheme.bodyText(this, "No matching apps.", secondary = true, sizeSp = 14f).apply {
                    setPadding(dp(4), dp(8), dp(4), dp(8))
                }
            )
            return
        }

        for ((pkg, name) in filtered) {
            val cb = UiTheme.styledCheckBox(this, name, pkg in blockedSet).apply {
                isEnabled = canEdit
            }
            cb.setOnCheckedChangeListener { _, on ->
                val s = Prefs.blocked(this)
                if (on) s.add(pkg) else s.remove(pkg)
                Prefs.setBlocked(this, s)
                if (currentAppFilter != AppFilter.ALL) {
                    renderFilteredApps()
                }
            }
            boxes.add(cb)
            appsListContainer.addView(cb)
        }
    }

    private fun editApproved() {
        val sel = Prefs.approved(this)
        val checked = BooleanArray(allInstalledApps.size) { allInstalledApps[it].first in sel }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Approved Study Apps")
            .setMultiChoiceItems(allInstalledApps.map { it.second }.toTypedArray(), checked) { _, i, on -> checked[i] = on }
            .setPositiveButton("Save") { _, _ ->
                Prefs.setApproved(this, allInstalledApps.indices.filter { checked[it] }.map { allInstalledApps[it].first }.toSet())
                updateRedirectButtons()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun refresh() {
        NotificationBatcher.tickTransition(this)
        val vacation = Prefs.isVacationActive(this)
        val hol = Prefs.isHoliday(this)
        val cur = if (vacation) null else Schedule.current(this, hol)
        val bypassLeft = Prefs.bypassesRemainingThisWeek(this)

        val instantActive = Prefs.isInstantSessionActive(this)
        // Grey out Instant Focus if already in normal scheduled focus OR instant focus
        startInstantBtn.isEnabled = !instantActive && cur == null
        cancelInstantBtn.isEnabled = instantActive
        restoreBackupBtn.isEnabled = cur == null

        // The wording comes from FocusEngine, the same source the tile and the sections use.
        val st = FocusEngine.state(this)
        statusBadge.text = st.badge
        statusBadge.setTextColor(if (st.kind == FocusEngine.Kind.BYPASS) UiTheme.STATUS_WARN else UiTheme.accent(this))
        statusDetail.text = st.body + "\nDistractions blocked today: ${Prefs.blocksToday(this)}"
        when (st.kind) {
            FocusEngine.Kind.SCHEDULED -> {
                bypassBtn.visibility = View.VISIBLE
                bypassBtn.text = "Emergency Bypass ($bypassLeft/${Prefs.MAX_WEEKLY_BYPASSES} left this week)"
                bypassBtn.isEnabled = bypassLeft > 0
                relockBtn.visibility = View.GONE
            }
            FocusEngine.Kind.BYPASS -> {
                bypassBtn.visibility = View.GONE
                relockBtn.visibility = View.VISIBLE
            }
            else -> {
                bypassBtn.visibility = View.GONE
                relockBtn.visibility = View.GONE
            }
        }

        val strong = FocusAccessibilityService.connected
        val basic = usageOk() && overlayOk() && GuardService.running
        protectionText.text = when {
            strong && notifOk() -> "Protection: Strong (Accessibility active)"
            strong -> "Protection: Strong (turn on Notifications in Settings)"
            basic -> "Protection: Basic backup (enable Accessibility in Settings)"
            else -> "Protection: Not ready — open Settings to enable Accessibility"
        }

        dayText.text = "Today: " + when {
            vacation -> "Vacation (blocking paused)"
            !Prefs.isAnswered(this) -> "Not set yet (using School Day)"
            hol -> "Holiday"
            else -> "School Day"
        }
        val dayLocked = vacation || Prefs.isAnswered(this) || cur != null
        btnHoliday.isEnabled = !dayLocked
        btnSchool.isEnabled = !dayLocked
        UiTheme.stylePill(this, btnHoliday, if (Prefs.isAnswered(this) && hol) UiTheme.PillStyle.PRIMARY else UiTheme.PillStyle.SECONDARY)
        UiTheme.stylePill(this, btnSchool, if (Prefs.isAnswered(this) && !hol) UiTheme.PillStyle.PRIMARY else UiTheme.PillStyle.SECONDARY)

        // Home Stats + Recent Event Log Preview
        homeStatsText.text = Discipline.stateLine(this) + "\n\n" + Discipline.summary(this)
        val recent = EventLog.list(this).take(5)
        homeLogPreview.text = if (recent.isEmpty()) "No events logged yet." else recent.joinToString("\n")

        // Hide held count during focus; only show delivered count at break
        val delivCnt = NotificationBatcher.deliveredList(this).size
        navDigestBtn.text = if (!Prefs.inSession(this) && delivCnt > 0) {
            "Notification Digest ($delivCnt)"
        } else {
            "Notification Digest"
        }

        // Discipline page state (clean: check-in pills only)
        val winRunning = Discipline.isWindowRunning(this)
        val curSt = Discipline.currentStatus(this)
        discStateText.text = Discipline.stateLine(this)
        discLockNote.text = if (winRunning) {
            "Study window active — tap your status below."
        } else {
            "Session check-in unlocks automatically when a study window begins."
        }
        btnDesk.isEnabled = winRunning
        btnElse.isEnabled = winRunning
        btnNot.isEnabled = winRunning
        btnBreak.isEnabled = winRunning

        UiTheme.stylePill(this, btnDesk, if (winRunning && curSt == "DESK") UiTheme.PillStyle.PRIMARY else UiTheme.PillStyle.SECONDARY)
        UiTheme.stylePill(this, btnElse, if (winRunning && curSt == "ELSE") UiTheme.PillStyle.PRIMARY else UiTheme.PillStyle.SECONDARY)
        UiTheme.stylePill(this, btnNot, if (winRunning && curSt == "NOT") UiTheme.PillStyle.PRIMARY else UiTheme.PillStyle.SECONDARY)
        UiTheme.stylePill(this, btnBreak, if (winRunning && curSt == "BREAK") UiTheme.PillStyle.PRIMARY else UiTheme.PillStyle.SECONDARY)

        // Vacation page state
        val editableNow = cur == null && !instantActive
        val vs = Prefs.vacationStart(this)
        val ve = Prefs.vacationEnd(this)
        vacationStatusText.text = when {
            vacation -> "Active: ${Prefs.fmtYmd(vs)} – ${Prefs.fmtYmd(ve)} (nothing blocked)"
            Prefs.hasUpcomingOrActiveVacation(this) -> "Scheduled: ${Prefs.fmtYmd(vs)} – ${Prefs.fmtYmd(ve)}"
            else -> "No vacation scheduled"
        }
        vacationLockNote.text = if (editableNow) {
            "Break time — you can set or clear vacation dates."
        } else {
            "Locked during study hours — editable during break times."
        }
        btnSetVacation.isEnabled = editableNow
        btnClearVacation.isEnabled = editableNow && Prefs.hasUpcomingOrActiveVacation(this)

        timetableLockNote.text = if (editableNow) {
            "Break time — you can add, edit, or remove study windows."
        } else {
            "Locked during study hours — editable during break times."
        }
        appsLockNote.text = if (editableNow) {
            "Break time — check or uncheck apps to block during study windows."
        } else {
            "Locked during study hours — editable during break times."
        }
        if (lastScheduleEditable != editableNow) {
            rebuildTimetableList()
        }
        for (cb in boxes) cb.isEnabled = editableNow

        for ((b, label, ok) in perms) {
            b.text = (if (ok()) "OK  •  " else "FIX  •  ") + label
        }
    }

    override fun onResume() {
        super.onResume()
        GuardService.start(this)
        LockInTileService.requestUpdate(this)
        h.post(tick)
    }

    override fun onPause() {
        h.removeCallbacks(tick)
        super.onPause()
    }
}
