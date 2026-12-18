package com.lockin.app

/**
 * Built-in release history for LockIn (newest first).
 * Shown inside Settings -> Changelog and automatically updated with each release.
 */
object Changelog {
    data class Release(
        val version: String,
        val headline: String,
        val notes: List<String>
    )

    const val LATEST_VERSION = "v2.0"

    val releases = listOf(
        Release(
            version = "v2.0",
            headline = "Complete",
            notes = listOf(
                "Focus timer: presets, pause and resume, progress ring, summaries, sound and a finish notification.",
                "Mission Manager: daily and weekly targets, achievements, XP and levels.",
                "SQLite database (holdfast.db) for timer history and achievements, versioned and in backups."
            )
        ),
        Release(
            version = "v1.14",
            headline = "Music Pass and Your Timetable",
            notes = listOf(
                "Spotify keeps playing during study; Holdfast never stops the music.",
                "Opening Spotify is limited per visit and per day, with a 3 minute pause after an over-long visit.",
                "Screens that look like video are blocked.",
                "Timetables set to your exact times for School Day and Holiday."
            )
        ),
        Release(
            version = "v1.13",
            headline = "AI Focus Control and Distraction Tracking",
            notes = listOf(
                "AI Focus Control (off until you switch it on): AI app manager, one shared daily budget, session limits, per-app limits.",
                "Opening an AI app asks for an objective and a length first. Mid-session check-in, warnings, and a cooldown after a session.",
                "Loosening AI limits is locked during focus sessions, cooldowns and once the budget is used.",
                "AI report with charts, recent sessions and a share button.",
                "Distraction tracking: every blocked attempt is recorded with time, app, what was running, repeats and what you did next.",
                "Distraction report: busiest hour and weekday, bursts, persistent tries, per-app detail, charts and a share button.",
                "Home status card now takes its wording from the focus engine, so it matches the tile and the sections.",
                "Backups include AI settings and attempt records.",
                "Block screen now says Holdfast instead of LockIn."
            )
        ),
        Release(
            version = "v1.12",
            headline = "Finishing Started Work",
            notes = listOf(
                "Focus profiles have start, end, early-end, notification and AI policies.",
                "One engine now starts, ends and describes every session, including the tile.",
                "Service health, a 15-minute watchdog and protection-lapse alerts.",
                "Repeated attempts to open a blocked app are detected and logged.",
                "Missed sessions, AI app patterns, mission deadlines and priorities.",
                "Redistribute missions over 7 days, saved only after you confirm.",
                "Charts, distraction trend, session consistency, approved-app history and a weekly report.",
                "Statistics are included in backups.",
                "WhatsApp call screen can stay open while WhatsApp is blocked.",
                "System shows service, schedule, storage and backup status.",
                "Limitations screen, and optional Device Owner mode (untested)."
            )
        ),
        Release(
            version = "v1.11",
            headline = "Notification Exceptions",
            notes = listOf(
                "Chosen WhatsApp contacts and emergency notifications are never held.",
                "Digest grouped by app."
            )
        ),
        Release(
            version = "v1.10",
            headline = "Analytics & Intelligence",
            notes = listOf(
                "Offline analytics, patterns, planner suggestions and assistant."
            )
        ),
        Release(
            version = "v1.9",
            headline = "Command Centre",
            notes = listOf(
                "Navy and cyan theme, six-section navigation and system health."
            )
        ),
        Release(
            version = "v1.8",
            headline = "Revision Missions",
            notes = listOf(
                "Removed Exam Mode.",
                "Added a revision mission list."
            )
        ),
        Release(
            version = "v1.7",
            headline = "Lock Identity & Exam Review",
            notes = listOf(
                "New padlock-and-book logo and unlocking animation.",
                "Exam countdown notification and saved post-exam reviews."
            )
        ),
        Release(
            version = "v1.6",
            headline = "New Identity",
            notes = listOf(
                "New app logo, notification icon and opening animation."
            )
        ),
        Release(
            version = "v1.5",
            headline = "Focus Profiles",
            notes = listOf(
                "Four profiles with their own duration, blocked and allowed apps."
            )
        ),
        Release(
            version = "v1.4",
            headline = "Focus Engine",
            notes = listOf(
                "Blocking decisions now come from one focus engine.",
                "Fixed the settings guard not recognising the Holdfast name."
            )
        ),
        Release(
            version = "v1.3.2",
            headline = "Protected Morning Alarm",
            notes = listOf(
                "Morning question follows the protected clock.",
                "Clock events record whether a focus session was running."
            )
        ),
        Release(
            version = "v1.3.1",
            headline = "Clock Warnings",
            notes = listOf(
                "Added clock and time zone warning notifications.",
                "Event history uses the protected clock."
            )
        ),
        Release(
            version = "v1.3",
            headline = "Holdfast & Clock Protection",
            notes = listOf(
                "Renamed LockIn to Holdfast.",
                "Schedules, sessions and bypass limits now resist manual clock and time zone changes."
            )
        ),
        Release(
            version = "v1.2.1",
            headline = "Day Mode Lock",
            notes = listOf(
                "Locked both School Day and Holiday buttons for the entire day once selected (in-app or via the morning notification)."
            )
        ),
        Release(
            version = "v1.2",
            headline = "Polish, Hue Shift, 20 Fonts & Digest Controls",
            notes = listOf(
                "Vacation guard on morning prompt: never asks School Day / Holiday during vacation days.",
                "Added Random Preset button and ultra-slow Gradual Hue Shift toggle inside Accent Theme.",
                "Changed \"Go study, you distracted!\" from a status-bar notification to a bottom-screen pill alert.",
                "Notification Digest now auto-removes an item when tapped to open its app, plus a minus (−) icon to dismiss individual items.",
                "Hidden held-notification counts during active study sessions; counts appear only at break time.",
                "Upgraded intro splash and \"You are distracted!\" block card animations with a live 5s drain bar.",
                "Added 13 classic web & editorial fonts (Inter, Inter Display, Calibri, Arial, Cambria, Bookman, Noto Display, DejaVu, Mono — 20 total).",
                "Preserved main screen scroll position when returning from dedicated sub-pages.",
                "Replaced Back and Settings text buttons with clean minimalist vector icon buttons.",
                "Disabled Instant Focus while a normal scheduled focus session is already active.",
                "Removed Pause, Resume, and End Tracking buttons from Study Discipline.",
                "Hardened .json Backup & Restore for strict backwards compatibility across versions.",
                "Added this in-app Changelog viewer at the bottom of Settings."
            )
        ),
        Release(
            version = "v1.1",
            headline = "Quiet Study Windows",
            notes = listOf(
                "Removed 5-minute check-in reminders, \"HEY! YOU ARE IN STUDY HALL.\" nudges, and 5m/10m/20m idle reminders."
            )
        ),
        Release(
            version = "v1.0",
            headline = "Notification Batching & Digest",
            notes = listOf(
                "Added FocusNotificationListener to intercept blocked-app notifications during study sessions.",
                "Delivered all held notifications together in a single break-time summary and dedicated Digest screen."
            )
        ),
        Release(
            version = "v0.9",
            headline = "Splash Fix, Non-Silent Alerts & 5s Redirect",
            notes = listOf(
                "Fixed splash \"LockIn\" wordmark clipping across fonts.",
                "Upgraded notification channels to non-silent high importance with sound and vibration.",
                "Shortened block card auto-redirect countdown from 10s to 5s.",
                "Added inline School Day / Holiday action buttons directly on the morning notification."
            )
        ),
        Release(
            version = "v0.8",
            headline = "Instant Focus, JSON Backup & Block Card Animation",
            notes = listOf(
                "Added Instant Focus (start + 1-click cancel) on the main screen; scheduled windows stay locked.",
                "Added full .json Backup & Restore inside Settings.",
                "Added animated \"You are distracted!\" headline on the block card."
            )
        ),
        Release(
            version = "v0.7",
            headline = "Multi-Screen Redesign, Event Log & Sans-Serif Fonts",
            notes = listOf(
                "Fixed repeated homescreen kicks by removing GLOBAL_ACTION_HOME and ignoring SystemUI.",
                "Fixed unresponsive Study Discipline buttons outside active windows.",
                "Moved Timetable, Blocked Apps, Discipline, Vacation, Event Log, and Settings into dedicated pages.",
                "Added persistent 100-entry Event Log, sans-serif fonts, and 16 matte theme presets."
            )
        ),
        Release(
            version = "v0.6",
            headline = "Quick Settings Tile, Vacation Mode & Full-Screen Block Card",
            notes = listOf(
                "Added Android Quick Settings tile showing live lock status.",
                "Added break-time-only Vacation Mode date range.",
                "Added search and All / Blocked / Unblocked filters for apps.",
                "Added calm full-screen BlockActivity with study-app auto-redirect."
            )
        ),
        Release(
            version = "v0.5",
            headline = "Clean Notifications & Dynamic Accent Theme",
            notes = listOf(
                "Removed persistent always-on foreground control notification.",
                "Added custom monochrome lock notification icon and Break Time alerts.",
                "Added in-app Accent Theme picker with presets and custom Hue/Saturation/Brightness sliders."
            )
        ),
        Release(
            version = "v0.4",
            headline = "Matte Dark Serif UI, Adjustable Timetables & 5-MCQ Bypass",
            notes = listOf(
                "Added minimalist geometric lock launcher icon and 2-second opening animation.",
                "Redesigned UI with matte dark cards, rounded pill buttons, and bundled serif fonts.",
                "Made School Day and Holiday timetables editable during break times only.",
                "Built zero-wait 5-question MCQ Emergency Bypass (5 per week, 30-minute unlock)."
            )
        ),
        Release(
            version = "v0.3",
            headline = "LockIn Rebrand & Baseline",
            notes = listOf(
                "Renamed project and package ID from Nexora Focus Lock to LockIn (com.lockin.app).",
                "Core Accessibility app blocker, daily schedule engine, and discipline stats."
            )
        )
    )
}
