package com.lockin.app

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.app.Activity
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * Calm matte-dark full-screen block card displayed immediately over a blocked app.
 * Choreographed "You are distracted!" animation + smooth 5-second draining bar.
 * When redirecting after 5s, shows a bottom-screen pill alert ("Go study, you distracted!")
 * instead of a status-bar notification. Never kicks to homescreen.
 */
class BlockActivity : Activity() {
    companion object {
        @Volatile var isVisible = false
    }

    private val h = Handler(Looper.getMainLooper())
    private var secondsLeft = 5
    private var countdownView: TextView? = null
    private var progressFill: View? = null
    private var progressAnim: ObjectAnimator? = null
    private var redirected = false

    private lateinit var cardView: LinearLayout
    private lateinit var pulseDot: View
    private lateinit var distractedTitle: TextView
    private lateinit var accentRule: View
    private lateinit var detailsGroup: LinearLayout

    private val countdownTick = object : Runnable {
        override fun run() {
            if (isFinishing || redirected) return
            if (secondsLeft <= 0) {
                redirected = true
                Toast.makeText(applicationContext, "Go study, you distracted!", Toast.LENGTH_LONG).show()
                Attempts.setOutcome(this@BlockActivity, "auto")
                EventLog.add(this@BlockActivity, "Auto-redirected to ${studyAppLabel()} after 5s")
                launchStudyApp()
                return
            }
            val appName = studyAppLabel()
            countdownView?.text = "Opening $appName in ${secondsLeft}s..."
            secondsLeft--
            h.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = UiTheme.BG
        window.navigationBarColor = UiTheme.BG

        val blockedPkg = intent.getStringExtra("blocked_pkg")
        val tamper = intent.getBooleanExtra("tamper", false)
        val aiReason = intent.getStringExtra("ai_reason")
        if (!blockedPkg.isNullOrEmpty()) {
            Blocker.kill(this, blockedPkg)
        }

        val frame = FrameLayout(this).apply {
            setBackgroundColor(UiTheme.BG)
            setPadding(
                UiTheme.dp(this@BlockActivity, 24), UiTheme.dp(this@BlockActivity, 24),
                UiTheme.dp(this@BlockActivity, 24), UiTheme.dp(this@BlockActivity, 24)
            )
        }

        cardView = UiTheme.card(this, bg = UiTheme.SURFACE, stroke = UiTheme.STROKE).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(
                UiTheme.dp(this@BlockActivity, 26),
                UiTheme.dp(this@BlockActivity, 30),
                UiTheme.dp(this@BlockActivity, 26),
                UiTheme.dp(this@BlockActivity, 28)
            )
        }

        val acc = UiTheme.accent(this)

        pulseDot = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(acc)
            }
            val sz = UiTheme.dp(this@BlockActivity, 10)
            layoutParams = LinearLayout.LayoutParams(sz, sz).apply {
                bottomMargin = UiTheme.dp(this@BlockActivity, 10)
            }
        }

        val eyebrow = UiTheme.bodyText(this, if (aiReason != null) "HOLDFAST  •  AI FOCUS CONTROL" else "HOLDFAST  •  STUDY SESSION", secondary = true, sizeSp = 12f).apply {
            letterSpacing = 0.12f
            gravity = Gravity.CENTER
            setTextColor(acc)
        }

        distractedTitle = TextView(this).apply {
            text = if (tamper) "Settings Locked" else if (aiReason != null) "AI limit" else "You are distracted!"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 29f)
            setTextColor(UiTheme.TEXT_PRIMARY)
            tag = "bold"
            typeface = UiTheme.typeface(this@BlockActivity, true)
            gravity = Gravity.CENTER
            setPadding(
                UiTheme.dp(this@BlockActivity, 12),
                UiTheme.dp(this@BlockActivity, 10),
                UiTheme.dp(this@BlockActivity, 12),
                UiTheme.dp(this@BlockActivity, 10)
            )
        }

        accentRule = View(this).apply {
            setBackgroundColor(acc)
            layoutParams = LinearLayout.LayoutParams(UiTheme.dp(this@BlockActivity, 92), UiTheme.dp(this@BlockActivity, 2)).apply {
                bottomMargin = UiTheme.dp(this@BlockActivity, 14)
            }
        }

        detailsGroup = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val cur = Schedule.current(this, Prefs.isHoliday(this))
        val untilLine = when {
            Prefs.isInstantSessionActive(this) ->
                "Instant Focus active  (${Prefs.instantRemainingMinutes(this)}m left)"
            cur != null -> {
                val left = cur.second - Schedule.minutesNow()
                "Locked until ${Schedule.fmt(cur.second)}  (${left / 60}h ${left % 60}m left)"
            }
            else -> "Study session active"
        }
        val subtitle = UiTheme.bodyText(this, aiReason ?: untilLine, secondary = true, sizeSp = 15f).apply {
            gravity = Gravity.CENTER
        }

        val mission = Discipline.currentMission(this)
        val missionView = UiTheme.bodyText(
            this,
            if (aiReason != null) "Step away from AI and return to your study desk."
            else if (mission.isNotEmpty()) "Mission: $mission" else "Return to your study desk.",
            secondary = false,
            sizeSp = 15.5f
        ).apply {
            gravity = Gravity.CENTER
            setPadding(0, UiTheme.dp(this@BlockActivity, 14), 0, UiTheme.dp(this@BlockActivity, 8))
        }

        detailsGroup.addView(subtitle)
        detailsGroup.addView(missionView)

        if (Prefs.autoRedirectEnabled(this)) {
            countdownView = UiTheme.bodyText(this, "", secondary = true, sizeSp = 13.5f).apply {
                gravity = Gravity.CENTER
                setTextColor(acc)
                setPadding(0, UiTheme.dp(this@BlockActivity, 12), 0, UiTheme.dp(this@BlockActivity, 6))
            }
            detailsGroup.addView(countdownView)

            // Smooth 5-second draining bar
            val track = FrameLayout(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    setColor(UiTheme.SURFACE_ALT)
                    cornerRadius = UiTheme.dp(this@BlockActivity, 99).toFloat()
                }
                layoutParams = LinearLayout.LayoutParams(
                    UiTheme.dp(this@BlockActivity, 180),
                    UiTheme.dp(this@BlockActivity, 4)
                )
            }
            progressFill = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    setColor(acc)
                    cornerRadius = UiTheme.dp(this@BlockActivity, 99).toFloat()
                }
                pivotX = 0f
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            }
            track.addView(progressFill)
            detailsGroup.addView(track)
        }

        val studyBtn = UiTheme.pillButton(this, "Return to ${studyAppLabel()}", UiTheme.PillStyle.PRIMARY) {
            redirected = true
            h.removeCallbacks(countdownTick)
            progressAnim?.cancel()
            Attempts.setOutcome(this, "returned")
            launchStudyApp()
        }
        val openLockInBtn = UiTheme.pillButton(this, "Open Holdfast", UiTheme.PillStyle.SECONDARY) {
            redirected = true
            h.removeCallbacks(countdownTick)
            progressAnim?.cancel()
            Attempts.setOutcome(this, "holdfast")
            openLockIn()
        }

        detailsGroup.addView(studyBtn, UiTheme.fullWidthLp(this, topMarginDp = 22))
        detailsGroup.addView(openLockInBtn, UiTheme.fullWidthLp(this, topMarginDp = 10))

        cardView.addView(pulseDot)
        cardView.addView(eyebrow)
        cardView.addView(distractedTitle)
        cardView.addView(accentRule)
        cardView.addView(detailsGroup)

        frame.addView(
            cardView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        )
        setContentView(frame)

        playDistractedAnimation()
        startRedirectTimer()
    }

    private fun startRedirectTimer() {
        if (!Prefs.autoRedirectEnabled(this)) return
        redirected = false
        secondsLeft = 5
        h.removeCallbacks(countdownTick)
        h.post(countdownTick)

        progressAnim?.cancel()
        progressFill?.let { fill ->
            fill.scaleX = 1f
            progressAnim = ObjectAnimator.ofFloat(fill, View.SCALE_X, 1f, 0f).apply {
                duration = 5000L
                interpolator = LinearInterpolator()
                start()
            }
        }
    }

    private fun playDistractedAnimation() {
        // Card smooth rise & scale-in
        cardView.alpha = 0f
        cardView.scaleX = 0.92f
        cardView.scaleY = 0.92f
        cardView.translationY = UiTheme.dp(this, 22).toFloat()
        cardView.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .translationY(0f)
            .setDuration(280L)
            .setInterpolator(DecelerateInterpolator(1.5f))
            .start()

        // Gentle breathing pulse on accent dot
        AnimatorSet().apply {
            playTogether(
                ObjectAnimator.ofFloat(pulseDot, View.SCALE_X, 0.7f, 1.25f, 1f),
                ObjectAnimator.ofFloat(pulseDot, View.SCALE_Y, 0.7f, 1.25f, 1f),
                ObjectAnimator.ofFloat(pulseDot, View.ALPHA, 0f, 1f)
            )
            duration = 460L
            interpolator = DecelerateInterpolator()
            start()
        }

        // "You are distracted!" pop-in + refined 2-beat horizontal shake
        distractedTitle.alpha = 0f
        distractedTitle.scaleX = 0.84f
        distractedTitle.scaleY = 0.84f
        distractedTitle.translationY = UiTheme.dp(this, 12).toFloat()

        val popIn = AnimatorSet().apply {
            playTogether(
                ObjectAnimator.ofFloat(distractedTitle, View.ALPHA, 0f, 1f),
                ObjectAnimator.ofFloat(distractedTitle, View.SCALE_X, 0.84f, 1f),
                ObjectAnimator.ofFloat(distractedTitle, View.SCALE_Y, 0.84f, 1f),
                ObjectAnimator.ofFloat(distractedTitle, View.TRANSLATION_Y, UiTheme.dp(this@BlockActivity, 12).toFloat(), 0f)
            )
            duration = 320L
            interpolator = OvershootInterpolator(1.3f)
        }
        val d = UiTheme.dp(this, 8).toFloat()
        val nudgeShake = ObjectAnimator.ofFloat(
            distractedTitle, View.TRANSLATION_X,
            0f, -d, d, -d * 0.55f, d * 0.55f, -d * 0.2f, 0f
        ).apply {
            duration = 400L
            interpolator = DecelerateInterpolator()
        }
        AnimatorSet().apply {
            playSequentially(popIn, nudgeShake)
            startDelay = 100L
            start()
        }

        // Expanding accent hairline
        accentRule.scaleX = 0f
        accentRule.alpha = 0f
        accentRule.animate()
            .scaleX(1f)
            .alpha(0.92f)
            .setStartDelay(240L)
            .setDuration(340L)
            .setInterpolator(DecelerateInterpolator())
            .start()

        // Details & buttons smooth fade-up
        detailsGroup.alpha = 0f
        detailsGroup.translationY = UiTheme.dp(this, 14).toFloat()
        detailsGroup.animate()
            .alpha(1f)
            .translationY(0f)
            .setStartDelay(280L)
            .setDuration(320L)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    override fun onResume() {
        super.onResume()
        isVisible = true
    }

    override fun onPause() {
        isVisible = false
        h.removeCallbacks(countdownTick)
        progressAnim?.cancel()
        super.onPause()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        val blockedPkg = intent?.getStringExtra("blocked_pkg")
        if (!blockedPkg.isNullOrEmpty()) Blocker.kill(this, blockedPkg)
        playDistractedAnimation()
        startRedirectTimer()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        redirected = true
        h.removeCallbacks(countdownTick)
        progressAnim?.cancel()
        Attempts.setOutcome(this, "holdfast")
        openLockIn()
    }

    private fun studyAppLabel(): String {
        val pkg = Prefs.resolveStudyAppPkg(this) ?: return "Study App"
        return try {
            val ai = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(ai).toString()
        } catch (_: Exception) {
            "Study App"
        }
    }

    private fun launchStudyApp() {
        val pkg = Prefs.resolveStudyAppPkg(this)
        val launch = if (pkg != null) packageManager.getLaunchIntentForPackage(pkg) else null
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            try {
                startActivity(launch)
            } catch (_: Exception) {
                openLockIn()
            }
        } else {
            openLockIn()
        }
        finish()
        overridePendingTransition(0, 0)
    }

    private fun openLockIn() {
        try {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            )
        } catch (_: Exception) { }
        finish()
        overridePendingTransition(0, 0)
    }
}
