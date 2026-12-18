package com.lockin.app

import android.animation.LayoutTransition
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.animation.DecelerateInterpolator
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import kotlin.random.Random

/**
 * Minimalistic matte-dark design system with 20 classic web & editorial fonts,
 * dynamic accent color theming (16 presets, Random Preset, custom HSV picker,
 * and ultra-slow Gradual Hue Shift), fully rounded pill & icon buttons, and smooth animations.
 */
object UiTheme {
    const val BG = 0xFF0B1220.toInt()
    const val SURFACE = 0xFF111A2C.toInt()
    const val SURFACE_ALT = 0xFF17233A.toInt()
    const val STROKE = 0xFF28415F.toInt()
    const val STROKE_SOFT = 0xFF1F334D.toInt()

    const val TEXT_PRIMARY = 0xFFF4F8FC.toInt()
    const val TEXT_SECONDARY = 0xFFA7B7CC.toInt()
    const val TEXT_TERTIARY = 0xFF6F829E.toInt()

    const val BTN_SECONDARY_BG = 0xFF16243B.toInt()
    const val BTN_SECONDARY_STROKE = 0xFF2C4A6B.toInt()
    const val BTN_SECONDARY_FG = 0xFFE6F4FF.toInt()

    const val BTN_DISABLED_BG = 0xFF101827.toInt()
    const val BTN_DISABLED_FG = 0xFF4C5B73.toInt()

    const val BTN_DANGER_BG = 0xFF281A1A.toInt()
    const val BTN_DANGER_STROKE = 0xFF472C2C.toInt()
    const val BTN_DANGER_FG = 0xFFE6C8C8.toInt()

    const val STATUS_WARN = 0xFFC7A876.toInt()

    data class AccentPreset(val name: String, val color: Int)

    val accentPresets = listOf(
        AccentPreset("Sage Green", 0xFF7FA37C.toInt()),
        AccentPreset("Forest", 0xFF4E7A5B.toInt()),
        AccentPreset("Olive Moss", 0xFF8A9462.toInt()),
        AccentPreset("Pine Teal", 0xFF568783.toInt()),
        AccentPreset("Warm Ivory", 0xFFE6E1D8.toInt()),
        AccentPreset("Sandstone", 0xFFC8B89D.toInt()),
        AccentPreset("Amber Ochre", 0xFFC4A26E.toInt()),
        AccentPreset("Copper Clay", 0xFFB97B56.toInt()),
        AccentPreset("Terracotta", 0xFFB87868.toInt()),
        AccentPreset("Dusty Rose", 0xFFB07E87.toInt()),
        AccentPreset("Burgundy", 0xFF8C4E56.toInt()),
        AccentPreset("Muted Plum", 0xFF9C7D99.toInt()),
        AccentPreset("Lavender Ash", 0xFF8E84A8.toInt()),
        AccentPreset("Slate Blue", 0xFF7794B0.toInt()),
        AccentPreset("Nordic Blue", 0xFF597594.toInt()),
        AccentPreset("Steel", 0xFF8E959B.toInt())
    )

    data class FontChoice(
        val key: String,
        val label: String,
        val regularAsset: String,
        val boldAsset: String,
        val category: String
    )

