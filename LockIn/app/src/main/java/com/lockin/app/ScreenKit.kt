package com.lockin.app

import android.app.Activity
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * Base for the Holdfast-styled full screens (AI Focus Control, Distraction tracking).
 * Builds the dark page, a back button and a title, and rebuilds itself when it comes back to the front.
 * Subclasses fill [box] inside [build].
 */
abstract class HoldfastScreen(private val heading: String) : Activity() {
    protected lateinit var box: LinearLayout
    private var scroll: ScrollView? = null
    private var firstResume = true

    protected fun dp(v: Int) = UiTheme.dp(this, v)

    protected abstract fun build()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        title = heading
        window.statusBarColor = UiTheme.BG
        window.navigationBarColor = UiTheme.BG
        render()
    }

    override fun onResume() {
        super.onResume()
        if (firstResume) firstResume = false else render()
    }

    protected fun render() {
        val keepY = scroll?.scrollY ?: 0
        box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(36))
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(18))
        }
        bar.addView(UiTheme.iconButton(this, R.drawable.ic_back_arrow, "Back") { finish() })
        bar.addView(TextView(this).apply {
            text = heading
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 23f)
            setTextColor(UiTheme.TEXT_PRIMARY)
            tag = "bold"
            typeface = UiTheme.typeface(this@HoldfastScreen, true)
            setPadding(dp(14), 0, 0, 0)
        })
        box.addView(bar)
        build()

        val sv = ScrollView(this).apply {
            setBackgroundColor(UiTheme.BG)
            isVerticalScrollBarEnabled = false
            fitsSystemWindows = true
        }
        val width = minOf(resources.displayMetrics.widthPixels, dp(640))
        sv.addView(box, FrameLayout.LayoutParams(width, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL))
        scroll = sv
        setContentView(sv)
        if (keepY > 0) sv.post { sv.scrollTo(0, keepY) }
    }

    /** A new dark card in the page, with an optional heading. */
    protected fun card(heading: String? = null): LinearLayout {
        val c = UiTheme.card(this)
        if (heading != null) c.addView(UiTheme.sectionTitle(this, heading))
        box.addView(c)
        return c
    }

    protected fun text(parent: LinearLayout, value: String, secondary: Boolean = true, size: Float = 14f): TextView {
        val t = UiTheme.bodyText(this, value, secondary, size)
        parent.addView(t)
        return t
    }

    /** A text line that can be tapped. */
    protected fun line(parent: LinearLayout, value: String, click: () -> Unit): TextView {
        val t = UiTheme.bodyText(this, value, false, 14f)
        t.setPadding(0, dp(9), 0, dp(9))
        t.setOnClickListener { click() }
        parent.addView(t)
        return t
    }

    protected fun button(
        parent: LinearLayout,
        label: String,
        style: UiTheme.PillStyle = UiTheme.PillStyle.SECONDARY,
        onClick: () -> Unit
    ): Button {
        val b = UiTheme.pillButton(this, label, style, false, onClick)
        parent.addView(b, UiTheme.fullWidthLp(this, 10))
        return b
    }

    protected fun chart(
        parent: LinearLayout, values: List<Float>, labels: List<String>,
        mode: ChartView.Mode, pick: (Int) -> Unit
    ) {
        val v = ChartView(this)
        v.set(values, labels, mode)
        v.onPick = pick
        parent.addView(v, LinearLayout.LayoutParams(-1, dp(150)).apply { topMargin = dp(6); bottomMargin = dp(6) })
    }

    protected fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
}
