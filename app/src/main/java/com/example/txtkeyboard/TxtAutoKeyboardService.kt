package com.example.txtkeyboard

import android.content.ClipboardManager
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.SpannableString
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.text.style.SuperscriptSpan
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.BufferedReader
import java.io.File
import java.io.FileReader
import java.util.ArrayList
import java.util.HashMap

class TxtAutoKeyboardService : InputMethodService() {

    // ================= MODES =================
    private val MODE_QWERTY = 0
    private val MODE_SYMBOL = 1
    private val MODE_EMOJI = 2
    private var middleMode = MODE_QWERTY

    private val MASTER_KEY = "KRIX-2026"

    // ================= STATE =================
    private val lines = ArrayList<String>()
    private var currentIndex = 0
    private var autoSending = false
    private var isShift = false

    private val handler = Handler(Looper.getMainLooper())
    private var runToken = 0

    private var qwertyContainer: LinearLayout? = null
    private var symbolContainer: LinearLayout? = null
    private var emojiContainer: LinearLayout? = null

    private lateinit var btnSpace: TextView
    private lateinit var btnAuto: TextView
    private lateinit var btnShift: TextView
    private lateinit var btnMode: TextView

    private val letterButtons = HashMap<Char, TextView>()
    private val numButtons = HashMap<Char, TextView>()

    private var currentAccent = 0xFFEF4444.toInt()
    private var currentKeyText = Color.WHITE

    private var showingKeyEntry = false
    private var showingControlPanel = false
    private var enteredKey = ""
    private var tvKeyDisplay: TextView? = null

    private var lastWrongTypedChar: String? = null

    // ================= THEMES =================
    data class ThemeConfig(
        val name: String,
        val bgStart: Int,
        val bgEnd: Int,
        val keyBg: Int,
        val keyText: Int,
        val borderColor: Int,
        val accent: Int,
        val spaceBg: Int
    )

    private val themes = listOf(
        ThemeConfig("Clean White", 0xFFF1F5F9.toInt(), 0xFFE2E8F0.toInt(), 0xFFFFFFFF.toInt(), 0xFF1F2937.toInt(), 0xFFCBD5E1.toInt(), 0xFFE11D48.toInt(), 0xFFF8FAFC.toInt()),
        ThemeConfig("Akaza Crimson", 0xFF0D0507.toInt(), 0xFF1A0B10.toInt(), 0xFF241117.toInt(), 0xFFF8FAFC.toInt(), 0xFF6B1D2F.toInt(), 0xFFEF4444.toInt(), 0xFF190A0F.toInt()),
        ThemeConfig("Slate Emerald", 0xFF0B1220.toInt(), 0xFF111C2E.toInt(), 0xFF1E293B.toInt(), 0xFFF1F5F9.toInt(), 0xFF334155.toInt(), 0xFF10B981.toInt(), 0xFF162236.toInt()),
        ThemeConfig("Brushed Titanium", 0xFF09131C.toInt(), 0xFF122535.toInt(), 0xFF19344A.toInt(), 0xFFE2E8F0.toInt(), 0xFF2E597D.toInt(), 0xFF0EA5E9.toInt(), 0xFF11283B.toInt()),
        ThemeConfig("Classic Blue", 0xFFDCE4EE.toInt(), 0xFFCBD5E1.toInt(), 0xFFF8FAFC.toInt(), 0xFF0F172A.toInt(), 0xFF94A3B8.toInt(), 0xFF2563EB.toInt(), 0xFFE2E8F0.toInt()),
        ThemeConfig("Glass Mesh", 0xFF151D26.toInt(), 0xFF242F3D.toInt(), 0xD9F1F5F9.toInt(), 0xFF0F172A.toInt(), 0x99FFFFFF.toInt(), 0xFF334155.toInt(), 0xCCFFFFFF.toInt()),
        ThemeConfig("Cyber Neon", 0xFF07020D.toInt(), 0xFF16052B.toInt(), 0xFF220A3F.toInt(), 0xFFF0ABFC.toInt(), 0xFFA855F7.toInt(), 0xFF00F5D4.toInt(), 0xFF190733.toInt())
    )

    // ================= ENTRY =================
    override fun onCreateInputView(): View {
        val prefs = getSharedPreferences("krix", MODE_PRIVATE)
        val approved = prefs.getBoolean("approved", false)

        if (!approved) {
            return if (showingKeyEntry) showKeyEntryScreen() else showLockScreen()
        }

        if (showingControlPanel) {
            return showInKeyboardControlPanel()
        }

        return buildModernKeyboard()
    }

    override fun onWindowHidden() {
        super.onWindowHidden()
        if (autoSending) {
            stopAutoSend()
        }
    }

    // ================= HELPERS =================
    private fun dp(v: Float): Int = (v * resources.displayMetrics.density).toInt()

    private fun applyAlpha(color: Int, percent: Int): Int {
        val a = Color.alpha(color) * percent.coerceIn(0, 100) / 100
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
    }

