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
    private var btnSpace: TextView? = null
    private var btnAuto: TextView? = null
    private var btnShift: TextView? = null
    private var btnMode: TextView? = null

    private val letterButtons = HashMap<Char, TextView>()
    private val numButtons = HashMap<Char, TextView>()
    private var currentAccent = 0xFFEF4444.toInt()
    private var currentKeyText = Color.WHITE

    private var showingKeyEntry = false
    private var showingControlPanel = false
    private var enteredKey = ""
    private var tvKeyDisplay: TextView? = null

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
            autoSending = false
            runToken++
            handler.removeCallbacksAndMessages(null)
            updateAutoUi()
        }
    }

    // ================= 🎨 ZERO-LAG AKAZA KEYBOARD =================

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

        // Permanent Number Row
        if (showNumRow) {
            val numRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(40f).toInt()
                )
            }
            val nums = listOf('1','2','3','4','5','6','7','8','9','0')
            val syms = listOf("!","@","#","$","%","^","&","*","(",")")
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

        // Middle Container (Cached)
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

        // Bottom Row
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
        btnMode?.setOnClickListener { toggleMiddleMode(MODE_SYMBOL) }
        btnMode?.setOnLongClickListener { panicStealthLock(); true }

        val btnEmoji = createKeyView(
            label = "😊", bgColor = spaceBg, textColor = theme.keyText,
            strokeColor = strokeColor, strokePx = strokePx, cornerPx = dp(cornerDp),
            textSizeSp = 17f, weight = 0.85f, lighting = lighting, accent = theme.accent, haptic = haptic
        )
        btnEmoji.setOnClickListener { toggleMiddleMode(MODE_EMOJI) }
        btnEmoji.setOnLongClickListener { quickPasteFromClipboard(); true }

        btnAuto = createKeyView(
            label = "⚡",
            bgColor = if (autoSending) theme.accent else spaceBg,
            textColor = if (autoSending) Color.WHITE else theme.keyText,
            strokeColor = strokeColor, strokePx = strokePx, cornerPx = dp(cornerDp),
            textSizeSp = 17f, weight = 0.85f, lighting = lighting, accent = theme.accent, haptic = haptic
        )
        btnAuto?.setOnClickListener { toggleAutoSend() }
        btnAuto?.setOnLongClickListener {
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

        // SPACE Button (Single Tap = Auto Type & Send of Saved TXT)
        btnSpace = createKeyView(
            label = "SPACE • AUTO SEND",
            bgColor = spaceBg, textColor = theme.keyText,
            strokeColor = strokeColor, strokePx = strokePx, cornerPx = dp(cornerDp),
            textSizeSp = 12.5f, weight = 2.9f, lighting = lighting, accent = theme.accent, haptic = haptic
        )
        attachSpacebarTouch(btnSpace!!, haptic)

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
            Toast.makeText(this, if (!loop) "🔁 Loop Mode ON" else "Loop OFF", Toast.LENGTH_SHORT).show()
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
        btnShift?.setOnClickListener {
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
        btnShift?.text = if (isShift) "⬆" else "⇧"
        btnShift?.setTextColor(if (isShift) currentAccent else currentKeyText)
    }

    // ================= ⌫ SMOOTH BACKSPACE & SPACE TRIGGER =================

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

    // SPACE: Single Tap = Auto Type & Send Saved TXT | Swipe Left/Right = Cursor Move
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
                            btnSpace?.text = if (delta < 0) "◀ कर्सर" else "कर्सर ▶"
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    view.animate().scaleX(1f).scaleY(1f).setDuration(50).start()
                    spaceTouchActive = false
                    if (event.action == MotionEvent.ACTION_UP && !spaceMoved) {
                        // SPACE CLICK = AUTO TYPE & SEND SAVED TXT
                        toggleAutoSend()
                    } else {
                        updateAutoUi()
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

    // ================= 🎭 MODES & KEY FACTORY =================

    private fun toggleMiddleMode(targetMode: Int) {
        val prefs = getSharedPreferences("krix", MODE_PRIVATE)
        if (prefs.getBoolean("haptic", true)) {
            btnMode?.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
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
        btnMode?.text = if (isSymbolMode || isEmojiMode) "ABC" else "?123"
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
            listOf("+","-","*","/","=","%","!","@","#","$"),
            listOf("(",")","[","]","{","}","<",">","|","\\"),
            listOf("~","`","^","_",":",";","\"","'","?","€")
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
            listOf("😀","😂","🥰","😍","😎","🤔","😭","😡","🔥","💯"),
            listOf("👍","❤️","🙏","🎉","✨","💀","👑","🚀","⚡","💎"),
            listOf("😊","😉","😴","🤝","👌","💪","🥳","😇","🤩","🤯")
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

    // ================= ⚙️ IN-KEYBOARD STEALTH PANEL =================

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
            text = "⚙️ V3.1 (Saved TXT:${getSavedTxtCount()} | AntiBan:${if (prefs.getBoolean("antiban", true)) "ON" else "OFF"} | Loop:${if (prefs.getBoolean("loop_mode", false)) "ON" else "OFF"})"
            setTextColor(theme.accent)
            textSize = 12f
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
                    cornerPx = dp(8f), textSizeSp = 13f, lighting = 0,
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
                    Toast.makeText(this, "🔀 Shuffled!", Toast.LENGTH_SHORT).show()
                }
            }
        ))

        addGridRow(listOf(
            "⚡ Speed" to {
                val cur = prefs.getInt("speed_ms", 18)
                val next = when {
                    cur <= 8 -> 18
                    cur <= 22 -> 45
                    cur <= 55 -> 5
                    else -> 12
                }
                prefs.edit().putInt("speed_ms", next).apply()
                Toast.makeText(this, "Speed: ${next}ms", Toast.LENGTH_SHORT).show()
                setInputView(onCreateInputView())
            },
            "🛡️ AntiBan:${if (prefs.getBoolean("antiban", true)) "ON" else "OFF"}" to {
                val cur = prefs.getBoolean("antiban", true)
                prefs.edit().putBoolean("antiban", !cur).apply()
                setInputView(onCreateInputView())
            },
            "🔥 Burst:${if (prefs.getBoolean("burst_mode", false)) "ON" else "OFF"}" to {
                val cur = prefs.getBoolean("burst_mode", false)
                prefs.edit().putBoolean("burst_mode", !cur).apply()
                setInputView(onCreateInputView())
            }
        ))

        addGridRow(listOf(
            "🔁 Loop:${if (prefs.getBoolean("loop_mode", false)) "ON" else "OFF"}" to {
                val cur = prefs.getBoolean("loop_mode", false)
                prefs.edit().putBoolean("loop_mode", !cur).apply()
                setInputView(onCreateInputView())
            },
            "👻 Jitter:${if (prefs.getBoolean("jitter", true)) "ON" else "OFF"}" to {
                val cur = prefs.getBoolean("jitter", true)
                prefs.edit().putBoolean("jitter", !cur).apply()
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
                Toast.makeText(this, "Input Cleared!", Toast.LENGTH_SHORT).show()
            },
            "🧹 Clear TXT" to {
                lines.clear(); currentIndex = 0; autoSending = false
                runToken++
                handler.removeCallbacksAndMessages(null)
                clearSavedTxt()
                updateAutoUi()
                Toast.makeText(this, "Saved TXT Cleared!", Toast.LENGTH_SHORT).show()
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

    // ================= ⚡ SPACE-TRIGGER AUTO ENGINE =================

    private fun updateAutoUi() {
        val text = if (autoSending) {
            "⏹ STOP (${(lines.size - currentIndex).coerceAtLeast(0)} बचे)"
        } else {
            "SPACE • AUTO SEND"
        }
        btnSpace?.text = text
        val prefs = getSharedPreferences("krix", MODE_PRIVATE)
        val keyOpacity = prefs.getInt("key_opacity", 92)
        val spaceBg = applyAlpha(themes[prefs.getInt("theme_index", 1).coerceIn(0, themes.size - 1)].spaceBg, keyOpacity)
        btnAuto?.background = buildKeyStateDrawable(
            if (autoSending) currentAccent else spaceBg,
            0, Color.TRANSPARENT, dp(10f), 0, currentAccent
        )
        btnAuto?.setTextColor(if (autoSending) Color.WHITE else currentKeyText)
    }

    private fun toggleAutoSend() {
        val prefs = getSharedPreferences("krix", MODE_PRIVATE)

        if (!autoSending) {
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
                Toast.makeText(this, "Pehle TXT file load/save karo!", Toast.LENGTH_SHORT).show()
                return
            }

            autoSending = true
            if (currentIndex >= lines.size) currentIndex = 0
            if (prefs.getBoolean("shuffle_mode", false)) Collections.shuffle(lines)
            updateAutoUi()
            startAutoTypeAndSend()
        } else {
            autoSending = false
            runToken++
            handler.removeCallbacksAndMessages(null)
            updateAutoUi()
            Toast.makeText(this, "STOPPED (${(lines.size - currentIndex).coerceAtLeast(0)} बचे)", Toast.LENGTH_SHORT).show()
        }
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
                        Toast.makeText(this@TxtAutoKeyboardService, "TXT DONE ✅", Toast.LENGTH_SHORT).show()
                        return
                    }
                }

                val msg = lines[currentIndex]
                currentIndex++
                updateAutoUi()
                typeMessageFast(msg, token)
            }
        }
        handler.post(sendRunnable!!)
    }

    private fun typeMessageFast(rawMsg: String, token: Int) {
        val ic = currentInputConnection ?: return
        val prefs = getSharedPreferences("krix", MODE_PRIVATE)

        val burstMode = prefs.getBoolean("burst_mode", false)
        val jitter = prefs.getBoolean("jitter", true)
        val antiBan = prefs.getBoolean("antiban", true)
        val autoClear = prefs.getBoolean("clear_before_type", true)
        val baseDelay = prefs.getInt("speed_ms", 18).coerceAtLeast(1)
        val sendDelay = prefs.getInt("send_delay_ms", 300).coerceAtLeast(100)

        val msg = if (antiBan) injectAntiBan(rawMsg) else rawMsg

        if (autoClear) {
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MOVE_END))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MOVE_END))
            ic.deleteSurroundingText(1000, 0)
        }

        if (burstMode) {
            ic.commitText(msg, 1)
            handler.postDelayed({
                if (autoSending && token == runToken) {
                    sendSmart()
                    handler.postDelayed(sendRunnable!!, sendDelay.toLong())
                }
            }, 50)
            return
        }

        var charIndex = 0
        charRunnable?.let { handler.removeCallbacks(it) }
        charRunnable = object : Runnable {
            override fun run() {
                if (!autoSending || token != runToken) return
                if (charIndex < msg.length) {
                    val ch = msg[charIndex]
                    ic.commitText(ch.toString(), 1)
                    charIndex++
                    var delay = if (jitter && baseDelay > 4) {
                        (baseDelay + Random.nextInt(-2, 4)).coerceAtLeast(2)
                    } else baseDelay
                    if (jitter && (ch == '.' || ch == '!' || ch == '?' || ch == ',')) {
                        delay += Random.nextInt(60, 160)
                    }
                    handler.postDelayed(this, delay.toLong())
                } else {
                    handler.postDelayed({
                        if (autoSending && token == runToken) {
                            sendSmart()
                            handler.postDelayed(sendRunnable!!, sendDelay.toLong())
                        }
                    }, 70)
                }
            }
        }
        handler.post(charRunnable!!)
    }

    private fun injectAntiBan(msg: String): String {
        val invis = charArrayOf('\u200B', '\u200C', '\u200D', '\uFEFF')
        val sb = StringBuilder(msg.length + 8)
        for (ch in msg) {
            sb.append(ch)
            if (ch == ' ' && Random.nextInt(4) == 0) {
                sb.append(invis[Random.nextInt(invis.size)])
            }
        }
        sb.append(invis[Random.nextInt(invis.size)])
        sb.append(invis[Random.nextInt(invis.size)])
        return sb.toString()
    }

    // ✅ FIXED: ic.editorInfo की जगह currentInputEditorInfo इस्तेमाल किया गया है
    private fun sendSmart() {
        val ic = currentInputConnection ?: return
        val action = currentInputEditorInfo?.imeOptions?.and(EditorInfo.IME_MASK_ACTION)
            ?: EditorInfo.IME_ACTION_NONE
        if (action == EditorInfo.IME_ACTION_NONE || action == EditorInfo.IME_ACTION_UNSPECIFIED) {
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
        } else {
            ic.performEditorAction(EditorInfo.IME_ACTION_SEND)
        }
    }

    private fun panicStealthLock() {
        autoSending = false
        runToken++
        handler.removeCallbacksAndMessages(null)
        currentInputConnection?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MOVE_END))
        currentInputConnection?.deleteSurroundingText(1000, 0)
        getSharedPreferences("krix", MODE_PRIVATE).edit().putBoolean("approved", false).apply()
        showingControlPanel = false
        showingKeyEntry = false
        Toast.makeText(this, "🔒 Stealth Lock Activated!", Toast.LENGTH_SHORT).show()
        setInputView(onCreateInputView())
    }

    private fun panicStopAndWipe() {
        autoSending = false
        runToken++
        handler.removeCallbacksAndMessages(null)
        lines.clear()
        currentIndex = 0
        pendingQueue = emptyList()
        clearSavedTxt()
        currentInputConnection?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MOVE_END))
        currentInputConnection?.deleteSurroundingText(1000, 0)
        updateAutoUi()
        Toast.makeText(this, "🚨 PANIC WIPE: All Cleared!", Toast.LENGTH_SHORT).show()
    }

    private fun quickPasteFromClipboard() {
        val text = getClipboardText().trim()
        if (text.isEmpty()) {
            Toast.makeText(this, "Clipboard खाली है!", Toast.LENGTH_SHORT).show()
            return
        }
        commitTextSafe(text)
    }

    private fun commitTextSafe(txt: String) {
        currentInputConnection?.commitText(txt, 1)
    }

    // ================= 🖼️ CUSTOM BG CACHE =================

    private fun loadCustomBgDrawable(): Drawable? {
        val file = File(filesDir, "keyboard_bg.img")
        if (!file.exists()) return null
        val path = file.absolutePath
        if (cachedBgPath == path && cachedBgBitmap != null && !cachedBgBitmap!!.isRecycled) {
            return BitmapDrawable(resources, cachedBgBitmap)
        }
        try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, opts)
            var sample = 1
            val reqW = 1080; val reqH = 800
            while (opts.outWidth / sample > reqW || opts.outHeight / sample > reqH) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bmp = BitmapFactory.decodeFile(path, decodeOpts)
            cachedBgBitmap = bmp
            cachedBgPath = path
            return if (bmp != null) BitmapDrawable(resources, bmp) else null
        } catch (_: Exception) {
            return null
        }
    }

    // ================= 📄 AUTO-SAVE TXT STORAGE =================

    private fun saveLinesToDisk(list: List<String>) {
        try {
            File(filesDir, "queue.txt").writeText(list.joinToString("\n"))
            pendingQueue = list.toList()
        } catch (_: Exception) {}
    }

    private fun getSavedTxtCount(): Int {
        return try {
            val f = File(filesDir, "queue.txt")
            if (f.exists()) f.readLines().count { it.trim().isNotEmpty() } else pendingQueue.size
        } catch (_: Exception) { pendingQueue.size }
    }

    private fun clearSavedTxt() {
        try {
            val f = File(filesDir, "queue.txt")
            if (f.exists()) f.delete()
        } catch (_: Exception) {}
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
            } catch (_: Exception) {}
        }

        val path = getSharedPreferences("krix", MODE_PRIVATE)
            .getString("path", "/storage/emulated/0/MIUI/untitled.txt")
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
        } catch (_: Exception) {}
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
        if (text.isBlank()) {
            Toast.makeText(this, "Clipboard खाली है!", Toast.LENGTH_SHORT).show()
            return
        }
        val newLines = text.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
        if (newLines.isEmpty()) return
        lines.clear()
        lines.addAll(newLines)
        currentIndex = 0
        saveLinesToDisk(newLines)
        Toast.makeText(this, "📋 ${newLines.size} msgs saved!", Toast.LENGTH_SHORT).show()
    }

    // ================= 🔒 APPROVAL LOCK SCREEN =================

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
                        setPackage("com.whatsapp"); addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                } catch (e: Exception) {
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                            setPackage("com.whatsapp.w4b"); addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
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

        tvKeyDisplay = TextView(this).apply {
            text = "• • • •"
            setTextColor(Color.CYAN)
            textSize = 24f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, dp(6f).toInt(), 0, dp(6f).toInt())
        }

        root.addView(tvTitle)
        root.addView(tvKeyDisplay)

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
                        "DEL" -> if (enteredKey.isNotEmpty()) { enteredKey = enteredKey.dropLast(1); updateKeyDisplay() }
                        "PASTE" -> {
                            enteredKey = getClipboardText().trim().filter { it.isDigit() }.take(4)
                            updateKeyDisplay()
                        }
                        else -> if (enteredKey.length < 4) { enteredKey += k; updateKeyDisplay() }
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
            "⬅ Back", 0xFF334155.toInt(), Color.WHITE, Color.TRANSPARENT, 0, dp(10f), 15f, 1f, 0, currentAccent, false
        )
        btnBack.setOnClickListener { showingKeyEntry = false; setInputView(onCreateInputView()) }

        val btnVerify = createKeyView(
            "✅ Verify", 0xFF22C55E.toInt(), Color.WHITE, Color.TRANSPARENT, 0, dp(10f), 15f, 1f, 0, currentAccent, false
        )
        btnVerify.setOnClickListener {
            if (enteredKey.trim() == makeKey(code)) {
                getSharedPreferences("krix", MODE_PRIVATE).edit().putBoolean("approved", true).apply()
                showingKeyEntry = false
                Toast.makeText(this@TxtAutoKeyboardService, "✅ Approved! Unlocked", Toast.LENGTH_SHORT).show()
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
        tvKeyDisplay?.text = enteredKey.padEnd(4, '•').toCharArray().joinToString(" ")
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

        fun replaceQueue(newLines: List<String>) { pendingQueue = newLines }
        fun getQueue(): List<String> = pendingQueue
    }
}
