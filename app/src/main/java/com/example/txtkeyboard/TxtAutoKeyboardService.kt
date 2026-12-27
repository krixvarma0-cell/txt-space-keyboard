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

    // 0 = OFF, 1 = PASTE (1-shot), 2 = TYPE (A-Z animated word-by-word)
    private var autoMode = 0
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
    private var currentAccent = 0xFF3B82F6.toInt()
    private var currentKeyText = 0xFFF8FAFC.toInt()
    private var currentKeyBg = 0xFF1E293B.toInt()
    private var currentStrokeColor = 0xFF334155.toInt()
    private var currentCornerPx = 0f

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
        val funcKeyBg: Int,
        val keyText: Int,
        val borderColor: Int,
        val accent: Int,
        val spaceBg: Int
    )

    private val themes = listOf(
        ThemeConfig("Obsidian Pro", 0xFF0A0F1A.toInt(), 0xFF111827.toInt(), 0xFF1E293B.toInt(), 0xFF162032.toInt(), 0xFFF8FAFC.toInt(), 0xFF334155.toInt(), 0xFF3B82F6.toInt(), 0xFF1E293B.toInt()),
        ThemeConfig("Carbon Crimson", 0xFF0D0507.toInt(), 0xFF1A0B10.toInt(), 0xFF26131A.toInt(), 0xFF1D0D13.toInt(), 0xFFF8FAFC.toInt(), 0xFF6B1D2F.toInt(), 0xFFEF4444.toInt(), 0xFF211016.toInt()),
        ThemeConfig("Pure Studio", 0xFFEFF3F8.toInt(), 0xFFE2E8F0.toInt(), 0xFFFFFFFF.toInt(), 0xFFD5DCE6.toInt(), 0xFF0F172A.toInt(), 0xFFCBD5E1.toInt(), 0xFF2563EB.toInt(), 0xFFFFFFFF.toInt()),
        ThemeConfig("Emerald Stealth", 0xFF061311.toInt(), 0xFF0B211E.toInt(), 0xFF12322D.toInt(), 0xFF0D2622.toInt(), 0xFFECFDF5.toInt(), 0xFF1F544C.toInt(), 0xFF10B981.toInt(), 0xFF102C28.toInt()),
        ThemeConfig("Cyber Violet", 0xFF090312.toInt(), 0xFF150828.toInt(), 0xFF220E3F.toInt(), 0xFF1A0A31.toInt(), 0xFFF5F3FF.toInt(), 0xFF6D28D9.toInt(), 0xFFA855F7.toInt(), 0xFF1E0C38.toInt())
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
        if (autoMode != 0) {
            stopAutoMode()
        }
    }

    private fun stopAutoMode() {
        autoMode = 0
        runToken++
        handler.removeCallbacksAndMessages(null)
        cleanupWrongChar()
        if (::btnSpace.isInitialized) updateAutoUi()
    }

    private fun cleanupWrongChar() {
        val wrong = lastWrongTypedChar
        if (wrong != null) {
            currentInputConnection?.deleteSurroundingText(1, 0)
            lastWrongTypedChar = null
        }
    }

    private fun buildModernKeyboard(): View {
        val prefs = getSharedPreferences("krix", MODE_PRIVATE)
        val themeIndex = prefs.getInt("theme_index", 0).coerceIn(0, themes.size - 1)
        val theme = themes[themeIndex]
        currentAccent = theme.accent
        currentKeyText = theme.keyText

        val bgOpacity = prefs.getInt("bg_opacity", 98)
        val keyOpacity = prefs.getInt("key_opacity", 96)
        val cornerDp = prefs.getFloat("corner_radius", 12f)
        currentCornerPx = dp(cornerDp)
        val showNumRow = prefs.getBoolean("permanent_num_row", true)
        val haptic = prefs.getBoolean("haptic", true)

        val bgStart = applyAlpha(theme.bgStart, bgOpacity)
        val bgEnd = applyAlpha(theme.bgEnd, bgOpacity)
        val keyBg = applyAlpha(theme.keyBg, keyOpacity)
        val funcKeyBg = applyAlpha(theme.funcKeyBg, keyOpacity)
        val spaceBg = applyAlpha(theme.spaceBg, keyOpacity)
        val strokeColor = applyAlpha(theme.borderColor, 55)
        val strokePx = dp(0.9f).toInt().coerceAtLeast(1)

        currentKeyBg = keyBg
        currentStrokeColor = strokeColor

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
                setBackgroundColor(applyAlpha(theme.bgStart, 45))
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
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(bgStart, bgEnd)
                )
            }
            setPadding(dp(5f).toInt(), dp(6f).toInt(), dp(5f).toInt(), dp(8f).toInt())
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        }

        if (showNumRow) {
            val numRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(38f).toInt()
                ).apply { setMargins(0, 0, 0, dp(2f).toInt()) }
            }
            val nums = listOf('1','2','3','4','5','6','7','8','9','0')
            val syms = listOf("!","@","#","$","%","^","&","*","(",")")
            for (i in nums.indices) {
                val ch = nums[i]
                val b = createKeyView(
                    label = makeSuperscriptLabel(ch.toString(), syms[i]),
                    bgColor = funcKeyBg,
                    textColor = theme.keyText,
                    strokeColor = strokeColor,
                    strokePx = strokePx,
                    cornerPx = currentCornerPx,
                    textSizeSp = 15f,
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

        qwertyContainer = buildQWERTYContainer(keyBg, funcKeyBg, theme.keyText, strokeColor, strokePx, cornerDp, haptic)
        symbolContainer = buildSymbolContainer(keyBg, theme.keyText, strokeColor, strokePx, cornerDp, haptic)
        emojiContainer = buildEmojiContainer(keyBg, theme.keyText, strokeColor, strokePx, cornerDp, haptic)

        middleContainer.addView(qwertyContainer)
        middleContainer.addView(symbolContainer)
        middleContainer.addView(emojiContainer)
        root.addView(middleContainer)
        updateMiddleContainerVisibility()

        val bottomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48f).toInt()
            )
            setPadding(0, dp(4f).toInt(), 0, 0)
        }

        btnMode = createKeyView(
            label = "?123", bgColor = funcKeyBg, textColor = theme.keyText,
            strokeColor = strokeColor, strokePx = strokePx, cornerPx = currentCornerPx,
            textSizeSp = 13f, weight = 1.25f, haptic = haptic, isBold = true
        )
        btnMode.setOnClickListener { toggleMiddleMode(MODE_SYMBOL) }
        btnMode.setOnLongClickListener { panicStealthLock(); true }

        val btnEmoji = createKeyView(
            label = "😊", bgColor = funcKeyBg, textColor = theme.keyText,
            strokeColor = strokeColor, strokePx = strokePx, cornerPx = currentCornerPx,
            textSizeSp = 16f, weight = 0.85f, haptic = haptic
        )
        btnEmoji.setOnClickListener { toggleMiddleMode(MODE_EMOJI) }
        btnEmoji.setOnLongClickListener { quickPasteFromClipboard(); true }

        btnAuto = createKeyView(
            label = "⚙",
            bgColor = funcKeyBg,
            textColor = theme.keyText,
            strokeColor = strokeColor, strokePx = strokePx, cornerPx = currentCornerPx,
            textSizeSp = 16f, weight = 0.85f, haptic = haptic
        )
        btnAuto.setOnClickListener { cycleSpaceAutoMode() }
        btnAuto.setOnLongClickListener {
            showingControlPanel = true
            setInputView(onCreateInputView())
            true
        }

        btnSpace = createKeyView(
            label = "SPACE",
            bgColor = spaceBg, textColor = theme.keyText,
            strokeColor = strokeColor, strokePx = strokePx, cornerPx = currentCornerPx,
            textSizeSp = 12.5f, weight = 3.5f, haptic = haptic, isBold = true
        )
        attachSpacebarTouch(btnSpace, haptic)

        val btnDot = createKeyView(
            label = ".", bgColor = funcKeyBg, textColor = theme.keyText,
            strokeColor = strokeColor, strokePx = strokePx, cornerPx = currentCornerPx,
            textSizeSp = 18f, weight = 0.8f, haptic = haptic, isBold = true
        )
        btnDot.setOnClickListener { commitTextSafe(".") }

        val btnEnter = createKeyView(
            label = "➤", bgColor = theme.accent, textColor = Color.WHITE,
            strokeColor = Color.TRANSPARENT, strokePx = 0, cornerPx = currentCornerPx,
            textSizeSp = 18f, weight = 1.25f, haptic = haptic, isBold = true
        )
        btnEnter.setOnClickListener { sendSmart() }
        btnEnter.setOnLongClickListener {
            val loop = prefs.getBoolean("loop_mode", false)
            prefs.edit().putBoolean("loop_mode", !loop).apply()
            Toast.makeText(this, if (!loop) "🔁 Loop ON" else "Loop OFF", Toast.LENGTH_SHORT).show()
            true
        }

        bottomRow.addView(btnMode)
        bottomRow.addView(btnEmoji)
        bottomRow.addView(btnAuto)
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
        keyBg: Int, funcKeyBg: Int, textColor: Int, strokeColor: Int, strokePx: Int,
        cornerDp: Float, haptic: Boolean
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
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48f).toInt()).apply {
                setMargins(0, dp(3f).toInt(), 0, 0)
            }
        }
        for (c in "qwertyuiop") {
            val b = createKeyView(
                label = c.toString(), bgColor = keyBg, textColor = textColor,
                strokeColor = strokeColor, strokePx = strokePx, cornerPx = dp(cornerDp),
                textSizeSp = 19f, haptic = haptic
            )
            b.setOnClickListener { handleLetterClick(c) }
            letterButtons[c] = b
            r1.addView(b)
        }
        container.addView(r1)

        val r2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48f).toInt()).apply {
                setMargins(0, dp(4f).toInt(), 0, 0)
            }
            setPadding(dp(16f).toInt(), 0, dp(16f).toInt(), 0)
        }
        for (c in "asdfghjkl") {
            val b = createKeyView(
                label = c.toString(), bgColor = keyBg, textColor = textColor,
                strokeColor = strokeColor, strokePx = strokePx, cornerPx = dp(cornerDp),
                textSizeSp = 19f, haptic = haptic
            )
            b.setOnClickListener { handleLetterClick(c) }
            letterButtons[c] = b
            r2.addView(b)
        }
        container.addView(r2)

        val r3 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48f).toInt()).apply {
                setMargins(0, dp(4f).toInt(), 0, 0)
            }
        }
        btnShift = createKeyView(
            label = "⇧", bgColor = funcKeyBg, textColor = textColor,
            strokeColor = strokeColor, strokePx = strokePx, cornerPx = dp(cornerDp),
            textSizeSp = 18f, weight = 1.45f, haptic = haptic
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
                textSizeSp = 19f, haptic = haptic
            )
            b.setOnClickListener { handleLetterClick(c) }
            letterButtons[c] = b
            r3.addView(b)
        }

        val btnBack = createKeyView(
            label = "⌫", bgColor = funcKeyBg, textColor = textColor,
            strokeColor = strokeColor, strokePx = strokePx, cornerPx = dp(cornerDp),
            textSizeSp = 18f, weight = 1.45f, haptic = haptic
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
        btnShift.text = if (isShift) "⬆" else "⇧"
        btnShift.setTextColor(if (isShift) currentAccent else currentKeyText)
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
                    if (!spaceTouchActive || autoMode != 0) return@setOnTouchListener true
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
                        cycleSpaceAutoMode()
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
        if (prefs.getBoolean("haptic", true)) {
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
        cornerDp: Float, haptic: Boolean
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
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48f).toInt()).apply {
                    setMargins(0, dp(3f).toInt(), 0, 0)
                }
            }
            for (sym in rowList) {
                val b = createKeyView(
                    label = sym, bgColor = keyBg, textColor = textColor,
                    strokeColor = strokeColor, strokePx = strokePx, cornerPx = dp(cornerDp),
                    haptic = haptic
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
        cornerDp: Float, haptic: Boolean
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
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48f).toInt()).apply {
                    setMargins(0, dp(3f).toInt(), 0, 0)
                }
            }
            for (em in rowList) {
                val b = createKeyView(
                    label = em, bgColor = keyBg, textColor = textColor,
                    strokeColor = strokeColor, strokePx = strokePx, cornerPx = dp(cornerDp),
                    textSizeSp = 19f, haptic = haptic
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
        haptic: Boolean,
        isBold: Boolean = false
    ): TextView {
        return TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            setTextColor(textColor)
            textSize = textSizeSp
            if (isBold) setTypeface(null, Typeface.BOLD)
            includeFontPadding = false
            isClickable = true
            isFocusable = true
            setPadding(0, 0, 0, 0)
            background = buildKeyStateDrawable(bgColor, strokePx, strokeColor, cornerPx)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight).apply {
                setMargins(dp(2.5f).toInt(), 0, dp(2.5f).toInt(), 0)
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
        bgColor: Int, strokePx: Int, strokeColor: Int, cornerPx: Float
    ): StateListDrawable {
        val normal = GradientDrawable().apply {
            setColor(bgColor)
            cornerRadius = cornerPx
            if (strokePx > 0) setStroke(strokePx, strokeColor)
        }
        val pressed = GradientDrawable().apply {
            setColor(lightenColor(bgColor, 1.35f))
            cornerRadius = cornerPx
            if (strokePx > 0) setStroke(strokePx, currentAccent)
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

    // Visual A-Z keypress animation with accent glow highlight
    private fun pressKeyHumanWobble(ch: Char) {
        val lower = ch.lowercaseChar()
        val targetView: TextView? = when {
            lower in 'a'..'z' -> letterButtons[lower]
            ch in '0'..'9' -> numButtons[ch]
            ch == ' ' && ::btnSpace.isInitialized -> btnSpace
            else -> null
        }
        val view = targetView ?: return

        val isSpace = (view === btnSpace)
        val glowBg = GradientDrawable().apply {
            setColor(applyAlpha(currentAccent, 85))
            cornerRadius = currentCornerPx
            setStroke(dp(1.5f).toInt().coerceAtLeast(2), currentAccent)
        }
        val restoreBg = buildKeyStateDrawable(currentKeyBg, dp(0.9f).toInt().coerceAtLeast(1), currentStrokeColor, currentCornerPx)

        val tilt = if (Random.nextBoolean()) Random.nextFloat() * 3.0f + 1.0f else -(Random.nextFloat() * 3.0f + 1.0f)
        view.animate().cancel()
        if (!isSpace) {
            view.background = glowBg
            view.setTextColor(Color.WHITE)
        }
        view.animate()
            .scaleX(0.86f)
            .scaleY(0.86f)
            .rotation(if (isSpace) 0f else tilt)
            .translationY(dp(2.5f))
            .setDuration(42)
            .withEndAction {
                view.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .rotation(0f)
                    .translationY(0f)
                    .setDuration(75)
                    .withEndAction {
                        if (!isSpace) {
                            view.background = restoreBg
                            view.setTextColor(currentKeyText)
                        }
                    }
                    .start()
            }
            .start()
    }

    private fun showInKeyboardControlPanel(): View {
        val prefs = getSharedPreferences("krix", MODE_PRIVATE)
        val themeIndex = prefs.getInt("theme_index", 0).coerceIn(0, themes.size - 1)
        val theme = themes[themeIndex]

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(theme.bgStart, theme.bgEnd)
            )
            setPadding(dp(10f).toInt(), dp(8f).toInt(), dp(10f).toInt(), dp(10f).toInt())
        }

        val header = TextView(this).apply {
            text = "PRO PANEL • Lines: ${getSavedTxtCount()} • Speed: ${prefs.getInt("speed_ms", 32)}ms • Theme: ${theme.name}"
            setTextColor(theme.accent)
            textSize = 11.5f
            setTypeface(null, Typeface.BOLD)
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
                    cornerPx = dp(10f), textSizeSp = 12f, haptic = false, isBold = true
                )
                b.setOnClickListener { action() }
                row.addView(b)
            }
            root.addView(row)
        }

        addGridRow(listOf(
            "📂 Load TXT" to {
                loadTxtFile(forceReload = true)
                showingControlPanel = false
                setInputView(onCreateInputView())
            },
            "📋 Load Clip" to {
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
                }
            }
        ))

        addGridRow(listOf(
            "⚡ Speed" to {
                val cur = prefs.getInt("speed_ms", 32)
                val next = when {
                    cur <= 22 -> 42
                    cur <= 50 -> 70
                    cur <= 85 -> 18
                    else -> 32
                }
                prefs.edit().putInt("speed_ms", next).apply()
                setInputView(onCreateInputView())
            },
            "👆 Typo:${if (prefs.getBoolean("human_typo", true)) "ON" else "OFF"}" to {
                val cur = prefs.getBoolean("human_typo", true)
                prefs.edit().putBoolean("human_typo", !cur).apply()
                setInputView(onCreateInputView())
            },
            "🛡 AntiBan:${if (prefs.getBoolean("antiban", true)) "ON" else "OFF"}" to {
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
            "🎨 Theme" to {
                val next = (themeIndex + 1) % themes.size
                prefs.edit().putInt("theme_index", next).apply()
                setInputView(onCreateInputView())
            },
            "🧼 Clear Box" to {
                currentInputConnection?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MOVE_END))
                currentInputConnection?.deleteSurroundingText(1000, 0)
            }
        ))

        addGridRow(listOf(
            "🧹 Clear TXT" to {
                lines.clear(); currentIndex = 0
                stopAutoMode()
                clearSavedTxt()
                setInputView(onCreateInputView())
            },
            "🚨 Panic" to {
                panicStopAndWipe()
                setInputView(onCreateInputView())
            },
            "🔒 Lock" to {
                panicStealthLock()
            }
        ))

        addGridRow(listOf(
            "⬅ Back to Keyboard" to {
                showingControlPanel = false
                setInputView(onCreateInputView())
            }
        ))

        return root
    }

    private fun updateAutoUi() {
        if (!::btnSpace.isInitialized) return
        val prefs = getSharedPreferences("krix", MODE_PRIVATE)
        val theme = themes[prefs.getInt("theme_index", 0).coerceIn(0, themes.size - 1)]
        val keyOpacity = prefs.getInt("key_opacity", 96)
        val spaceBg = applyAlpha(theme.spaceBg, keyOpacity)

        when (autoMode) {
            1 -> {
                btnSpace.text = "⚡ PASTE MODE"
                btnSpace.setTextColor(Color.WHITE)
                btnSpace.background = buildKeyStateDrawable(0xFF2563EB.toInt(), dp(1.2f).toInt(), 0xFF60A5FA.toInt(), currentCornerPx)
            }
            2 -> {
                btnSpace.text = "⌨ A-Z TYPE MODE"
                btnSpace.setTextColor(Color.WHITE)
                btnSpace.background = buildKeyStateDrawable(0xFF059669.toInt(), dp(1.2f).toInt(), 0xFF34D399.toInt(), currentCornerPx)
            }
            else -> {
                btnSpace.text = "SPACE"
                btnSpace.setTextColor(theme.keyText)
                btnSpace.background = buildKeyStateDrawable(spaceBg, dp(0.9f).toInt().coerceAtLeast(1), currentStrokeColor, currentCornerPx)
            }
        }
    }

    // 1st tap = Paste & Send, 2nd tap = A-Z Animated Typing & Send, 3rd tap = Stop
    private fun cycleSpaceAutoMode() {
        val prefs = getSharedPreferences("krix", MODE_PRIVATE)

        if (autoMode == 0) {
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
                commitTextSafe(" ")
                return
            }

            // Switch to Mode 1: Instant Paste & Send
            autoMode = 1
            if (currentIndex >= lines.size) currentIndex = 0
            if (prefs.getBoolean("shuffle_mode", false)) Collections.shuffle(lines)
            updateAutoUi()
            startAutoTypeAndSend()
        } else if (autoMode == 1) {
            // Switch to Mode 2: Animated A-Z Typing & Send
            autoMode = 2
            updateAutoUi()
            startAutoTypeAndSend()
        } else {
            // Stop
            stopAutoMode()
        }
    }

    private fun startAutoTypeAndSend() {
        sendRunnable?.let { handler.removeCallbacks(it) }
        charRunnable?.let { handler.removeCallbacks(it) }

        val token = ++runToken
        val prefs = getSharedPreferences("krix", MODE_PRIVATE)

        sendRunnable = object : Runnable {
            override fun run() {
                if (autoMode == 0 || token != runToken) return

                if (currentIndex >= lines.size) {
                    if (prefs.getBoolean("loop_mode", false)) {
                        currentIndex = 0
                    } else {
                        stopAutoMode()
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

        val isPasteMode = (autoMode == 1)
        val humanTypo = prefs.getBoolean("human_typo", true)
        val antiBan = prefs.getBoolean("antiban", true)
        val autoClear = prefs.getBoolean("clear_before_type", true)
        val baseDelay = prefs.getInt("speed_ms", 32).coerceAtLeast(18)
        val sendDelay = prefs.getInt("send_delay_ms", 420).coerceAtLeast(150)

        val msg = if (antiBan) rawMsg + "\u200B\u200C" else rawMsg

        if (autoClear) {
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MOVE_END))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MOVE_END))
            ic.deleteSurroundingText(1000, 0)
            handler.postDelayed({
                if (autoMode != 0 && token == runToken) {
                    typeMessageLoop(ic, msg, baseDelay, humanTypo, isPasteMode, sendDelay, token)
                }
            }, 60)
            return
        }

        typeMessageLoop(ic, msg, baseDelay, humanTypo, isPasteMode, sendDelay, token)
    }

    private fun typeMessageLoop(
        ic: InputConnection,
        msg: String,
        baseDelay: Int,
        humanTypo: Boolean,
        isPasteMode: Boolean,
        sendDelay: Int,
        token: Int
    ) {
        if (isPasteMode) {
            // Instant 1-shot paste & send
            ic.commitText(msg, 1)
            pressKeyHumanWobble(' ')
            handler.postDelayed({
                if (autoMode != 0 && token == runToken) {
                    sendSmart()
                    handler.postDelayed(sendRunnable!!, sendDelay.toLong())
                }
            }, 85)
            return
        }

        // Animated A-Z letter-by-letter typing with visible glow on keyboard
        var charIndex = 0
        var typosLeft = if (humanTypo) Random.nextInt(0, 2) else 0

        charRunnable?.let { handler.removeCallbacks(it) }
        charRunnable = object : Runnable {
            override fun run() {
                if (autoMode == 0 || token != runToken) {
                    cleanupWrongChar()
                    return
                }

                if (charIndex < msg.length) {
                    val ch = msg[charIndex]
                    val isLetter = ch.isLetter()
                    val canTypo = humanTypo && typosLeft > 0 && isLetter && charIndex in 2..(msg.length - 2)

                    if (canTypo && Random.nextInt(100) < 10) {
                        typosLeft--
                        val wrongChar = ('a' + Random.nextInt(26))
                        lastWrongTypedChar = wrongChar.toString()
                        ic.commitText(wrongChar.toString(), 1)
                        pressKeyHumanWobble(wrongChar)

                        handler.postDelayed({
                            if (autoMode == 0 || token != runToken) {
                                cleanupWrongChar()
                                return@postDelayed
                            }
                            ic.deleteSurroundingText(1, 0)
                            lastWrongTypedChar = null
                            handler.postDelayed({
                                if (autoMode == 0 || token != runToken) return@postDelayed
                                ic.commitText(ch.toString(), 1)
                                pressKeyHumanWobble(ch)
                                charIndex++
                                val nextDelay = (baseDelay + Random.nextInt(10, 35)).toLong()
                                handler.postDelayed(this, nextDelay)
                            }, 75L)
                        }, 110L)
                        return
                    }

                    ic.commitText(ch.toString(), 1)
                    pressKeyHumanWobble(ch)
                    charIndex++

                    val delay = when {
                        ch == ' ' -> baseDelay + Random.nextInt(45, 95)
                        ch == ',' || ch == '.' || ch == '!' || ch == '?' -> baseDelay + Random.nextInt(70, 140)
                        else -> (baseDelay + Random.nextInt(-4, 18)).coerceAtLeast(18)
                    }

                    handler.postDelayed(this, delay.toLong())
                } else {
                    handler.postDelayed({
                        if (autoMode != 0 && token == runToken) {
                            pressKeyHumanWobble(' ')
                            sendSmart()
                            handler.postDelayed(sendRunnable!!, sendDelay.toLong())
                        }
                    }, 120)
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
        stopAutoMode()
        currentInputConnection?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MOVE_END))
        currentInputConnection?.deleteSurroundingText(1000, 0)
        getSharedPreferences("krix", MODE_PRIVATE).edit().putBoolean("approved", false).apply()
        showingControlPanel = false
        showingKeyEntry = false
        setInputView(onCreateInputView())
    }

    private fun panicStopAndWipe() {
        stopAutoMode()
        lines.clear()
        currentIndex = 0
        pendingQueue = emptyList()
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
            setBackgroundColor(0xFF0A0F1A.toInt())
            setPadding(dp(20f).toInt(), dp(20f).toInt(), dp(20f).toInt(), dp(20f).toInt())
        }
        val code = getDeviceCode()

        val tvTitle = TextView(this).apply {
            text = "🔒 Keyboard Locked"
            setTextColor(Color.WHITE)
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(10f).toInt())
        }

        val tvCode = TextView(this).apply {
            text = "Device Code: $code (Tap to Copy)"
            setTextColor(0xFF60A5FA.toInt())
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
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(12f).toInt(), 0, dp(12f).toInt())
            background = GradientDrawable().apply { setColor(0xFF10B981.toInt()); cornerRadius = dp(12f) }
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
            background = GradientDrawable().apply { setColor(0xFF1E293B.toInt()); cornerRadius = dp(12f) }
            setOnClickListener { copyToClipboard("Device Code", code) }
        }

        val btnKey = TextView(this).apply {
            text = "🔑 Approval Key डालो"
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(12f).toInt(), 0, dp(12f).toInt())
            background = GradientDrawable().apply { setColor(0xFF2563EB.toInt()); cornerRadius = dp(12f) }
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
            setBackgroundColor(0xFF0A0F1A.toInt())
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
            setTextColor(0xFF38BDF8.toInt())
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
                    cornerPx = dp(12f), textSizeSp = 16f, haptic = false, isBold = true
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
            "⬅ Back", 0xFF334155.toInt(), Color.WHITE, Color.TRANSPARENT, 0, dp(12f), 15f, 1f, false, true
        )
        btnBack.setOnClickListener { showingKeyEntry = false; setInputView(onCreateInputView()) }

        val btnVerify = createKeyView(
            "✅ Verify", 0xFF10B981.toInt(), Color.WHITE, Color.TRANSPARENT, 0, dp(12f), 15f, 1f, false, true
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