    private fun blend(base: Int, over: Int, ratio: Float): Int {
        val r = (Color.red(base) * (1f - ratio) + Color.red(over) * ratio).toInt()
        val g = (Color.green(base) * (1f - ratio) + Color.green(over) * ratio).toInt()
        val b = (Color.blue(base) * (1f - ratio) + Color.blue(over) * ratio).toInt()
        return Color.argb(Color.alpha(base), r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
    }

    private fun keyBackground(
        bg: Int, stroke: Int, strokePx: Int, cornerPx: Int, lighting: Int, accent: Int
    ): Drawable {
        val normal = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerPx.toFloat()
            setColor(bg)
            if (strokePx > 0) setStroke(strokePx, stroke)
        }
        val pressRatio = if (lighting == 0) 0.22f else 0.55f
        val pressed = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerPx.toFloat()
            setColor(blend(bg, accent, pressRatio))
            if (strokePx > 0) setStroke(strokePx, accent)
        }
        val sld = StateListDrawable()
        sld.addState(intArrayOf(android.R.attr.state_pressed), pressed)
        sld.addState(intArrayOf(), normal)
        return sld
    }

    private fun createKeyView(
        label: CharSequence,
        bgColor: Int,
        textColor: Int,
        strokeColor: Int,
        strokePx: Int,
        cornerPx: Int,
        textSizeSp: Float = 18f,
        weight: Float = 1f,
        lighting: Int = 0,
        accent: Int = 0,
        haptic: Boolean = true
    ): TextView {
        val tv = TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            setTextColor(textColor)
            textSize = textSizeSp
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            includeFontPadding = false
            isAllCaps = false
            layoutParams = LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, weight
            ).apply {
                setMargins(dp(2f), 0, dp(2f), 0)
            }
            background = keyBackground(bgColor, strokeColor, strokePx, cornerPx, lighting, accent)
            isClickable = true
            isFocusable = true
        }
        if (haptic) {
            tv.setOnTouchListener { v, e ->
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> {
                        v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        v.animate().scaleX(0.94f).scaleY(0.94f).setDuration(35).start()
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        v.animate().scaleX(1f).scaleY(1f).setDuration(55).start()
                    }
                }
                false
            }
        }
        return tv
    }

    // ================= LOCK SCREEN =================
    private fun showLockScreen(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(0xFF0B1220.toInt())
            setPadding(dp(18f), dp(16f), dp(18f), dp(16f))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val title = TextView(this).apply {
            text = "🔒 Keyboard Locked"
            setTextColor(Color.WHITE)
            textSize = 17f
            gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        root.addView(title)

        val sub = TextView(this).apply {
            text = "Enter the key to activate keyboard"
            setTextColor(0xFF94A3B8.toInt())
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, dp(6f), 0, dp(12f))
        }
        root.addView(sub)

        val btn = TextView(this).apply {
            text = "ENTER KEY"
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            textSize = 14f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(10f).toFloat()
                setColor(0xFFEF4444.toInt())
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44f)
            )
            setOnClickListener {
                showingKeyEntry = true
                setInputView(onCreateInputView())
            }
        }
        root.addView(btn)

        return root
    }

    private fun showKeyEntryScreen(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(0xFF0B1220.toInt())
            setPadding(dp(18f), dp(16f), dp(18f), dp(16f))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val title = TextView(this).apply {
            text = "🔑 Activation Key"
            setTextColor(Color.WHITE)
            textSize = 16f
            gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding(0, 0, 0, dp(10f))
        }
        root.addView(title)

        val et = EditText(this).apply {
            hint = "Enter key"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setTextColor(Color.WHITE)
            setHintTextColor(0xFF64748B.toInt())
            textSize = 14f
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(10f).toFloat()
                setColor(0xFF1E293B.toInt())
                setStroke(dp(1f), 0xFF334155.toInt())
            }
            setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        root.addView(et)

        val tv = TextView(this).apply {
            text = ""
            setTextColor(0xFFEF4444.toInt())
            textSize = 11f
            gravity = Gravity.CENTER
            setPadding(0, dp(6f), 0, dp(6f))
        }
        tvKeyDisplay = tv
        root.addView(tv)

        val btnVerify = TextView(this).apply {
            text = "VERIFY"
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            textSize = 14f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(10f).toFloat()
                setColor(0xFFEF4444.toInt())
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44f)
            )
            setOnClickListener {
                enteredKey = et.text.toString().trim()
                if (enteredKey.equals(MASTER_KEY, ignoreCase = true)) {
                    getSharedPreferences("krix", MODE_PRIVATE).edit()
                        .putBoolean("approved", true).apply()
                    showingKeyEntry = false
                    tvKeyDisplay?.text = ""
                    setInputView(onCreateInputView())
                } else {
                    tvKeyDisplay?.text = "❌ Wrong key"
                }
            }
        }
        root.addView(btnVerify)

        val btnBack = TextView(this).apply {
            text = "BACK"
            gravity = Gravity.CENTER
            setTextColor(0xFF94A3B8.toInt())
            textSize = 13f
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(40f)
            ).apply { setMargins(0, dp(6f), 0, 0) }
            setOnClickListener {
                showingKeyEntry = false
                setInputView(onCreateInputView())
            }
        }
        root.addView(btnBack)

        return root
    }

    // ================= KEYBOARD =================
    private fun buildModernKeyboard(): View {
        val prefs = getSharedPreferences("krix", MODE_PRIVATE)
        val themeIndex = prefs.getInt("theme_index", 1).coerceIn(0, themes.size - 1)
        val theme = themes[themeIndex]
        currentAccent = theme.accent
        currentKeyText = theme.keyText

        val bgOpacity = prefs.getInt("bg_opacity", 95)
        val keyOpacity = prefs.getInt("key_opacity", 92)
        val cornerDp = prefs.getFloat("corner_radius", 10f)
        val borderStyle = prefs.getInt("border_style", 2)
        val showNumRow = prefs.getBoolean("permanent_num_row", true)
        val lighting = prefs.getInt("lighting_effect", 0)
        val haptic = prefs.getBoolean("haptic", true)

        val bgStart = applyAlpha(theme.bgStart, bgOpacity)
        val bgEnd = applyAlpha(theme.bgEnd, bgOpacity)
        val keyBg = applyAlpha(theme.keyBg, keyOpacity)
        val spaceBg = applyAlpha(theme.spaceBg, keyOpacity)
        val strokeColor = when (borderStyle) {
            0 -> Color.TRANSPARENT
            1 -> applyAlpha(theme.borderColor, 35)
            2 -> applyAlpha(theme.borderColor, 65)
            else -> theme.borderColor
        }
        val strokePx = when (borderStyle) {
            0 -> 0
            1 -> dp(0.6f).coerceAtLeast(1)
            2 -> dp(1f).coerceAtLeast(1)
            else -> dp(1.5f).coerceAtLeast(2)
        }
        val cornerPx = dp(cornerDp)

        letterButtons.clear()
        numButtons.clear()

        val frame = FrameLayout(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val customBg = loadCustomBgDrawable()
        if (customBg != null) {
            val iv = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setImageDrawable(customBg)
                alpha = bgOpacity / 100f
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            }
            frame.addView(iv)
            val dim = View(this).apply {
                setBackgroundColor(applyAlpha(theme.bgStart, 35))
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            }
            frame.addView(dim)
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            if (customBg == null) {
                background = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(bgStart, bgEnd)
                )
            }
            setPadding(dp(4f), dp(4f), dp(4f), dp(4f))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        }

        // ---- Number row ----
        if (showNumRow) {
            val numRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(40f)
                )
            }
            val nums = listOf('1', '2', '3', '4', '5', '6', '7', '8', '9', '0')
            val syms = listOf("!", "@", "#", "$", "%", "^", "&", "*", "(", ")")
            for (i in nums.indices) {
                val ch = nums[i]
                val b = createKeyView(
                    label = makeSuperscriptLabel(ch.toString(), syms[i]),
                    bgColor = keyBg,
                    textColor = theme.keyText,
                    strokeColor = strokeColor,
                    strokePx = strokePx,
                    cornerPx = cornerPx,
                    textSizeSp = 16f,
                    lighting = lighting,
                    accent = theme.accent,
                    haptic = haptic
                )
                b.setOnClickListener { commitTextSafe(ch.toString()) }
                b.setOnLongClickListener { commitTextSafe(syms[i]); true }
                numButtons[ch] = b
                numRow.addView(b)
            }
            root.addView(numRow)
        }

        // ---- Middle (QWERTY / symbol / emoji) ----
        val middleContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        qwertyContainer = buildQWERTYContainer(keyBg, theme.keyText, strokeColor, strokePx, cornerPx, lighting, theme.accent, haptic)
        symbolContainer = buildSymbolContainer(keyBg, theme.keyText, strokeColor, strokePx, cornerPx, lighting, theme.accent, haptic)
        emojiContainer = buildEmojiContainer(keyBg, theme.keyText, strokeColor, strokePx, cornerPx, lighting, theme.accent, haptic)

        middleContainer.addView(qwertyContainer)
        middleContainer.addView(symbolContainer)
        middleContainer.addView(emojiContainer)
        root.addView(middleContainer)
        updateMiddleContainerVisibility()

        // ---- Bottom row ----
        val bottomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46f)
            )
            setPadding(0, dp(3f), 0, 0)
        }

        btnMode = createKeyView(
            label = "?123", bgColor = spaceBg, textColor = theme.keyText,
            strokeColor = strokeColor, strokePx = strokePx, cornerPx = cornerPx,
            textSizeSp = 14f, weight = 1.2f, lighting = lighting, accent = theme.accent, haptic = haptic
        )
        btnMode.setOnClickListener { toggleMiddleMode(MODE_SYMBOL) }
        btnMode.setOnLongClickListener { panicStealthLock(); true }

        val btnEmoji = createKeyView(
            label = "😊", bgColor = spaceBg, textColor = theme.keyText,
            strokeColor = strokeColor, strokePx = strokePx, cornerPx = cornerPx,
            textSizeSp = 17f, weight = 0.85f, lighting = lighting, accent = theme.accent, haptic = haptic
        )
        btnEmoji.setOnClickListener { toggleMiddleMode(MODE_EMOJI) }
        btnEmoji.setOnLongClickListener { quickPasteFromClipboard(); true }

        btnAuto = createKeyView(
            label = "⚡", bgColor = spaceBg, textColor = theme.keyText,
            strokeColor = strokeColor, strokePx = strokePx, cornerPx = cornerPx,
            textSizeSp = 17f, weight = 0.85f, lighting = lighting, accent = theme.accent, haptic = haptic
        )
        btnAuto.setOnClickListener { toggleAutoSend() }
        btnAuto.setOnLongClickListener {
            showingControlPanel = true
            setInputView(onCreateInputView())
            true
        }

        val btnComma = createKeyView(
            label = ",", bgColor = spaceBg, textColor = theme.keyText,
            strokeColor = strokeColor, strokePx = strokePx, cornerPx = cornerPx,
            weight = 0.75f, lighting = lighting, accent = theme.accent, haptic = haptic
        )
        btnComma.setOnClickListener { commitTextSafe(",") }

        btnSpace = createKeyView(
            label = "SPACE", bgColor = spaceBg, textColor = theme.keyText,
            strokeColor = strokeColor, strokePx = strokePx, cornerPx = cornerPx,
            textSizeSp = 13f, weight = 2.9f, lighting = lighting, accent = theme.accent, haptic = haptic
        )
        attachSpacebarTouch(btnSpace, haptic)

        val btnDot = createKeyView(
            label = ".", bgColor = spaceBg, textColor = theme.keyText,
            strokeColor = strokeColor, strokePx = strokePx, cornerPx = cornerPx,
            weight = 0.75f, lighting = lighting, accent = theme.accent, haptic = haptic
        )
        btnDot.setOnClickListener { commitTextSafe(".") }

        val btnEnter = createKeyView(
            label = "➤", bgColor = theme.accent, textColor = Color.WHITE,
            strokeColor = Color.TRANSPARENT, strokePx = 0, cornerPx = cornerPx,
            weight = 1.15f, lighting = 0, accent = theme.accent, haptic = haptic
        )
        btnEnter.setOnClickListener { sendSmart() }
        btnEnter.setOnLongClickListener {
            val loop = prefs.getBoolean("loop_mode", false)
            prefs.edit().putBoolean("loop_mode", !loop).apply()
            Toast.makeText(
                this,
                if (!loop) "Loop ON" else "Loop OFF",
                Toast.LENGTH_SHORT
            ).show()
            true
        }

        bottomRow.addView(btnMode)
        bottomRow.addView(btnEmoji)
        bottomRow.addView(btnAuto)
        bottomRow.addView(btnComma)
        bottomRow.addView(btnSpace)
        bottomRow.addView(btnDot)
        bottomRow.addView(btnEnter)
        root.addView(bottomRow)

        frame.addView(root)
        updateAutoUi()
        return frame
    }

    private fun makeSuperscriptLabel(num: String, sym: String): CharSequence {
        val ss = SpannableString("$num$sym")
        ss.setSpan(SuperscriptSpan(), 1, 2, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        ss.setSpan(RelativeSizeSpan(0.55f), 1, 2, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return ss
    }

    // ================= QWERTY =================
    private fun buildQWERTYContainer(
        keyBg: Int, textColor: Int, strokeColor: Int, strokePx: Int,
        cornerPx: Int, lighting: Int, accent: Int, haptic: Boolean
    ): LinearLayout {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val r1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(45f)
            ).apply { setMargins(0, dp(3f), 0, 0) }
        }
        for (c in "qwertyuiop") {
            val b = createKeyView(
                label = c.toString(), bgColor = keyBg, textColor = textColor,
                strokeColor = strokeColor, strokePx = strokePx, cornerPx = cornerPx,
                lighting = lighting, accent = accent, haptic = haptic
            )
            b.setOnClickListener { handleLetterClick(c) }
            letterButtons[c] = b
            r1.addView(b)
        }
        container.addView(r1)

        val r2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(45f)
            ).apply { setMargins(0, dp(3f), 0, 0) }
            setPadding(dp(12f), 0, dp(12f), 0)
        }
        for (c in "asdfghjkl") {
            val b = createKeyView(
                label = c.toString(), bgColor = keyBg, textColor = textColor,
                strokeColor = strokeColor, strokePx = strokePx, cornerPx = cornerPx,
                lighting = lighting, accent = accent, haptic = haptic
            )
            b.setOnClickListener { handleLetterClick(c) }
            letterButtons[c] = b
            r2.addView(b)
        }
        container.addView(r2)

        val r3 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(45f)
            ).apply { setMargins(0, dp(3f), 0, 0) }
        }
        btnShift = createKeyView(
            label = "⇧", bgColor = applyAlpha(0xFF94A3B8.toInt(), 75), textColor = textColor,
            strokeColor = strokeColor, strokePx = strokePx, cornerPx = cornerPx,
            weight = 1.35f, lighting = lighting, accent = accent, haptic = haptic
        )
        btnShift.setOnClickListener {
            isShift = !isShift
            updateShiftLabels()
        }
        r3.addView(btnShift)

        for (c in "zxcvbnm") {
            val b = createKeyView(
                label = c.toString(), bgColor = keyBg, textColor = textColor,
                strokeColor = strokeColor, strokePx = strokePx, cornerPx = cornerPx,
                lighting = lighting, accent = accent, haptic = haptic
            )
            b.setOnClickListener { handleLetterClick(c) }
            letterButtons[c] = b
            r3.addView(b)
        }

        val btnBack = createKeyView(
            label = "⌫", bgColor = applyAlpha(0xFF94A3B8.toInt(), 75), textColor = textColor,
            strokeColor = strokeColor, strokePx = strokePx, cornerPx = cornerPx,
            weight = 1.35f, lighting = lighting, accent = accent, haptic = haptic
        )
        attachBackspaceTouch(btnBack, haptic)
        r3.addView(btnBack)
        container.addView(r3)

        return container
    }

    private fun handleLetterClick(c: Char) {
        val txt = if (isShift) c.uppercaseChar().toString() else c.toString()
        commitTextSafe(txt)
        if (isShift) {
            isShift = false
            updateShiftLabels()
        }
    }

    private fun updateShiftLabels() {
        for ((c, b) in letterButtons) {
            b.text = if (isShift) c.uppercaseChar().toString() else c.toString()
        }
        if (::btnShift.isInitialized) {
            btnShift.text = if (isShift) "⬆" else "⇧"
            btnShift.setTextColor(if (isShift) currentAccent else currentKeyText)
        }
    }

    // ================= BACKSPACE (FIXED) =================
    private var backspaceHolding = false
    private var backspaceCount = 0
    private val backspaceRunnable = object : Runnable {
        override fun run() {
            if (!backspaceHolding) return
            currentInputConnection?.deleteSurroundingText(1, 0)
            backspaceCount++
            val delay = if (backspaceCount > 15) 35L else 70L
            handler.postDelayed(this, delay)
        }
    }

    private fun attachBackspaceTouch(v: TextView, haptic: Boolean) {
        v.setOnTouchListener { view, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    if (haptic) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    view.animate().scaleX(0.92f).scaleY(0.92f).setDuration(35).start()
                    backspaceHolding = true
                    backspaceCount = 0
                    handler.removeCallbacks(backspaceRunnable)
                    handler.postDelayed(backspaceRunnable, 380)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    view.animate().scaleX(1f).scaleY(1f).setDuration(55).start()
                    backspaceHolding = false
                    handler.removeCallbacks(backspaceRunnable)
                    // quick tap -> 1 char delete
                    if (backspaceCount == 0) {
                        currentInputConnection?.deleteSurroundingText(1, 0)
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    view.animate().scaleX(1f).scaleY(1f).setDuration(55).start()
                    backspaceHolding = false
                    handler.removeCallbacks(backspaceRunnable)
                    true
                }
                else -> false
            }
        }
    }

    // ================= SPACE =================
    private fun attachSpacebarTouch(v: TextView, haptic: Boolean) {
        var downTime = 0L
        var longFired = false

        v.setOnTouchListener { view, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    if (haptic) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    view.animate().scaleX(0.95f).scaleY(0.95f).setDuration(35).start()
                    downTime = System.currentTimeMillis()
                    longFired = false
                    true
                }
                MotionEvent.ACTION_UP -> {
                    view.animate().scaleX(1f).scaleY(1f).setDuration(55).start()
                    if (!longFired) {
                        if (System.currentTimeMillis() - downTime > 450) {
                            // long press -> clear wrong char
                            if (lastWrongTypedChar != null) cleanupWrongChar()
                            else commitTextSafe(" ")
                        } else {
                            commitTextSafe(" ")
                        }
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    view.animate().scaleX(1f).scaleY(1f).setDuration(55).start()
                    true
                }
                else -> false
            }
        }
    }

    private fun cleanupWrongChar() {
        val wrong = lastWrongTypedChar
        if (wrong != null) {
            currentInputConnection?.deleteSurroundingText(wrong.length, 0)
            lastWrongTypedChar = null
        }
    }

    // ================= SYMBOL CONTAINER =================
    private fun buildSymbolContainer(
        keyBg: Int, textColor: Int, strokeColor: Int, strokePx: Int,
        cornerPx: Int, lighting: Int, accent: Int, haptic: Boolean
    ): LinearLayout {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val rows = listOf(
            listOf("!", "@", "#", "$", "%", "^", "&", "*", "(", ")"),
            listOf("-", "_", "=", "+", "[", "]", "{", "}", "\\", "|"),
            listOf(";", ":", "'", "\"", ",", ".", "<", ">", "/", "?"),
            listOf("~", "`", "€", "£", "¥", "•", "°", "✓", "×", "÷")
        )

        rows.forEachIndexed { idx, row ->
            val r = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(42f)
                ).apply { setMargins(0, if (idx == 0) dp(3f) else dp(2f), 0, 0) }
            }
            for (s in row) {
                val b = createKeyView(
                    label = s, bgColor = keyBg, textColor = textColor,
                    strokeColor = strokeColor, strokePx = strokePx, cornerPx = cornerPx,
                    textSizeSp = 16f, lighting = lighting, accent = accent, haptic = haptic
                )
                b.setOnClickListener { commitTextSafe(s) }
                r.addView(b)
            }
            container.addView(r)
        }

        // extra row: back-to-letters
        val rBack = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42f)
            ).apply { setMargins(0, dp(2f), 0, 0) }
        }
        val bBack = createKeyView(
            label = "ABC", bgColor = applyAlpha(0xFF94A3B8.toInt(), 75), textColor = textColor,
            strokeColor = strokeColor, strokePx = strokePx, cornerPx = cornerPx,
            textSizeSp = 14f, weight = 2f, lighting = lighting, accent = accent, haptic = haptic
        )
        bBack.setOnClickListener { toggleMiddleMode(MODE_QWERTY) }
        rBack.addView(bBack)
        container.addView(rBack)

        return container
    }

    // ================= EMOJI CONTAINER =================
    private fun buildEmojiContainer(
        keyBg: Int, textColor: Int, strokeColor: Int, strokePx: Int,
        cornerPx: Int, lighting: Int, accent: Int, haptic: Boolean
    ): LinearLayout {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val rows = listOf(
            listOf("😀", "😂", "🥰", "😎", "😭", "😡", "👍", "🙏", "🔥", "💯"),
            listOf("❤️", "💔", "✨", "🎉", "🎁", "🌟", "💫", "💥", "⚡", "🌸"),
            listOf("🍕", "🍔", "🍟", "🍫", "☕", "🍺", "🍎", "🍩", "🍪", "🍦"),
            listOf("🐶", "🐱", "🐼", "🦁", "🐯", "🦄", "🐸", "🐵", "🦋", "🐬")
        )

        rows.forEachIndexed { idx, row ->
            val r = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(42f)
                ).apply { setMargins(0, if (idx == 0) dp(3f) else dp(2f), 0, 0) }
            }
            for (e in row) {
                val b = createKeyView(
                    label = e, bgColor = keyBg, textColor = textColor,
                    strokeColor = strokeColor, strokePx = strokePx, cornerPx = cornerPx,
                    textSizeSp = 18f, lighting = lighting, accent = accent, haptic = haptic
                )
                b.setOnClickListener { commitTextSafe(e) }
                r.addView(b)
            }
            container.addView(r)
        }

        val rBack = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42f)
            ).apply { setMargins(0, dp(2f), 0, 0) }
        }
        val bBack = createKeyView(
            label = "ABC", bgColor = applyAlpha(0xFF94A3B8.toInt(), 75), textColor = textColor,
            strokeColor = strokeColor, strokePx = strokePx, cornerPx = cornerPx,
            textSizeSp = 14f, weight = 2f, lighting = lighting, accent = accent, haptic = haptic
        )
        bBack.setOnClickListener { toggleMiddleMode(MODE_QWERTY) }
        rBack.addView(bBack)
        container.addView(rBack)

        return container
    }

    // ================= MODE SWITCH (CRASH FIX) =================
    private fun toggleMiddleMode(mode: Int) {
        middleMode = if (middleMode == mode) MODE_QWERTY else mode
        updateMiddleContainerVisibility()
    }

    private fun updateMiddleContainerVisibility() {
        qwertyContainer?.visibility = if (middleMode == MODE_QWERTY) View.VISIBLE else View.GONE
        symbolContainer?.visibility = if (middleMode == MODE_SYMBOL) View.VISIBLE else View.GONE
        emojiContainer?.visibility = if (middleMode == MODE_EMOJI) View.VISIBLE else View.GONE

        // ✅ CRASH FIX: btnMode abhi bana nahi hai to touch mat karo
        if (::btnMode.isInitialized) {
            btnMode.text = if (middleMode == MODE_SYMBOL) "ABC" else "?123"
        }
    }

    // ================= TEXT COMMIT / SEND =================
    private fun commitTextSafe(text: String) {
        currentInputConnection?.commitText(text, 1)
    }

    private fun sendCurrentMessage() {
        val ic = currentInputConnection ?: return
        val action = currentInputEditorInfo?.imeOptions?.and(EditorInfo.IME_MASK_ACTION)
            ?: EditorInfo.IME_ACTION_UNSPECIFIED

        if (action == EditorInfo.IME_ACTION_UNSPECIFIED || action == EditorInfo.IME_ACTION_NONE) {
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
        } else {
            ic.performEditorAction(action)
        }
    }

    private fun sendSmart() = sendCurrentMessage()

    // ================= AUTO SEND + TYPING ANIMATION =================
    private fun toggleAutoSend() {
        if (autoSending) {
            stopAutoSend()
            return
        }
        loadLinesFromFile()
        if (lines.isEmpty()) {
            Toast.makeText(this, "No text loaded. Set .txt file path first.", Toast.LENGTH_SHORT).show()
            return
        }
        autoSending = true
        runToken++
        currentIndex = 0
        updateAutoUi()
        val token = runToken
        handler.postDelayed({ sendNextAutoLine(token) }, 300)
    }

    private fun stopAutoSend() {
        autoSending = false
        runToken++
        handler.removeCallbacksAndMessages(null)
        cleanupWrongChar()
        updateAutoUi()
    }

    private fun loadLinesFromFile() {
        lines.clear()
        currentIndex = 0
        val prefs = getSharedPreferences("krix", MODE_PRIVATE)
        val path = prefs.getString("txt_file_path", null)
        if (path.isNullOrBlank()) return
        val file = File(path)
        if (!file.exists()) return
        try {
            BufferedReader(FileReader(file)).use { br ->
                var l = br.readLine()
                while (l != null) {
                    if (l.isNotBlank()) lines.add(l)
                    l = br.readLine()
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun updateAutoUi() {
        if (!::btnAuto.isInitialized) return
        btnAuto.text = if (autoSending) "⏸" else "⚡"
        btnAuto.setTextColor(if (autoSending) currentAccent else currentKeyText)
    }

    private fun sendNextAutoLine(token: Int) {
        if (!autoSending || token != runToken) return
        if (lines.isEmpty()) {
            stopAutoSend()
            return
        }

        val prefs = getSharedPreferences("krix", MODE_PRIVATE)
        val loop = prefs.getBoolean("loop_mode", false)

        if (currentIndex >= lines.size) {
            if (!loop) {
                stopAutoSend()
                return
            }
            currentIndex = 0
        }

        val line = lines[currentIndex]
        currentIndex++

        typeLineAnimated(line, token) {
            handler.postDelayed({
                if (!autoSending || token != runToken) return@postDelayed
                sendCurrentMessage()
                handler.postDelayed({
                    if (autoSending && token == runToken) sendNextAutoLine(token)
                }, 250)
            }, 120)
        }
    }

    /** Ek line ko character-by-character type karta hai + key highlight karta hai */
    private fun typeLineAnimated(line: String, token: Int, onDone: () -> Unit) {
        val prefs = getSharedPreferences("krix", MODE_PRIVATE)
        val speed = prefs.getInt("typing_speed_ms", 55).coerceIn(15, 300)

        var i = 0
        fun step() {
            if (!autoSending || token != runToken) return
            if (i >= line.length) {
                onDone()
                return
            }
            val ch = line[i]
            i++

            pulseTypingKey(ch)
            currentInputConnection?.commitText(ch.toString(), 1)
            handler.postDelayed({ step() }, speed.toLong())
        }
        step()
    }

    /** a-z / 0-9 / space key ko press effect deta hai */
    private fun pulseTypingKey(ch: Char) {
        when {
            ch.isLetter() -> pulseView(letterButtons[ch.lowercaseChar()])
            ch.isDigit() -> pulseView(numButtons[ch])
            ch == ' ' && ::btnSpace.isInitialized -> pulseView(btnSpace)
        }
    }

    private fun pulseView(v: TextView?) {
        if (v == null) return
        v.animate().cancel()
        v.animate()
            .scaleX(1.14f).scaleY(1.14f).setDuration(45)
            .withEndAction { v.animate().scaleX(1f).scaleY(1f).setDuration(80).start() }
            .start()
        v.setTextColor(currentAccent)
        handler.postDelayed({ v.setTextColor(currentKeyText) }, 90)
    }

    // ================= MISC ACTIONS =================
    private fun quickPasteFromClipboard() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = cm.primaryClip ?: return
        if (clip.itemCount == 0) return
        val text = clip.getItemAt(0).coerceToText(this)?.toString() ?: return
        if (text.isNotEmpty()) currentInputConnection?.commitText(text, 1)
    }

    private fun panicStealthLock() {
        stopAutoSend()
        getSharedPreferences("krix", MODE_PRIVATE).edit()
            .putBoolean("approved", false).apply()
        showingControlPanel = false
        showingKeyEntry = false
        setInputView(onCreateInputView())
    }

    private fun loadCustomBgDrawable(): Drawable? {
        val path = getSharedPreferences("krix", MODE_PRIVATE)
            .getString("bg_image_path", null) ?: return null
        val f = File(path)
        if (!f.exists()) return null
        val bmp = BitmapFactory.decodeFile(path) ?: return null
        return BitmapDrawable(resources, bmp)
    }

    // ================= CONTROL PANEL =================
    private fun showInKeyboardControlPanel(): View {
        val prefs = getSharedPreferences("krix", MODE_PRIVATE)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(0xFF0B1220.toInt())
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10f), dp(10f), dp(10f), dp(10f))
        }

        val title = TextView(this).apply {
            text = "⚙ Control Panel"
            setTextColor(Color.WHITE)
            textSize = 16f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding(0, 0, 0, dp(8f))
        }
        root.addView(title)

        fun panelButton(label: String, onClick: () -> Unit): TextView {
            return TextView(this).apply {
                text = label
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                textSize = 13f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(8f).toFloat()
                    setColor(0xFF1E293B.toInt())
                    setStroke(dp(1f), 0xFF334155.toInt())
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(40f)
                ).apply { setMargins(0, 0, 0, dp(5f)) }
                setOnClickListener { onClick() }
            }
        }

        // Theme cycle
        val themeIdx = prefs.getInt("theme_index", 1)
        root.addView(panelButton("🎨 Theme: ${themes[themeIdx].name}  (tap to change)") {
            val next = (themeIdx + 1) % themes.size
            prefs.edit().putInt("theme_index", next).apply()
            setInputView(onCreateInputView())
        })

        // Number row
        val numRowOn = prefs.getBoolean("permanent_num_row", true)
        root.addView(panelButton("🔢 Number Row: ${if (numRowOn) "ON" else "OFF"}") {
            prefs.edit().putBoolean("permanent_num_row", !numRowOn).apply()
            setInputView(onCreateInputView())
        })

        // Haptic
        val hapticOn = prefs.getBoolean("haptic", true)
        root.addView(panelButton("📳 Haptic: ${if (hapticOn) "ON" else "OFF"}") {
            prefs.edit().putBoolean("haptic", !hapticOn).apply()
            setInputView(onCreateInputView())
        })

        // Loop mode
        val loopOn = prefs.getBoolean("loop_mode", false)
        root.addView(panelButton("🔁 Loop Mode: ${if (loopOn) "ON" else "OFF"}") {
            prefs.edit().putBoolean("loop_mode", !loopOn).apply()
            setInputView(onCreateInputView())
        })

        // Lighting
        val lighting = prefs.getInt("lighting_effect", 0)
        root.addView(panelButton("💡 Lighting Effect: $lighting  (tap to cycle)") {
            prefs.edit().putInt("lighting_effect", (lighting + 1) % 3).apply()
            setInputView(onCreateInputView())
        })

        // Border
        val border = prefs.getInt("border_style", 2)
        root.addView(panelButton("🖌 Border Style: $border  (tap to cycle)") {
            prefs.edit().putInt("border_style", (border + 1) % 4).apply()
            setInputView(onCreateInputView())
        })

        // Opacity
        val bgOp = prefs.getInt("bg_opacity", 95)
        root.addView(panelButton("🪟 BG Opacity: $bgOp%  (tap to cycle)") {
            val next = when {
                bgOp >= 95 -> 80
                bgOp >= 80 -> 65
                bgOp >= 65 -> 100
                else -> 95
            }
            prefs.edit().putInt("bg_opacity", next).apply()
            setInputView(onCreateInputView())
        })

        // Corner radius
        val corner = prefs.getFloat("corner_radius", 10f)
        root.addView(panelButton("🔘 Corner Radius: ${corner.toInt()}dp") {
            val next = when {
                corner >= 18f -> 4f
                corner >= 12f -> 18f
                else -> corner + 3f
            }
            prefs.edit().putFloat("corner_radius", next).apply()
            setInputView(onCreateInputView())
        })

        // Typing speed
        val speed = prefs.getInt("typing_speed_ms", 55)
        root.addView(panelButton("⌨ Typing Speed: ${speed}ms  (tap to cycle)") {
            val next = when {
                speed >= 100 -> 25
                speed >= 55 -> 100
                else -> speed + 20
            }
            prefs.edit().putInt("typing_speed_ms", next).apply()
            setInputView(onCreateInputView())
        })

        // ---- TXT file path ----
        val pathLabel = TextView(this).apply {
            text = "📄 TXT File Path:"
            setTextColor(0xFF94A3B8.toInt())
            textSize = 12f
            setPadding(0, dp(6f), 0, dp(4f))
        }
        root.addView(pathLabel)

        val etPath = EditText(this).apply {
            hint = "/sdcard/Download/messages.txt"
            setText(prefs.getString("txt_file_path", "") ?: "")
            setTextColor(Color.WHITE)
            setHintTextColor(0xFF64748B.toInt())
            textSize = 12f
            inputType = InputType.TYPE_CLASS_TEXT
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(8f).toFloat()
                setColor(0xFF1E293B.toInt())
                setStroke(dp(1f), 0xFF334155.toInt())
            }
            setPadding(dp(10f), dp(8f), dp(10f), dp(8f))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        root.addView(etPath)

        root.addView(panelButton("💾 Save Path & Load File") {
            val p = etPath.text.toString().trim()
            prefs.edit().putString("txt_file_path", p).apply()
            loadLinesFromFile()
            Toast.makeText(this, "Loaded ${lines.size} lines", Toast.LENGTH_SHORT).show()
        })

        // Back to keyboard
        root.addView(panelButton("⬅ Back to Keyboard") {
            showingControlPanel = false
            setInputView(onCreateInputView())
        })

        scroll.addView(root)
        return scroll
    }
}
