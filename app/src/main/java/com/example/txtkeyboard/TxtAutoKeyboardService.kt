package com.example.txtkeyboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.inputmethodservice.InputMethodService
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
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
import android.view.inputmethod.InputConnection
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.io.BufferedReader
import java.io.File
import java.io.FileReader
import java.util.ArrayList
import java.util.Collections
import java.util.HashMap
import kotlin.math.abs
import kotlin.random.Random

class TxtAutoKeyboardService : InputMethodService() {

    private val lines = ArrayList<String>()
    private var currentIndex = 0
    private var autoSending = false
    private var isShift = false
    private var isSymbolMode = false
    private var isEmojiMode = false

    private val handler = Handler(Looper.getMainLooper())
    private var sendRunnable: Runnable? = null
    private var charRunnable: Runnable? = null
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
            stopAutoSending()
        }
    }

    /** Auto-typing band karta hai aur UI reset karta hai. */
    private fun stopAutoSending() {
        autoSending = false
        runToken++
        handler.removeCallbacksAndMessages(null)
        cleanupWrongChar()
        if (::btnSpace.isInitialized) updateAutoUi()
    }

    private fun cleanupWrongChar() {
        if (lastWrongTypedChar != null) {
            currentInputConnection?.deleteSurroundingText(1, 0)
            lastWrongTypedChar = null
        }
    }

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
            1 -> dp(0.6f).toInt().coerceAtLeast(1)
            2 -> dp(1.0f).toInt().coerceAtLeast(1)
            else -> dp(1.5f).toInt().coerceAtLeast(2)
        }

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
            setPadding(dp(4f).toInt(), dp(4f).toInt(), dp(4f).toInt(), dp(4f).toInt())
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        }

        if (showNumRow) {
            val numRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(40f).toInt()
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
                    cornerPx = dp(cornerDp),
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

        val middleContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        qwertyContainer = buildQWERTYContainer(keyBg, theme.keyText, strokeColor, strokePx, cornerDp, lighting, theme.accent, haptic)
        symbolContainer = buildSymbolContainer(keyBg, theme.keyText, strokeColor, strokePx, cornerDp, lighting, theme.accent, haptic)
        emojiContainer = buildEmojiContainer(keyBg, theme.keyText, strokeColor, strokePx, cornerDp, lighting, theme.accent, haptic)

        middleContainer.addView(qwertyContainer)
        middleContainer.addView(symbolContainer)
        middleContainer.addView(emojiContainer)
        root.addView(middleContainer)
        updateMiddleContainerVisibility()

        val bottomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46f).toInt()
            )
            setPadding(0, dp(3f).toInt(), 0, 0)
        }

        btnMode = createKeyView(
            label = "?123", bgColor = spaceBg, textColor = theme.keyText,
            strokeColor = strokeColor, strokePx = strokePx, cornerPx = dp(cornerDp),
            textSizeSp = 14f, weight = 1.2f, lighting = lighting, accent = theme.accent, haptic = haptic
        )
        // Long press pe keyboard lock nahi hota. Lock sirf Control Panel se hota hai.
        btnMode.setOnClickListener { toggleMiddleMode(MODE_SYMBOL) }

        val btnEmoji = createKeyView(
            label = "😊", bgColor = spaceBg, textColor = theme.keyText,
            strokeColor = strokeColor, strokePx = strokePx, cornerPx = dp(cornerDp),
            textSizeSp = 17f, weight = 0.85f, lighting = lighting, accent = theme.accent, haptic = haptic
        )
        btnEmoji.setOnClickListener { toggleMiddleMode(MODE_EMOJI) }
        btnEmoji.setOnLongClickListener { quickPasteFromClipboard(); true }

        btnAuto = createKeyView(
            label = "⚡",
            bgColor = spaceBg,
            textColor = theme.keyText,
            strokeColor = strokeColor, strokePx = strokePx, cornerPx = dp(cornerDp),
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
            strokeColor = strokeColor, strokePx = strokePx, cornerPx = dp(cornerDp),
            weight = 0.75f, lighting = lighting, accent = theme.accent, haptic = haptic
        )
        btnComma.setOnClickListener { commitTextSafe(",") }

        btnSpace = createKeyView(
            label = "SPACE",
            bgColor = spaceBg, textColor = theme.keyText,
            strokeColor = strokeColor, strokePx = strokePx, cornerPx = dp(cornerDp),
            textSizeSp = 13f, weight = 2.9f, lighting = lighting, accent = theme.accent, haptic = haptic
        )
        attachSpacebarTouch(btnSpace, haptic)

        val btnDot = createKeyView(
            label = ".", bgColor = spaceBg, textColor = theme.keyText,
            strokeColor = strokeColor, strokePx = strokePx, cornerPx = dp(cornerDp),
            weight = 0.75f, lighting = lighting, accent = theme.accent, haptic = haptic
        )
        btnDot.setOnClickListener { commitTextSafe(".") }

        val btnEnter = createKeyView(
            label = "➤", bgColor = theme.accent, textColor = Color.WHITE,
            strokeColor = Color.TRANSPARENT, strokePx = 0, cornerPx = dp(cornerDp),
            weight = 1.15f, lighting = 0, accent = theme.accent, haptic = haptic
        )
        btnEnter.setOnClickListener { sendSmart() }
        btnEnter.setOnLongClickListener {
            val loop = prefs.getBoolean("loop_mode", false)
            prefs.edit().putBoolean("loop_mode", !loop).apply()
            Toast.makeText(this, "Loop ${if (!loop) "ON" else "OFF"}", Toast.LENGTH_SHORT).show()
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

    private fun buildQWERTYContainer(
        keyBg: Int, textColor: Int, strokeColor: Int, strokePx: Int,
        cornerDp: Float, lighting: Int, accent: Int, haptic: Boolean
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
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(45f).toInt()).apply {
                setMargins(0, dp(3f).toInt(), 0, 0)
            }
        }
        for (c in "qwertyuiop") {
            val b = createKeyView(
                label = c.toString(), bgColor = keyBg, textColor = textColor,
                strokeColor = strokeColor, strokePx = strokePx, cornerPx = dp(cornerDp),
                lighting = lighting, accent = accent, haptic = haptic
            )
            b.setOnClickListener { handleLetterClick(c) }
            letterButtons[c] = b
            r1.addView(b)
        }
        container.addView(r1)

        val r2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(45f).toInt()).apply {
                setMargins(0, dp(3f).toInt(), 0, 0)
            }
            setPadding(dp(12f).toInt(), 0, dp(12f).toInt(), 0)
        }
        for (c in "asdfghjkl") {
            val b = createKeyView(
                label = c.toString(), bgColor = keyBg, textColor = textColor,
                strokeColor = strokeColor, strokePx = strokePx, cornerPx = dp(cornerDp),
                lighting = lighting, accent = accent, haptic = haptic
            )
            b.setOnClickListener { handleLetterClick(c) }
            letterButtons[c] = b
            r2.addView(b)
        }
        container.addView(r2)

        val r3 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(45f).toInt()).apply {
                setMargins(0, dp(3f).toInt(), 0, 0)
            }
        }
        btnShift = createKeyView(
            label = "⇧", bgColor = applyAlpha(0xFF94A3B8.toInt(), 75), textColor = textColor,
            strokeColor = strokeColor, strokePx = strokePx, cornerPx = dp(cornerDp),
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
                strokeColor = strokeColor, strokePx = strokePx, cornerPx = dp(cornerDp),
                lighting = lighting, accent = accent, haptic = haptic
            )
            b.setOnClickListener { handleLetterClick(c) }
            letterButtons[c] = b
            r3.addView(b)
        }

        val btnBack = createKeyView(
            label = "⌫", bgColor = applyAlpha(0xFF94A3B8.toInt(), 75), textColor = textColor,
            strokeColor = strokeColor, strokePx = strokePx, cornerPx = dp(cornerDp),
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
                    handler.postDelayed(backspaceRunnable, 380)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    view.animate().scaleX(1f).scaleY(1f).setDuration(55).start()
                    val wasBeforeRepeat = backspaceCount == 0
                    backspaceHolding = false
                    handler.removeCallbacks(backspaceRunnable)
                    if (event.action == MotionEvent.ACTION_UP && wasBeforeRepeat) {
                        currentInputConnection?.deleteSurroundingText(1, 0)
                    }
                    true
                }
                else -> false
            }
        }
    }

    private var spaceTouchActive = false
    private var spaceDownX = 0f
    private var spaceLastStep = 0
    private var spaceMoved = false

    private fun attachSpacebarTouch(v: TextView, haptic: Boolean) {
        v.setOnTouchListener { view, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    if (haptic) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    view.animate().scaleX(0.97f).scaleY(0.94f).setDuration(30).start()
                    spaceTouchActive = true
                    spaceDownX = event.rawX
                    spaceLastStep = 0
                    spaceMoved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!spaceTouchActive || autoSending) return@setOnTouchListener true
                    val dx = event.rawX - spaceDownX
                    if (abs(dx) > dp(20f)) {
                        spaceMoved = true
                        val step = (dx / dp(20f)).toInt()
                        val delta = step - spaceLastStep
                        if (delta != 0) {
                            moveCursor(delta)
                            spaceLastStep = step
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    view.animate().scaleX(1f).scaleY(1f).setDuration(50).start()
                    spaceTouchActive = false
                    if (event.action == MotionEvent.ACTION_UP && !spaceMoved) {
                        toggleAutoSend()
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun moveCursor(steps: Int) {
        val ic = currentInputConnection ?: return
        val count = abs(steps).coerceAtMost(8)
        val code = if (steps < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
        for (i in 0 until count) {
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        }
    }

    private fun toggleMiddleMode(targetMode: Int) {
        val prefs = getSharedPreferences("krix", MODE_PRIVATE)
        if (prefs.getBoolean("haptic", true) && ::btnMode.isInitialized) {
            btnMode.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }
        when (targetMode) {
            MODE_SYMBOL -> {
                isEmojiMode = false
                isSymbolMode = !isSymbolMode
            }
            MODE_EMOJI -> {
                isSymbolMode = false
                isEmojiMode = !isEmojiMode
            }
        }
        updateMiddleContainerVisibility()
    }

    private fun updateMiddleContainerVisibility() {
        qwertyContainer?.visibility = if (!isSymbolMode && !isEmojiMode) View.VISIBLE else View.GONE
        symbolContainer?.visibility = if (isSymbolMode) View.VISIBLE else View.GONE
        emojiContainer?.visibility = if (isEmojiMode) View.VISIBLE else View.GONE
        if (::btnMode.isInitialized) {
            btnMode.text = if (isSymbolMode || isEmojiMode) "ABC" else "?123"
        }
    }

    private fun buildSymbolContainer(
        keyBg: Int, textColor: Int, strokeColor: Int, strokePx: Int,
        cornerDp: Float, lighting: Int, accent: Int, haptic: Boolean
    ): LinearLayout {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        val rows = listOf(
            listOf("+", "-", "*", "/", "=", "%", "!", "@", "#", "$"),
            listOf("(", ")", "[", "]", "{", "}", "<", ">", "|", "\\"),
            listOf("~", "`", "^", "_", ":", ";", "\"", "'", "?", "€")
        )
        for (rowList in rows) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(45f).toInt()).apply {
                    setMargins(0, dp(3f).toInt(), 0, 0)
                }
            }
            for (sym in rowList) {
                val b = createKeyView(
                    label = sym, bgColor = keyBg, textColor = textColor,
                    strokeColor = strokeColor, strokePx = strokePx, cornerPx = dp(cornerDp),
                    lighting = lighting, accent = accent, haptic = haptic
                )
                b.setOnClickListener { commitTextSafe(sym) }
                row.addView(b)
            }
            container.addView(row)
        }
        return container
    }

    private fun buildEmojiContainer(
        keyBg: Int, textColor: Int, strokeColor: Int, strokePx: Int,
        cornerDp: Float, lighting: Int, accent: Int, haptic: Boolean
    ): LinearLayout {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        val rows = listOf(
            listOf("😀", "😂", "🥰", "😍", "😎", "🤔", "😭", "😡", "🔥", "💯"),
            listOf("👍", "❤️", "🙏", "🎉", "✨", "💀", "👑", "🚀", "⚡", "💎"),
            listOf("😊", "😉", "😴", "🤝", "👌", "💪", "🥳", "😇", "🤩", "🤯")
        )
        for (rowList in rows) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(45f).toInt()).apply {
                    setMargins(0, dp(3f).toInt(), 0, 0)
                }
            }
            for (em in rowList) {
                val b = createKeyView(
                    label = em, bgColor = keyBg, textColor = textColor,
                    strokeColor = strokeColor, strokePx = strokePx, cornerPx = dp(cornerDp),
                    textSizeSp = 18f, lighting = lighting, accent = accent, haptic = haptic
                )
                b.setOnClickListener { commitTextSafe(em) }
                row.addView(b)
            }
            container.addView(row)
        }
        return container
    }

    private fun createKeyView(
        label: CharSequence,
        bgColor: Int,
        textColor: Int,
        strokeColor: Int,
        strokePx: Int,
        cornerPx: Float,
        textSizeSp: Float = 18f,
        weight: Float = 1f,
        lighting: Int,
        accent: Int,
        haptic: Boolean
    ): TextView {
        return TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            setTextColor(textColor)
            textSize = textSizeSp
            includeFontPadding = false
            isClickable = true
            isFocusable = true
            setPadding(0, 0, 0, 0)
            background = buildKeyStateDrawable(bgColor, strokePx, strokeColor, cornerPx, lighting, accent)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight).apply {
                setMargins(dp(2f).toInt(), 0, dp(2f).toInt(), 0)
            }
            setOnTouchListener { v, ev ->
                when (ev.action) {
                    MotionEvent.ACTION_DOWN -> {
                        if (haptic) v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(35).start()
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        v.animate().scaleX(1f).scaleY(1f).setDuration(55).start()
                    }
                }
                false
            }
        }
    }

    private fun buildKeyStateDrawable(
        bgColor: Int, strokePx: Int, strokeColor: Int,
        cornerPx: Float, lighting: Int, accent: Int
    ): StateListDrawable {
        val effectiveStroke = when (lighting) {
            1 -> dp(1.2f).toInt().coerceAtLeast(2)
            2 -> dp(1.5f).toInt().coerceAtLeast(2)
            else -> strokePx
        }
        val effectiveColor = when (lighting) {
            1 -> applyAlpha(accent, 90)
            2 -> accent
            else -> strokeColor
        }

        val normal = GradientDrawable().apply {
            setColor(bgColor)
            cornerRadius = cornerPx
            if (effectiveStroke > 0) setStroke(effectiveStroke, effectiveColor)
        }
        val pressed = GradientDrawable().apply {
            setColor(lightenColor(bgColor, 1.35f))
            cornerRadius = cornerPx
            if (effectiveStroke > 0) setStroke(effectiveStroke, effectiveColor)
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressed)
            addState(intArrayOf(), normal)
        }
    }

    private fun lightenColor(color: Int, factor: Float): Int {
        val r = (Color.red(color) * factor).toInt().coerceIn(0, 255)
        val g = (Color.green(color) * factor).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) * factor).toInt().coerceIn(0, 255)
        return Color.argb(Color.alpha(color), r, g, b)
    }

    private fun pressKeyHumanWobble(ch: Char) {
        val lower = ch.lowercaseChar()
        val view: TextView? = when {
            lower in 'a'..'z' -> letterButtons[lower]
            ch in '0'..'9' -> numButtons[ch]
            ch == ' ' && ::btnSpace.isInitialized -> btnSpace
            else -> null
        }
        if (view == null) return

        val tilt = if (Random.nextBoolean()) Random.nextFloat() * 3.5f + 1.5f else -(Random.nextFloat() * 3.5f + 1.5f)
        view.animate().cancel()
        view.animate()
            .scaleX(0.86f)
            .scaleY(0.86f)
            .rotation(tilt)
            .translationY(dp(2.5f))
            .setDuration(38)
            .withEndAction {
                view.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .rotation(0f)
                    .translationY(0f)
                    .setDuration(65)
                    .start()
            }
            .start()
    }

    private fun showInKeyboardControlPanel(): View {
        val prefs = getSharedPreferences("krix", MODE_PRIVATE)
        val themeIndex = prefs.getInt("theme_index", 1).coerceIn(0, themes.size - 1)
        val theme = themes[themeIndex]

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(theme.bgStart, theme.bgEnd)
            )
            setPadding(dp(10f).toInt(), dp(8f).toInt(), dp(10f).toInt(), dp(8f).toInt())
        }

        val header = TextView(this).apply {
            text = "⚙️ Stealth V4 (Saved:${getSavedTxtCount()} | HumanWobble:${if (prefs.getBoolean("human_typo", true)) "ON" else "OFF"} | AntiBan:${if (prefs.getBoolean("antiban", true)) "ON" else "OFF"})"
            setTextColor(theme.accent)
            textSize = 11.5f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(6f).toInt())
        }
        root.addView(header)

        fun addGridRow(items: List<Pair<String, () -> Unit>>) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42f).toInt()).apply {
                    setMargins(0, dp(2f).toInt(), 0, dp(2f).toInt())
                }
            }
            for ((label, action) in items) {
                val b = createKeyView(
                    label = label, bgColor = theme.keyBg, textColor = theme.keyText,
                    strokeColor = theme.borderColor, strokePx = dp(1f).toInt(),
                    cornerPx = dp(8f), textSizeSp = 12.5f, lighting = 0,
                    accent = theme.accent, haptic = false
                )
                b.setOnClickListener { action() }
                row.addView(b)
            }
            root.addView(row)
        }

        addGridRow(listOf(
            "📂 Saved Load" to {
                loadTxtFile(forceReload = true)
                showingControlPanel = false
                setInputView(onCreateInputView())
            },
            "📋 Clip Load" to {
                loadFromClipboard()
                showingControlPanel = false
                setInputView(onCreateInputView())
            },
            "🔀 Shuffle" to {
                if (lines.isEmpty()) loadTxtFile(forceReload = true)
                if (lines.isNotEmpty()) {
                    Collections.shuffle(lines)
                    currentIndex = 0
                    saveLinesToDisk(lines)
                    Toast.makeText(this, "🔀 Shuffle ho gaya (${lines.size} lines)", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "Koi TXT nahi mili. Pehle file ya clipboard load karo", Toast.LENGTH_SHORT).show()
                }
            }
        ))

        addGridRow(listOf(
            "⚡ Speed" to {
                val cur = prefs.getInt("speed_ms", 28)
                val next = when {
                    cur <= 20 -> 38
                    cur <= 45 -> 65
                    cur <= 80 -> 18
                    else -> 28
                }
                prefs.edit().putInt("speed_ms", next).apply()
                setInputView(onCreateInputView())
            },
            "👆 HumanWobble:${if (prefs.getBoolean("human_typo", true)) "ON" else "OFF"}" to {
                val cur = prefs.getBoolean("human_typo", true)
                prefs.edit().putBoolean("human_typo", !cur).apply()
                setInputView(onCreateInputView())
            },
            "🛡️ AntiBan:${if (prefs.getBoolean("antiban", true)) "ON" else "OFF"}" to {
                val cur = prefs.getBoolean("antiban", true)
                prefs.edit().putBoolean("antiban", !cur).apply()
                setInputView(onCreateInputView())
            }
        ))

        addGridRow(listOf(
            "🔁 Loop:${if (prefs.getBoolean("loop_mode", false)) "ON" else "OFF"}" to {
                val cur = prefs.getBoolean("loop_mode", false)
                prefs.edit().putBoolean("loop_mode", !cur).apply()
                setInputView(onCreateInputView())
            },
            "🔥 Burst:${if (prefs.getBoolean("burst_mode", false)) "ON" else "OFF"}" to {
                val cur = prefs.getBoolean("burst_mode", false)
                prefs.edit().putBoolean("burst_mode", !cur).apply()
                setInputView(onCreateInputView())
            },
            "🎨 Theme" to {
                val next = (themeIndex + 1) % themes.size
                prefs.edit().putInt("theme_index", next).apply()
                setInputView(onCreateInputView())
            }
        ))

        addGridRow(listOf(
            "🧼 Clear Box" to {
                currentInputConnection?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MOVE_END))
                currentInputConnection?.deleteSurroundingText(1000, 0)
            },
            "🧹 Clear TXT" to {
                stopAutoSending()
                lines.clear()
                currentIndex = 0
                clearSavedTxt()
                setInputView(onCreateInputView())
            },
            "🚨 Panic" to {
                panicStopAndWipe()
                setInputView(onCreateInputView())
            }
        ))

        addGridRow(listOf(
            "⬅ वापस" to {
                showingControlPanel = false
                setInputView(onCreateInputView())
            },
            "🔒 Lock" to {
                panicStealthLock()
            }
        ))

        return root
    }

    private fun updateAutoUi() {
        if (::btnSpace.isInitialized) btnSpace.text = "SPACE"
        if (::btnAuto.isInitialized) {
            val prefs = getSharedPreferences("krix", MODE_PRIVATE)
            val keyOpacity = prefs.getInt("key_opacity", 92)
            val theme = themes[prefs.getInt("theme_index", 1).coerceIn(0, themes.size - 1)]
            val spaceBg = applyAlpha(theme.spaceBg, keyOpacity)
            btnAuto.background = buildKeyStateDrawable(
                spaceBg, 0, Color.TRANSPARENT, dp(10f), 0, currentAccent
            )
            btnAuto.setTextColor(currentKeyText)
        }
    }

    private fun toggleAutoSend() {
        val prefs = getSharedPreferences("krix", MODE_PRIVATE)

        if (autoSending) {
            stopAutoSending()
            return
        }

        if (lines.isEmpty() || currentIndex >= lines.size) {
            loadTxtFile(forceReload = true)
        }
        if (lines.isEmpty()) {
            val clipText = getClipboardText().trim()
            if (clipText.isNotBlank()) {
                val newLines = clipText.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
                if (newLines.isNotEmpty()) {
                    lines.addAll(newLines)
                    saveLinesToDisk(lines)
                }
            }
        }
        if (lines.isEmpty()) {
            Toast.makeText(this, "Pehle TXT file ya clipboard load karo (⚡ long press → Panel)", Toast.LENGTH_SHORT).show()
            return
        }

        autoSending = true
        if (currentIndex >= lines.size) currentIndex = 0
        if (prefs.getBoolean("shuffle_mode", false)) Collections.shuffle(lines)
        startAutoTypeAndSend()
    }

    private fun startAutoTypeAndSend() {
        sendRunnable?.let { handler.removeCallbacks(it) }
        charRunnable?.let { handler.removeCallbacks(it) }

        val token = ++runToken
        val prefs = getSharedPreferences("krix", MODE_PRIVATE)

        sendRunnable = object : Runnable {
            override fun run() {
                if (!autoSending || token != runToken) return

                if (currentIndex >= lines.size) {
                    if (prefs.getBoolean("loop_mode", false)) {
                        currentIndex = 0
                    } else {
                        autoSending = false
                        updateAutoUi()
                        return
                    }
                }

                val msg = lines[currentIndex]
                currentIndex++
                typeMessageHumanSafe(msg, token)
            }
        }
        handler.post(sendRunnable!!)
    }

    private fun typeMessageHumanSafe(rawMsg: String, token: Int) {
        val ic = currentInputConnection ?: return
        val prefs = getSharedPreferences("krix", MODE_PRIVATE)

        val burstMode = prefs.getBoolean("burst_mode", false)
        val humanTypo = prefs.getBoolean("human_typo", true)
        val antiBan = prefs.getBoolean("antiban", true)
        val autoClear = prefs.getBoolean("clear_before_type", true)
        val baseDelay = prefs.getInt("speed_ms", 28).coerceAtLeast(16)
        val sendDelay = prefs.getInt("send_delay_ms", 400).coerceAtLeast(150)

        val msg = if (antiBan) rawMsg + "\u200B\u200C" else rawMsg

        if (autoClear) {
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MOVE_END))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MOVE_END))
            ic.deleteSurroundingText(1000, 0)
            handler.postDelayed({
                if (autoSending && token == runToken) {
                    typeMessageLoop(ic, msg, baseDelay, humanTypo, burstMode, sendDelay, token)
                }
            }, 60)
            return
        }

        typeMessageLoop(ic, msg, baseDelay, humanTypo, burstMode, sendDelay, token)
    }

    private fun typeMessageLoop(
        ic: InputConnection,
        msg: String,
        baseDelay: Int,
        humanTypo: Boolean,
        burstMode: Boolean,
        sendDelay: Int,
        token: Int
    ) {
        if (burstMode) {
            ic.commitText(msg, 1)
            pressKeyHumanWobble(' ')
            handler.postDelayed({
                if (autoSending && token == runToken) {
                    sendSmart()
                    handler.postDelayed(sendRunnable!!, sendDelay.toLong())
                }
            }, 80)
            return
        }

        var charIndex = 0
        var typosLeft = if (humanTypo) Random.nextInt(1, 3) else 0

        charRunnable?.let { handler.removeCallbacks(it) }
        charRunnable = object : Runnable {
            override fun run() {
                if (!autoSending || token != runToken) {
                    cleanupWrongChar()
                    return
                }

                if (charIndex < msg.length) {
                    val ch = msg[charIndex]
                    val isLetter = ch.isLetter()
                    val canTypo = humanTypo && typosLeft > 0 && isLetter && charIndex in 2..(msg.length - 2)

                    if (canTypo && Random.nextInt(100) < 14) {
                        typosLeft--
                        val wrongChar = ('a' + Random.nextInt(26))
                        lastWrongTypedChar = wrongChar.toString()
                        ic.commitText(wrongChar.toString(), 1)
                        pressKeyHumanWobble(wrongChar)

                        handler.postDelayed({
                            if (!autoSending || token != runToken) {
                                cleanupWrongChar()
                                return@postDelayed
                            }
                            ic.deleteSurroundingText(1, 0)
                            lastWrongTypedChar = null
                            handler.postDelayed({
                                if (!autoSending || token != runToken) return@postDelayed
                                ic.commitText(ch.toString(), 1)
                                pressKeyHumanWobble(ch)
                                charIndex++
                                val nextDelay = (baseDelay + Random.nextInt(10, 45)).toLong()
                                handler.postDelayed(this, nextDelay)
                            }, 75L)
                        }, 110L)
                        return
                    }

                    ic.commitText(ch.toString(), 1)
                    pressKeyHumanWobble(ch)
                    charIndex++

                    val delay = if (humanTypo) {
                        when {
                            ch == ' ' -> baseDelay + Random.nextInt(35, 85)
                            ch == ',' || ch == '.' || ch == '!' || ch == '?' -> baseDelay + Random.nextInt(70, 150)
                            else -> (baseDelay + Random.nextInt(-6, 18)).coerceAtLeast(16)
                        }
                    } else baseDelay

                    handler.postDelayed(this, delay.toLong())
                } else {
                    handler.postDelayed({
                        if (autoSending && token == runToken) {
                            pressKeyHumanWobble(' ')
                            sendSmart()
                            handler.postDelayed(sendRunnable!!, sendDelay.toLong())
                        }
                    }, 130)
                }
            }
        }
        handler.post(charRunnable!!)
    }

    private fun sendSmart() {
        val ic = currentInputConnection ?: return
        val action = currentInputEditorInfo?.imeOptions?.and(EditorInfo.IME_MASK_ACTION)
            ?: EditorInfo.IME_ACTION_NONE
        if (action == EditorInfo.IME_ACTION_NONE || action == EditorInfo.IME_ACTION_UNSPECIFIED) {
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
        } else {
            ic.performEditorAction(action)
        }
    }

    private fun panicStealthLock() {
        stopAutoSending()
        currentInputConnection?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MOVE_END))
        currentInputConnection?.deleteSurroundingText(1000, 0)
        getSharedPreferences("krix", MODE_PRIVATE).edit().putBoolean("approved", false).apply()
        showingControlPanel = false
        showingKeyEntry = false
        setInputView(onCreateInputView())
    }

    private fun panicStopAndWipe() {
        stopAutoSending()
        lines.clear()
        currentIndex = 0
        clearSavedTxt()
        currentInputConnection?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MOVE_END))
        currentInputConnection?.deleteSurroundingText(1000, 0)
    }

    private fun quickPasteFromClipboard() {
        val text = getClipboardText().trim()
        if (text.isEmpty()) return
        commitTextSafe(text)
    }

    private fun commitTextSafe(txt: String) {
        currentInputConnection?.commitText(txt, 1)
    }

    private fun loadCustomBgDrawable(): Drawable? {
        val file = File(filesDir, "keyboard_bg.img")
        if (!file.exists()) return null
        val path = file.absolutePath
        val cached = cachedBgBitmap
        if (cachedBgPath == path && cached != null && !cached.isRecycled) {
            return BitmapDrawable(resources, cached)
        }
        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, opts)
            var sample = 1
            val reqW = 1080
            val reqH = 800
            while (opts.outWidth / sample > reqW || opts.outHeight / sample > reqH) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bmp = BitmapFactory.decodeFile(path, decodeOpts)
            cachedBgBitmap = bmp
            cachedBgPath = path
            if (bmp != null) BitmapDrawable(resources, bmp) else null
        } catch (e: Exception) {
            null
        }
    }

    private fun saveLinesToDisk(list: List<String>) {
        try {
            File(filesDir, "queue.txt").writeText(list.joinToString("\n"))
            pendingQueue = list.toList()
        } catch (e: Exception) {
            // save fail hua to pendingQueue me bhi nahi jayega
        }
    }

    private fun getSavedTxtCount(): Int {
        return try {
            val f = File(filesDir, "queue.txt")
            if (f.exists()) f.readLines().count { it.trim().isNotEmpty() } else pendingQueue.size
        } catch (e: Exception) {
            pendingQueue.size
        }
    }

    /** Saved queue (file + memory dono) poori tarah khali karta hai. */
    private fun clearSavedTxt() {
        pendingQueue = emptyList()
        try {
            val f = File(filesDir, "queue.txt")
            if (f.exists()) f.delete()
        } catch (e: Exception) {
            // delete fail ignore
        }
    }

    private fun loadTxtFile(forceReload: Boolean = false) {
        if (forceReload) {
            lines.clear()
            currentIndex = 0
        } else if (lines.isNotEmpty()) {
            currentIndex = 0
            return
        }

        if (pendingQueue.isNotEmpty()) {
            lines.addAll(pendingQueue)
            return
        }

        val internalFile = File(filesDir, "queue.txt")
        if (internalFile.exists()) {
            try {
                internalFile.forEachLine { if (it.trim().isNotEmpty()) lines.add(it.trim()) }
                if (lines.isNotEmpty()) return
            } catch (e: Exception) {
                // internal file read fail, aage external path try karenge
            }
        }

        val path = getSharedPreferences("krix", MODE_PRIVATE)
            .getString("path", "/storage/emulated/0/MIUI/untitled.txt")
        if (path.isNullOrEmpty()) return
        try {
            val file = File(path)
            if (file.exists()) {
                BufferedReader(FileReader(file)).use { br ->
                    while (true) {
                        val line = br.readLine() ?: break
                        if (line.trim().isNotEmpty()) lines.add(line.trim())
                    }
                }
                if (lines.isNotEmpty()) {
                    saveLinesToDisk(lines)
                }
            }
        } catch (e: Exception) {
            // file read fail ho to lines empty rahengi
        }
    }

    private fun getDeviceCode(): String {
        val id = Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID) ?: "1234567890"
        val num = (id.hashCode().toLong() and 0x7fffffffL) % 10000
        return String.format("%04d", num)
    }

    private fun makeKey(code: String): String {
        val n = code.toIntOrNull() ?: 0
        val keyNum = (n * 3 + 5050) % 10000
        return String.format("%04d", keyNum)
    }

    private fun copyToClipboard(label: String, text: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(this, "📋 Copied: $text", Toast.LENGTH_SHORT).show()
    }

    private fun getClipboardText(): String {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        return clipboard.primaryClip?.getItemAt(0)?.text?.toString() ?: ""
    }

    private fun loadFromClipboard() {
        val text = getClipboardText()
        if (text.isBlank()) return
        val newLines = text.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
        if (newLines.isEmpty()) return
        lines.clear()
        lines.addAll(newLines)
        currentIndex = 0
        saveLinesToDisk(newLines)
    }

    private fun showLockScreen(): View {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(0xFF0F172A.toInt())
            setPadding(dp(20f).toInt(), dp(20f).toInt(), dp(20f).toInt(), dp(20f).toInt())
        }
        val code = getDeviceCode()

        val tvTitle = TextView(this).apply {
            text = "🔒 Keyboard Locked"
            setTextColor(Color.WHITE)
            textSize = 20f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(10f).toInt())
        }

        val tvCode = TextView(this).apply {
            text = "Device Code: $code (Tap to Copy)"
            setTextColor(Color.YELLOW)
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, dp(8f).toInt(), 0, dp(14f).toInt())
            setOnClickListener { copyToClipboard("Device Code", code) }
        }

        val btnWa = TextView(this).apply {
            text = "📲 WhatsApp पर Approval मांगो"
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(0, dp(12f).toInt(), 0, dp(12f).toInt())
            background = GradientDrawable().apply { setColor(0xFF22C55E.toInt()); cornerRadius = dp(10f) }
            setOnClickListener {
                val msg = "Hello Sir, मुझे TxtKeyboard approval चाहिए.\nDevice Code: $code"
                val url = "https://wa.me/918708332050?text=${Uri.encode(msg)}"
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                        setPackage("com.whatsapp")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                } catch (e: Exception) {
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                            setPackage("com.whatsapp.w4b")
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        })
                    } catch (e2: Exception) {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        })
                    }
                }
            }
        }

        val btnCopy = TextView(this).apply {
            text = "📋 Device Code कॉपी करें"
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(0, dp(12f).toInt(), 0, dp(12f).toInt())
            background = GradientDrawable().apply { setColor(0xFF334155.toInt()); cornerRadius = dp(10f) }
            setOnClickListener { copyToClipboard("Device Code", code) }
        }

        val btnKey = TextView(this).apply {
            text = "🔑 Approval Key डालो"
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(0, dp(12f).toInt(), 0, dp(12f).toInt())
            background = GradientDrawable().apply { setColor(0xFF2563EB.toInt()); cornerRadius = dp(10f) }
            setOnClickListener {
                enteredKey = ""
                showingKeyEntry = true
                setInputView(onCreateInputView())
            }
        }

        layout.addView(tvTitle)
        layout.addView(tvCode)
        layout.addView(btnWa, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48f).toInt()).apply { setMargins(0, 0, 0, dp(8f).toInt()) })
        layout.addView(btnCopy, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48f).toInt()).apply { setMargins(0, 0, 0, dp(8f).toInt()) })
        layout.addView(btnKey, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48f).toInt()))
        return layout
    }

    private fun showKeyEntryScreen(): View {
        val code = getDeviceCode()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF0F172A.toInt())
            setPadding(dp(14f).toInt(), dp(10f).toInt(), dp(14f).toInt(), dp(10f).toInt())
        }

        val tvTitle = TextView(this).apply {
            text = "🔑 Approval Key डालें (Code: $code)"
            setTextColor(Color.WHITE)
            textSize = 15f
            gravity = Gravity.CENTER
        }

        val display = TextView(this).apply {
            text = "• • • •"
            setTextColor(Color.CYAN)
            textSize = 24f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, dp(6f).toInt(), 0, dp(6f).toInt())
        }
        tvKeyDisplay = display

        root.addView(tvTitle)
        root.addView(display)

        val keypadRows = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf("PASTE", "0", "DEL")
        )

        for (rowKeys in keypadRows) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46f).toInt()).apply {
                    setMargins(0, dp(3f).toInt(), 0, dp(3f).toInt())
                }
            }
            for (k in rowKeys) {
                val b = createKeyView(
                    label = k, bgColor = 0xFF1E293B.toInt(), textColor = Color.WHITE,
                    strokeColor = 0xFF334155.toInt(), strokePx = dp(1f).toInt(),
                    cornerPx = dp(10f), textSizeSp = 16f, lighting = 0,
                    accent = Color.CYAN, haptic = false
                )
                b.setOnClickListener {
                    when (k) {
                        "DEL" -> if (enteredKey.isNotEmpty()) {
                            enteredKey = enteredKey.dropLast(1)
                            updateKeyDisplay()
                        }
                        "PASTE" -> {
                            enteredKey = getClipboardText().trim().filter { it.isDigit() }.take(4)
                            updateKeyDisplay()
                        }
                        else -> if (enteredKey.length < 4) {
                            enteredKey += k
                            updateKeyDisplay()
                        }
                    }
                }
                row.addView(b)
            }
            root.addView(row)
        }

        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46f).toInt()).apply {
                setMargins(0, dp(6f).toInt(), 0, 0)
            }
        }
        val btnBack = createKeyView(
            label = "⬅ Back", bgColor = 0xFF334155.toInt(), textColor = Color.WHITE,
            strokeColor = Color.TRANSPARENT, strokePx = 0, cornerPx = dp(10f),
            textSizeSp = 15f, weight = 1f, lighting = 0, accent = currentAccent, haptic = false
        )
        btnBack.setOnClickListener {
            showingKeyEntry = false
            setInputView(onCreateInputView())
        }

        val btnVerify = createKeyView(
            label = "✅ Verify", bgColor = 0xFF22C55E.toInt(), textColor = Color.WHITE,
            strokeColor = Color.TRANSPARENT, strokePx = 0, cornerPx = dp(10f),
            textSizeSp = 15f, weight = 1f, lighting = 0, accent = currentAccent, haptic = false
        )
        btnVerify.setOnClickListener {
            if (enteredKey.trim() == makeKey(code)) {
                getSharedPreferences("krix", MODE_PRIVATE).edit().putBoolean("approved", true).apply()
                showingKeyEntry = false
                handler.postDelayed({ setInputView(onCreateInputView()) }, 120)
            } else {
                Toast.makeText(this@TxtAutoKeyboardService, "❌ गलत Key!", Toast.LENGTH_SHORT).show()
                enteredKey = ""
                updateKeyDisplay()
            }
        }
        actionRow.addView(btnBack)
        actionRow.addView(btnVerify)
        root.addView(actionRow)
        return root
    }

    private fun updateKeyDisplay() {
        val tv = tvKeyDisplay ?: return
        tv.text = enteredKey.padEnd(4, '•').toCharArray().joinToString(" ")
    }

    private fun applyAlpha(color: Int, percent: Int): Int {
        val alpha = (percent.coerceIn(0, 100) * 255 / 100)
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density
    private fun dp(value: Int): Float = dp(value.toFloat())

    companion object {
        private const val MODE_SYMBOL = 1
        private const val MODE_EMOJI = 2

        private var pendingQueue: List<String> = emptyList()
        private var cachedBgPath: String? = null
        private var cachedBgBitmap: Bitmap? = null
    }
}
