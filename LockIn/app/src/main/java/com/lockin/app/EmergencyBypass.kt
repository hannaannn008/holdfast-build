package com.lockin.app

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.view.Window
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * 5-question MCQ Emergency Bypass:
 * - Zero waiting timer
 * - Focuses on whether bypassing right now is genuinely essential
 * - Max 5 bypasses per week, each unlocking blocked apps for 30 minutes
 */
object EmergencyBypass {
    private data class Mcq(
        val prompt: String,
        val essentialOption: String,
        val nonEssentialOptions: List<String>
    )

    private val questions = listOf(
        Mcq(
            prompt = "Why do you need to bypass Holdfast right now?",
            essentialOption = "An urgent, time-sensitive task or essential study lookup",
            nonEssentialOptions = listOf(
                "Checking notifications or feeds just in case",
                "Taking an unplanned break because I feel bored",
                "Just an impulse — no specific task"
            )
        ),
        Mcq(
            prompt = "Can this wait until your current study window ends?",
            essentialOption = "No — waiting would cause a real problem or missed deadline",
            nonEssentialOptions = listOf(
                "Probably, I just want to check it right now",
                "Yes, it can easily wait until break time",
                "I haven't really thought about whether it can wait"
            )
        ),
        Mcq(
            prompt = "How will you use these 30 minutes once unlocked?",
            essentialOption = "Finish the exact task quickly and lock back in",
            nonEssentialOptions = listOf(
                "Do the task, then browse a little since it's unlocked",
                "Switch between blocked apps to unwind for a bit",
                "Keep blocked apps open while half-studying"
            )
        ),
        Mcq(
            prompt = "Is this genuinely worth one of your 5 weekly bypasses?",
            essentialOption = "Yes — this is a legitimate exception worth a weekly pass",
            nonEssentialOptions = listOf(
                "Probably not, I'm mostly avoiding tough study material",
                "Maybe, as long as I don't get sidetracked",
                "No, I should save my passes for a real emergency"
            )
        ),
        Mcq(
            prompt = "Will you tap Re-lock Now as soon as the essential task is done?",
            essentialOption = "Yes — I'll finish what's needed and resume Holdfast",
            nonEssentialOptions = listOf(
                "No, I plan to use the full 30 minutes anyway",
                "Only if nothing interesting catches my attention",
                "I'll decide later"
            )
        )
    )

    fun launch(activity: Activity, endsSession: Boolean = false, onUnlocked: () -> Unit) {
        val rem = Prefs.bypassesRemainingThisWeek(activity)
        if (!endsSession && rem <= 0) {
            Toast.makeText(
                activity,
                "Weekly limit reached (${Prefs.MAX_WEEKLY_BYPASSES}/week). Resets Monday.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setCancelable(true)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val card = UiTheme.card(activity, bg = UiTheme.SURFACE, stroke = UiTheme.STROKE).apply {
            setPadding(
                UiTheme.dp(activity, 22),
                UiTheme.dp(activity, 22),
                UiTheme.dp(activity, 22),
                UiTheme.dp(activity, 20)
            )
        }

        val progressText = UiTheme.bodyText(activity, "", secondary = true, sizeSp = 13f)
        val questionText = TextView(activity).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
            setTextColor(UiTheme.TEXT_PRIMARY)
            tag = "bold"
            typeface = UiTheme.typeface(activity, true)
            setLineSpacing(UiTheme.dp(activity, 3).toFloat(), 1.08f)
            setPadding(0, UiTheme.dp(activity, 8), 0, UiTheme.dp(activity, 14))
        }
        val optionsBox = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }

        val cancelBtn = UiTheme.pillButton(activity, "Stay Locked In", UiTheme.PillStyle.SECONDARY, compact = true) {
            dialog.dismiss()
        }

        card.addView(progressText)
        card.addView(questionText)
        card.addView(optionsBox)
        card.addView(cancelBtn, UiTheme.fullWidthLp(activity, topMarginDp = 16))

        val wrapper = ScrollView(activity).apply {
            addView(card)
            setPadding(UiTheme.dp(activity, 18), UiTheme.dp(activity, 18), UiTheme.dp(activity, 18), UiTheme.dp(activity, 18))
        }
        dialog.setContentView(wrapper)
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

        var idx = 0

        fun renderQuestion() {
            val q = questions[idx]
            progressText.text = if (endsSession) "End session early  •  Question ${idx + 1} of ${questions.size}"
                else "Emergency Bypass  •  Question ${idx + 1} of ${questions.size}  •  $rem left this week"
            questionText.text = q.prompt

            optionsBox.removeAllViews()
            val allOptions = (listOf(q.essentialOption to true) + q.nonEssentialOptions.map { it to false }).shuffled()

            for ((text, isEssential) in allOptions) {
                val btn = UiTheme.pillButton(activity, text, UiTheme.PillStyle.SECONDARY, compact = false) {
                    if (!isEssential) {
                        dialog.dismiss()
                        Toast.makeText(
                            activity,
                            "Bypass cancelled — no weekly pass used. Stay focused.",
                            Toast.LENGTH_LONG
                        ).show()
                    } else if (idx + 1 < questions.size) {
                        idx++
                        card.animate().alpha(0f).setDuration(110L).withEndAction {
                            renderQuestion()
                            card.translationY = UiTheme.dp(activity, 8).toFloat()
                            card.animate()
                                .alpha(1f)
                                .translationY(0f)
                                .setDuration(190L)
                                .setInterpolator(DecelerateInterpolator())
                                .start()
                        }.start()
                    } else {
                        dialog.dismiss()
                        if (endsSession) {
                            onUnlocked()
                        } else if (Prefs.activateBypass(activity)) {
                            EventLog.add(activity, "Emergency bypass unlocked (30 min)")
                            Toast.makeText(
                                activity,
                                "Unlocked for 30 minutes (${Prefs.bypassesRemainingThisWeek(activity)}/${Prefs.MAX_WEEKLY_BYPASSES} left this week).",
                                Toast.LENGTH_LONG
                            ).show()
                            onUnlocked()
                        }
                    }
                }.apply {
                    gravity = Gravity.START or Gravity.CENTER_VERTICAL
                    textAlignment = TextView.TEXT_ALIGNMENT_VIEW_START
                    setPadding(
                        UiTheme.dp(activity, 18),
                        UiTheme.dp(activity, 13),
                        UiTheme.dp(activity, 18),
                        UiTheme.dp(activity, 13)
                    )
                }
                optionsBox.addView(btn, UiTheme.fullWidthLp(activity, topMarginDp = 10))
            }
        }

        renderQuestion()
        dialog.show()
    }
}