    // 20 classic web & editorial fonts (9 Serif, 10 Sans-Serif, 1 Monospace)
    val fonts = listOf(
        // Serif
        FontChoice("times", "Times (Nimbus Roman)", "fonts/nimbus_roman_regular.otf", "fonts/nimbus_roman_bold.otf", "Serif"),
        FontChoice("palatino", "Palatino", "fonts/palatino_regular.otf", "fonts/palatino_bold.otf", "Serif"),
        FontChoice("century", "Century Schoolbook", "fonts/century_regular.otf", "fonts/century_bold.otf", "Serif"),
        FontChoice("noto", "Noto Serif", "fonts/noto_serif_regular.ttf", "fonts/noto_serif_bold.ttf", "Serif"),
        FontChoice("caladea", "Cambria (Caladea)", "fonts/caladea_regular.ttf", "fonts/caladea_bold.ttf", "Serif"),
        FontChoice("bookman", "Bookman", "fonts/bookman_regular.otf", "fonts/bookman_bold.otf", "Serif"),
        FontChoice("liberationserif", "Liberation Serif", "fonts/liberation_serif_regular.ttf", "fonts/liberation_serif_bold.ttf", "Serif"),
        FontChoice("notoserifdisplay", "Noto Serif Display", "fonts/noto_serif_display_regular.ttf", "fonts/noto_serif_display_bold.ttf", "Serif"),
        FontChoice("dejavuserif", "DejaVu Serif", "fonts/dejavu_serif_regular.ttf", "fonts/dejavu_serif_bold.ttf", "Serif"),
        // Sans-Serif
        FontChoice("inter", "Inter", "fonts/inter_regular.otf", "fonts/inter_bold.otf", "Sans-Serif"),
        FontChoice("interdisplay", "Inter Display", "fonts/inter_display_regular.otf", "fonts/inter_display_bold.otf", "Sans-Serif"),
        FontChoice("helvetica", "Helvetica (Nimbus Sans)", "fonts/nimbus_sans_regular.otf", "fonts/nimbus_sans_bold.otf", "Sans-Serif"),
        FontChoice("carlito", "Calibri (Carlito)", "fonts/carlito_regular.ttf", "fonts/carlito_bold.ttf", "Sans-Serif"),
        FontChoice("liberationsans", "Arial (Liberation Sans)", "fonts/liberation_sans_regular.ttf", "fonts/liberation_sans_bold.ttf", "Sans-Serif"),
        FontChoice("notosans", "Noto Sans", "fonts/noto_sans_regular.ttf", "fonts/noto_sans_bold.ttf", "Sans-Serif"),
        FontChoice("notosansdisplay", "Noto Sans Display", "fonts/noto_sans_display_regular.ttf", "fonts/noto_sans_display_bold.ttf", "Sans-Serif"),
        FontChoice("dejavusans", "DejaVu Sans", "fonts/dejavu_sans_regular.ttf", "fonts/dejavu_sans_bold.ttf", "Sans-Serif"),
        FontChoice("nimbusnarrow", "Helvetica Condensed", "fonts/nimbus_narrow_regular.otf", "fonts/nimbus_narrow_bold.otf", "Sans-Serif"),
        FontChoice("systemsans", "System Sans (Roboto)", "", "", "Sans-Serif"),
        // Monospace
        FontChoice("notomono", "Noto Sans Mono", "fonts/noto_mono_regular.ttf", "fonts/noto_mono_bold.ttf", "Monospace")
    )

    private val cache = HashMap<String, Typeface>()

    fun dp(c: Context, v: Int): Int = (v * c.resources.displayMetrics.density).toInt()

    /**
     * Returns current accent color. When Gradual Hue Shift is enabled,
     * smoothly rotates hue across 360° over 24 minutes (~1° every 4 seconds)
     * so the change is imperceptibly slow and calm.
     */
    fun accent(c: Context): Int {
        val base = Prefs.accentColor(c)
        if (!Prefs.hueShiftEnabled(c)) return base
        val hsv = FloatArray(3)
        Color.colorToHSV(base, hsv)
        val cycleMs = 24L * 60L * 1000L // 24 minutes per full hue cycle
        val offsetDeg = ((System.currentTimeMillis() % cycleMs).toFloat() / cycleMs.toFloat()) * 360f
        hsv[0] = (hsv[0] + offsetDeg) % 360f
        if (hsv[1] < 0.25f) hsv[1] = 0.28f // keep subtle matte tint even if base was ivory/gray
        return Color.HSVToColor(hsv)
    }

    fun accentInk(color: Int): Int {
        val r = Color.red(color) / 255.0
        val g = Color.green(color) / 255.0
        val b = Color.blue(color) / 255.0
        val lum = 0.299 * r + 0.587 * g + 0.114 * b
        return if (lum > 0.52) 0xFF111111.toInt() else 0xFFF5F3EE.toInt()
    }

    fun hexOf(color: Int): String = String.format("#%06X", 0xFFFFFF and color)

    fun currentFont(c: Context): FontChoice {
        val k = Prefs.fontKey(c)
        return fonts.firstOrNull { it.key == k } ?: fonts.first()
    }

    fun typeface(c: Context, bold: Boolean = false): Typeface {
        val f = currentFont(c)
        val path = if (bold) f.boldAsset else f.regularAsset
        if (path.isEmpty()) {
            return Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }
        return cache.getOrPut(path) {
            try {
                Typeface.createFromAsset(c.assets, path)
            } catch (_: Exception) {
                val base = when (f.category) {
                    "Sans-Serif" -> Typeface.SANS_SERIF
                    "Monospace" -> Typeface.MONOSPACE
                    else -> Typeface.SERIF
                }
                Typeface.create(base, if (bold) Typeface.BOLD else Typeface.NORMAL)
            }
        }
    }

    fun applyFontTree(c: Context, view: View) {
        if (view is TextView) {
            val isBold = view.tag == "bold" || (view.typeface?.isBold == true)
            view.typeface = typeface(c, isBold)
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) applyFontTree(c, view.getChildAt(i))
        }
    }

    fun smoothLayoutTransition(): LayoutTransition = LayoutTransition().apply {
        enableTransitionType(LayoutTransition.CHANGING)
        setDuration(240L)
        setInterpolator(LayoutTransition.CHANGING, DecelerateInterpolator())
    }

    fun cardDrawable(c: Context, bg: Int = SURFACE, stroke: Int = STROKE_SOFT, radiusDp: Int = 22): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(bg)
            cornerRadius = dp(c, radiusDp).toFloat()
            setStroke(dp(c, 1), stroke)
        }

    fun card(c: Context, bg: Int = SURFACE, stroke: Int = STROKE_SOFT): LinearLayout =
        LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            background = cardDrawable(c, bg, stroke, 22)
            setPadding(dp(c, 20), dp(c, 18), dp(c, 20), dp(c, 18))
            layoutTransition = smoothLayoutTransition()
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(c, 16)
            }
        }

    fun sectionTitle(c: Context, text: String): TextView = TextView(c).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
        setTextColor(TEXT_PRIMARY)
        tag = "bold"
        typeface = typeface(c, true)
        letterSpacing = 0.01f
        setPadding(0, 0, 0, dp(c, 10))
    }

    fun bodyText(c: Context, text: String = "", secondary: Boolean = false, sizeSp: Float = 14.5f): TextView =
        TextView(c).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            setTextColor(if (secondary) TEXT_SECONDARY else TEXT_PRIMARY)
            typeface = typeface(c, false)
            setLineSpacing(dp(c, 3).toFloat(), 1.05f)
        }

    /** Clean circular matte icon button (used for Settings gear and Back arrow). */
    fun iconButton(c: Context, drawableRes: Int, contentDesc: String, onClick: () -> Unit): ImageButton =
        ImageButton(c).apply {
            setImageResource(drawableRes)
            contentDescription = contentDesc
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            val pad = dp(c, 10)
            setPadding(pad, pad, pad, pad)
            val bgShape = GradientDrawable().apply {
                this.shape = GradientDrawable.OVAL
                setColor(BTN_SECONDARY_BG)
                setStroke(dp(c, 1), BTN_SECONDARY_STROKE)
            }
            val mask = GradientDrawable().apply {
                this.shape = GradientDrawable.OVAL
                setColor(Color.WHITE)
            }
            background = RippleDrawable(ColorStateList.valueOf(0x26FFFFFF), bgShape, mask)
            val size = dp(c, 42)
            layoutParams = LinearLayout.LayoutParams(size, size)
            attachPressAnim(this)
            setOnClickListener { onClick() }
        }

    enum class PillStyle { PRIMARY, SECONDARY, DANGER }

    fun pillButton(
        c: Context,
        label: String,
        style: PillStyle = PillStyle.SECONDARY,
        compact: Boolean = false,
        onClick: (() -> Unit)? = null
    ): Button = Button(c).apply {
        text = label
        isAllCaps = false
        tag = "bold"
        typeface = typeface(c, true)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compact) 13.5f else 14.5f)
        gravity = Gravity.CENTER
        minHeight = 0
        minimumHeight = dp(c, if (compact) 40 else 46)
        minWidth = 0
        minimumWidth = 0
        stateListAnimator = null
        elevation = 0f

        val padH = dp(c, if (compact) 16 else 22)
        val padV = dp(c, if (compact) 9 else 12)
        setPadding(padH, padV, padH, padV)

        stylePill(c, this, style)
        attachPressAnim(this)
        if (onClick != null) setOnClickListener { onClick() }
    }

    fun stylePill(c: Context, btn: Button, style: PillStyle) {
        val acc = accent(c)
        val (bgColor, strokeColor, fgColor, rippleColor) = when (style) {
            PillStyle.PRIMARY -> Quad(acc, acc, accentInk(acc), 0x26000000)
            PillStyle.SECONDARY -> Quad(BTN_SECONDARY_BG, BTN_SECONDARY_STROKE, BTN_SECONDARY_FG, 0x26FFFFFF)
            PillStyle.DANGER -> Quad(BTN_DANGER_BG, BTN_DANGER_STROKE, BTN_DANGER_FG, 0x26FFFFFF)
        }

        val enabledShape = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(bgColor)
            cornerRadius = dp(c, 999).toFloat()
            setStroke(dp(c, 1), strokeColor)
        }
        val disabledShape = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(BTN_DISABLED_BG)
            cornerRadius = dp(c, 999).toFloat()
            setStroke(dp(c, 1), STROKE_SOFT)
        }

        val states = StateListDrawable().apply {
            addState(intArrayOf(-android.R.attr.state_enabled), disabledShape)
            addState(intArrayOf(), enabledShape)
        }
        val mask = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(Color.WHITE)
            cornerRadius = dp(c, 999).toFloat()
        }
        btn.background = RippleDrawable(ColorStateList.valueOf(rippleColor), states, mask)
        btn.setTextColor(
            ColorStateList(
                arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
                intArrayOf(BTN_DISABLED_FG, fgColor)
            )
        )
    }

    private data class Quad(val a: Int, val b: Int, val c: Int, val d: Int)

    fun attachPressAnim(v: View) {
        v.setOnTouchListener { view, event ->
            if (!view.isEnabled) return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    view.animate().scaleX(0.95f).scaleY(0.95f).setDuration(85L)
                        .setInterpolator(DecelerateInterpolator()).start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    view.animate().scaleX(1f).scaleY(1f).setDuration(140L)
                        .setInterpolator(DecelerateInterpolator()).start()
                }
            }
            false
        }
    }

    fun styledInput(c: Context, hintText: String): EditText = EditText(c).apply {
        hint = hintText
        setHintTextColor(TEXT_TERTIARY)
        setTextColor(TEXT_PRIMARY)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        typeface = typeface(c, false)
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(SURFACE_ALT)
            cornerRadius = dp(c, 18).toFloat()
            setStroke(dp(c, 1), STROKE)
        }
        setPadding(dp(c, 16), dp(c, 13), dp(c, 16), dp(c, 13))
    }

    fun styleCheckBox(c: Context, cb: CheckBox) {
        cb.buttonTintList = ColorStateList(
            arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(BTN_DISABLED_FG, accent(c), TEXT_TERTIARY)
        )
    }

    fun styledCheckBox(c: Context, label: String, checked: Boolean): CheckBox = CheckBox(c).apply {
        text = label
        isChecked = checked
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        setTextColor(TEXT_PRIMARY)
        typeface = typeface(c, false)
        styleCheckBox(c, this)
        setPadding(dp(c, 10), dp(c, 10), dp(c, 10), dp(c, 10))
    }

    fun buttonRow(c: Context, vararg buttons: View, topMarginDp: Int = 10): LinearLayout {
        val row = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(c, topMarginDp)
            }
        }
        val gap = dp(c, 10)
        for (i in buttons.indices) {
            val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (i > 0) leftMargin = gap
            }
            row.addView(buttons[i], lp)
        }
        return row
    }

    fun fullWidthLp(c: Context, topMarginDp: Int = 10): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(c, topMarginDp)
        }

    /**
     * In-app Accent Theme Switcher: 16 matte presets, Random Preset generator,
     * ultra-slow Gradual Hue Shift toggle, and custom HSV color picker.
     */
    fun showThemePicker(activity: Activity, onColorApplied: () -> Unit) {
        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val card = card(activity, bg = SURFACE, stroke = STROKE).apply {
            setPadding(dp(activity, 22), dp(activity, 20), dp(activity, 22), dp(activity, 20))
        }
        card.addView(sectionTitle(activity, "Accent Theme"))
        card.addView(bodyText(activity, "Pick a matte preset, roll a random one, or dial in any custom color.", secondary = true, sizeSp = 13.5f))

        val initialColor = Prefs.accentColor(activity)
        val hsv = FloatArray(3)
        Color.colorToHSV(initialColor, hsv)
        var pickedColor = initialColor
        var hueShiftOn = Prefs.hueShiftEnabled(activity)

        val previewPill = TextView(activity).apply {
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            tag = "bold"
            typeface = typeface(activity, true)
            setPadding(dp(activity, 18), dp(activity, 12), dp(activity, 18), dp(activity, 12))
        }

        fun updatePreview(color: Int) {
            pickedColor = color
            previewPill.text = "Preview  •  ${hexOf(color)}"
            previewPill.setTextColor(accentInk(color))
            previewPill.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setColor(color)
                cornerRadius = dp(activity, 999).toFloat()
            }
        }
        updatePreview(initialColor)
        card.addView(previewPill, fullWidthLp(activity, topMarginDp = 14))

        var hueBar: SeekBar? = null
        var satBar: SeekBar? = null
        var valBar: SeekBar? = null

        fun syncSlidersFromColor(color: Int) {
            val h = FloatArray(3)
            Color.colorToHSV(color, h)
            hueBar?.progress = h[0].toInt().coerceIn(0, 360)
            satBar?.progress = (h[1] * 100f).toInt().coerceIn(0, 100)
            valBar?.progress = (h[2] * 100f).toInt().coerceIn(18, 100)
        }

        // Random Preset + Gradual Hue Shift row
        val randomBtn = pillButton(activity, "Random Preset", PillStyle.SECONDARY, compact = true) {
            val candidates = accentPresets.filter { it.color != pickedColor }
            val chosen = candidates[Random.nextInt(candidates.size)]
            updatePreview(chosen.color)
            syncSlidersFromColor(chosen.color)
        }
        val hueShiftBtn = pillButton(
            activity,
            if (hueShiftOn) "Hue Shift: ON" else "Hue Shift: OFF",
            if (hueShiftOn) PillStyle.PRIMARY else PillStyle.SECONDARY,
            compact = true
        )
        hueShiftBtn.setOnClickListener {
            hueShiftOn = !hueShiftOn
            hueShiftBtn.text = if (hueShiftOn) "Hue Shift: ON" else "Hue Shift: OFF"
            stylePill(activity, hueShiftBtn, if (hueShiftOn) PillStyle.PRIMARY else PillStyle.SECONDARY)
        }
        card.addView(buttonRow(activity, randomBtn, hueShiftBtn, topMarginDp = 12))
        card.addView(bodyText(
            activity,
            "Hue Shift slowly drifts across the full color spectrum (24 min per cycle).",
            secondary = true,
            sizeSp = 12f
        ).apply { setPadding(dp(activity, 2), dp(activity, 6), dp(activity, 2), 0) })

        // Presets grid (2 columns)
        val presetsLabel = bodyText(activity, "Presets", secondary = true, sizeSp = 13f).apply {
            setPadding(0, dp(activity, 14), 0, dp(activity, 4))
        }
        card.addView(presetsLabel)

        for (pair in accentPresets.chunked(2)) {
            val btns = pair.map { preset ->
                Button(activity).apply {
                    text = preset.name
                    isAllCaps = false
                    tag = "bold"
                    typeface = typeface(activity, true)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                    setTextColor(accentInk(preset.color))
                    minHeight = 0
                    minimumHeight = dp(activity, 40)
                    stateListAnimator = null
                    elevation = 0f
                    setPadding(dp(activity, 14), dp(activity, 9), dp(activity, 14), dp(activity, 9))
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        setColor(preset.color)
                        cornerRadius = dp(activity, 999).toFloat()
                    }
                    attachPressAnim(this)
                    setOnClickListener {
                        updatePreview(preset.color)
                        syncSlidersFromColor(preset.color)
                    }
                }
            }
            if (btns.size == 2) {
                card.addView(buttonRow(activity, btns[0], btns[1], topMarginDp = 10))
            } else {
                card.addView(btns[0], fullWidthLp(activity, topMarginDp = 10))
            }
        }

        // Custom color picker (Hue / Saturation / Brightness)
        val customLabel = bodyText(activity, "Custom Color Picker", secondary = true, sizeSp = 13f).apply {
            setPadding(0, dp(activity, 18), 0, dp(activity, 6))
        }
        card.addView(customLabel)

        fun makeSlider(title: String, maxVal: Int, initVal: Int, onChange: () -> Unit): SeekBar {
            val rowTitle = bodyText(activity, title, secondary = true, sizeSp = 12.5f).apply {
                setPadding(0, dp(activity, 6), 0, dp(activity, 2))
            }
            card.addView(rowTitle)
            val sb = SeekBar(activity).apply {
                max = maxVal
                progress = initVal
                thumbTintList = ColorStateList.valueOf(TEXT_PRIMARY)
                progressTintList = ColorStateList.valueOf(TEXT_SECONDARY)
                progressBackgroundTintList = ColorStateList.valueOf(STROKE)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                        if (fromUser) onChange()
                    }
                    override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                    override fun onStopTrackingTouch(seekBar: SeekBar?) {}
                })
            }
            card.addView(sb, fullWidthLp(activity, topMarginDp = 2))
            return sb
        }

        fun updateFromSliders() {
            val h = (hueBar?.progress ?: 0).toFloat()
            val s = (satBar?.progress ?: 0) / 100f
            val v = maxOf(0.18f, (valBar?.progress ?: 50) / 100f)
            updatePreview(Color.HSVToColor(floatArrayOf(h, s, v)))
        }

        hueBar = makeSlider("Hue", 360, hsv[0].toInt().coerceIn(0, 360)) { updateFromSliders() }
        satBar = makeSlider("Saturation", 100, (hsv[1] * 100f).toInt().coerceIn(0, 100)) { updateFromSliders() }
        valBar = makeSlider("Brightness", 100, (hsv[2] * 100f).toInt().coerceIn(18, 100)) { updateFromSliders() }

        val cancelBtn = pillButton(activity, "Cancel", PillStyle.SECONDARY) { dialog.dismiss() }
        val applyBtn = pillButton(activity, "Apply", PillStyle.PRIMARY) {
            Prefs.setAccentColor(activity, pickedColor)
            Prefs.setHueShiftEnabled(activity, hueShiftOn)
            dialog.dismiss()
            onColorApplied()
        }
        card.addView(buttonRow(activity, cancelBtn, applyBtn, topMarginDp = 18))

        val sv = ScrollView(activity).apply {
            isVerticalScrollBarEnabled = false
            setPadding(dp(activity, 18), dp(activity, 18), dp(activity, 18), dp(activity, 18))
            addView(card)
        }
        dialog.setContentView(sv)
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        dialog.show()
    }
}
