package com.example.txtkeyboard

import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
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
import java.util.HashMap
import kotlin.random.Random

class TxtAutoKeyboardService : InputMethodService() {

    companion object {
        @Volatile
        var pendingQueue: List<String> = emptyList()

        fun replaceQueue(list: List<String>) {
            pendingQueue = list.toList()
        }

        fun replaceQueue(context: Context, list: List<String>) {
            pendingQueue = list.toList()
            try {
                if (!context.filesDir.exists()) context.filesDir.mkdirs()
                val f = File(context.filesDir, "queue.txt")
                f.writeText(list.joinToString("\n"), Charsets.UTF_8)
            } catch (_: Exception) {}
        }

        fun getQueue(): List<String> {
            return pendingQueue
        }

        fun clearQueue() {
            pendingQueue = emptyList()
        }
    }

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
            autoSending = false
            runToken++
            handler.removeCallbacksAndMessages(null)
            cleanupWrongChar()
            if (::btnSpace.isInitialized) updateAutoUi()
        }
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
        btnMode.setOnClickListener { toggleMiddleMode(MODE_SYMBOL) }
        btnMode.setOnLongClickListener { panicStealthLock(); true }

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
                    if (wasBeforeRepeat) {
                        currentInputConnection?.deleteSurroundingText(1, 0)
                    }
                    true
                }
                else -> false
            }
        }
    }

    private val MODE_QWERTY = 0
    private val MODE_SYMBOL = 1
    private val MODE_EMOJI = 2

    private fun toggleMiddleMode(target: Int) {
        when (target) {
            MODE_SYMBOL -> {
                isSymbolMode = !isSymbolMode
                isEmojiMode = false
            }
            MODE_EMOJI -> {
                isEmojiMode = !isEmojiMode
                isSymbolMode = false
            }
            else -> {
                isSymbolMode = false
                isEmojiMode = false
            }
        }
        updateMiddleContainerVisibility()
    }

    private fun updateMiddleContainerVisibility() {
        qwertyContainer?.visibility = if (!isSymbolMode && !isEmojiMode) View.VISIBLE else View.GONE
        symbolContainer?.visibility = if (isSymbolMode) View.VISIBLE else View.GONE
        emojiContainer?.visibility = if (isEmojiMode) View.VISIBLE else View.GONE
        if (::btnMode.isInitialized) {
            btnMode.text = if (isSymbolMode) "ABC" else "?123"
        }
    }

    private fun buildSymbolContainer(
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
        val rows = listOf(
            listOf("!", "@", "#", "$", "%", "^", "&", "*", "(", ")"),
            listOf("-", "_", "=", "+", "[", "]", "{", "}", "\\", "|"),
            listOf(";", ":", "'", "\"", "<", ">", "/", "?", "~", "`")
        )
        for (r in rows) {
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(45f).toInt()).apply {
                    setMargins(0, dp(3f).toInt(), 0, 0)
                }
            }
            for (sym in r) {
                val b = createKeyView(
                    label = sym, bgColor = keyBg, textColor = textColor,
                    strokeColor = strokeColor, strokePx = strokePx, cornerPx = dp(cornerDp),
                    lighting = lighting, accent = accent, haptic = haptic
                )
                b.setOnClickListener { commitTextSafe(sym) }
                rowLayout.addView(b)
            }
            container.addView(rowLayout)
        }
        return container
    }

    private fun buildEmojiContainer(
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
        val rows = listOf(
            listOf("😀", "😂", "😍", "🥰", "😎", "😭", "😡", "🤔"),
            listOf("👍", "👎", "🔥", "❤️", "💯", "🎉", "🙏", "✨"),
            listOf("⚡", "🚀", "👑", "💀", "🤡", "🤝", "👀", "✅")
        )
        for (r in rows) {
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(45f).toInt()).apply {
                    setMargins(0, dp(3f).toInt(), 0, 0)
                }
            }
            for (em in r) {
                val b = createKeyView(
                    label = em, bgColor = keyBg, textColor = textColor,
                    strokeColor = strokeColor, strokePx = strokePx, cornerPx = dp(cornerDp),
                    textSizeSp = 19f, lighting = lighting, accent = accent, haptic = haptic
                )
                b.setOnClickListener { commitTextSafe(em) }
                rowLayout.addView(b)
            }
            container.addView(rowLayout)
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
        textSizeSp: Float = 16f,
        weight: Float = 1f,
        lighting: Int = 0,
        accent: Int = 0xFFEF4444.toInt(),
        haptic: Boolean = true
    ): TextView {
        val normalBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerPx
            setColor(bgColor)
            if (strokePx > 0) setStroke(strokePx, strokeColor)
        }
        val pressedBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerPx
            setColor(if (lighting > 0) applyAlpha(accent, 75) else applyAlpha(0xFFFFFFFF.toInt(), 30))
            if (strokePx > 0) setStroke(strokePx, if (lighting > 0) accent else strokeColor)
        }
        val stateList = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressedBg)
            addState(intArrayOf(), normalBg)
        }

        return TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            textSize = textSizeSp
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(textColor)
            background = stateList
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight).apply {
                setMargins(dp(2f).toInt(), dp(1f).toInt(), dp(2f).toInt(), dp(1f).toInt())
            }
        }
    }

    private fun attachSpacebarTouch(v: TextView, haptic: Boolean) {
        v.setOnClickListener {
            if (haptic) v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            commitTextSafe(" ")
        }
        v.setOnLongClickListener {
            toggleAutoSend()
            true
        }
    }

    private fun toggleAutoSend() {
        if (autoSending) {
            autoSending = false
            runToken++
            handler.removeCallbacksAndMessages(null)
            cleanupWrongChar()
            updateAutoUi()
            Toast.makeText(this, "Auto-Send Stopped", Toast.LENGTH_SHORT).show()
            return
        }

        loadTxtFile(forceReload = false)
        if (lines.isEmpty()) {
            Toast.makeText(this, "No TXT lines found!", Toast.LENGTH_SHORT).show()
            return
        }

        autoSending = true
        runToken++
        updateAutoUi()
        startAutoSequence(runToken)
    }

    private fun startAutoSequence(token: Int) {
        if (!autoSending || token != runToken) return
        val prefs = getSharedPreferences("krix", MODE_PRIVATE)
        val loop = prefs.getBoolean("loop_mode", false)

        if (currentIndex >= lines.size) {
            if (loop) {
                currentIndex = 0
            } else {
                autoSending = false
                updateAutoUi()
                Toast.makeText(this, "Done sending all lines!", Toast.LENGTH_SHORT).show()
                return
            }
        }

        val line = lines[currentIndex]
        currentIndex++
        typeLineCharByChar(line, token)
    }

    private fun typeLineCharByChar(line: String, token: Int) {
        var charIdx = 0
        val r = object : Runnable {
            override fun run() {
                if (!autoSending || token != runToken) return
                if (charIdx < line.length) {
                    val ch = line[charIdx]
                    commitTextSafe(ch.toString())
                    val targetView = letterButtons[ch.lowercaseChar()] ?: numButtons[ch]
                    targetView?.let { v ->
                        v.animate().scaleX(0.9f).scaleY(0.9f).setDuration(45).withEndAction {
                            v.animate().scaleX(1f).scaleY(1f).setDuration(55).start()
                        }.start()
                    }
                    charIdx++
                    handler.postDelayed(this, Random.nextLong(50L, 110L))
                } else {
                    handler.postDelayed({
                        if (!autoSending || token != runToken) return@postDelayed
                        sendSmart()
                        sendRunnable = Runnable { startAutoSequence(token) }
                        handler.postDelayed(sendRunnable!!, 450L)
                    }, 120L)
                }
            }
        }
        charRunnable = r
        handler.postDelayed(r, 40L)
    }

    private fun updateAutoUi() {
        if (!::btnAuto.isInitialized || !::btnSpace.isInitialized) return
        if (autoSending) {
            btnAuto.text = "■"
            btnAuto.setTextColor(Color.parseColor("#EF4444"))
            btnSpace.text = "AUTO ($currentIndex/${lines.size})"
        } else {
            btnAuto.text = "⚡"
            btnAuto.setTextColor(currentKeyText)
            btnSpace.text = "SPACE"
        }
    }

    private fun commitTextSafe(text: String) {
        currentInputConnection?.commitText(text, 1)
    }

    private fun sendSmart() {
        val ic = currentInputConnection ?: return
        val ok = ic.performEditorAction(EditorInfo.IME_ACTION_SEND)
        if (!ok) {
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
        }
    }

    private fun quickPasteFromClipboard() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val clip = cm.primaryClip ?: return
        if (clip.itemCount > 0) {
            val txt = clip.getItemAt(0).text?.toString() ?: return
            commitTextSafe(txt)
        }
    }

    private fun panicStealthLock() {
        autoSending = false
        runToken++
        handler.removeCallbacksAndMessages(null)
        getSharedPreferences("krix", MODE_PRIVATE).edit().putBoolean("approved", false).apply()
        setInputView(onCreateInputView())
    }

    private fun loadCustomBgDrawable(): Drawable? {
        return try {
            val prefs = getSharedPreferences("krix", MODE_PRIVATE)
            val path = prefs.getString("bg_image_path", null) ?: return null
            val f = File(path)
            if (f.exists()) {
                val bmp: Bitmap = BitmapFactory.decodeFile(f.absolutePath) ?: return null
                BitmapDrawable(resources, bmp)
            } else null
        } catch (_: Exception) {
            null
        }
    }

    private fun loadTxtFile(forceReload: Boolean = false) {
        if (forceReload) {
            lines.clear()
            currentIndex = 0
        } else if (lines.isNotEmpty()) {
            return
        }

        // First check live in-memory queue from MainActivity
        if (pendingQueue.isNotEmpty()) {
            lines.addAll(pendingQueue.map { it.trim() }.filter { it.isNotEmpty() })
            if (lines.isNotEmpty()) return
        }

        val internalFile = File(filesDir, "queue.txt")
        if (internalFile.exists()) {
            try {
                internalFile.forEachLine(Charsets.UTF_8) { l ->
                    val t = l.trim()
                    if (t.isNotEmpty()) lines.add(t)
                }
                if (lines.isNotEmpty()) return
            } catch (_: Exception) {}
        }

        val path = getSharedPreferences("krix", MODE_PRIVATE)
            .getString("path", "/storage/emulated/0/MIUI/untitled.txt") ?: ""
        try {
            val f = File(path)
            if (f.exists() && f.canRead()) {
                BufferedReader(FileReader(f)).use { br ->
                    while (true) {
                        val l = br.readLine() ?: break
                        if (l.trim().isNotEmpty()) lines.add(l.trim())
                    }
                }
            }
        } catch (_: Exception) {}
    }

    private fun typeLineCharByChar(line: String, token: Int) {
        var charIdx = 0
        val r = object : Runnable {
            override fun run() {
                if (!autoSending || token != runToken) return
                if (charIdx < line.length) {
                    val ch = line[charIdx]
                    commitTextSafe(ch.toString())

                    // Animate key clearly when auto-typing
                    val targetView = letterButtons[ch.lowercaseChar()] ?: numButtons[ch]
                    targetView?.post {
                        targetView.animate().cancel()
                        targetView.animate()
                            .scaleX(0.84f)
                            .scaleY(0.84f)
                            .translationY(dp(2f))
                            .setDuration(55)
                            .withEndAction {
                                targetView.animate()
                                    .scaleX(1f)
                                    .scaleY(1f)
                                    .translationY(0f)
                                    .setDuration(75)
                                    .start()
                            }
                            .start()
                    }

                    charIdx++
                    val charDelay = if (ch == ' ') Random.nextLong(110L, 180L) else Random.nextLong(70L, 135L)
                    handler.postDelayed(this, charDelay)
                } else {
                    handler.postDelayed({
                        if (!autoSending || token != runToken) return@postDelayed
                        sendSmart()
                        sendRunnable = Runnable { startAutoSequence(token) }
                        handler.postDelayed(sendRunnable!!, 550L)
                    }, 180L)
                }
            }
        }
        charRunnable = r
        handler.postDelayed(r, 80L)
    }

    private fun showKeyEntryScreen(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0D0507"))
            setPadding(dp(10f).toInt(), dp(12f).toInt(), dp(10f).toInt(), dp(12f).toInt())
        }

        tvKeyDisplay = TextView(this).apply {
            text = if (enteredKey.isEmpty()) "Enter Key" else enteredKey
            gravity = Gravity.CENTER
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setPadding(0, dp(8f).toInt(), 0, dp(12f).toInt())
        }
        root.addView(tvKeyDisplay)

        val rows = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf("CLR", "0", "OK")
        )

        for (r in rows) {
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(46f).toInt()
                ).apply { setMargins(0, dp(3f).toInt(), 0, 0) }
            }
            for (item in r) {
                val btnBg = when (item) {
                    "OK" -> Color.parseColor("#10B981")
                    "CLR" -> Color.parseColor("#EF4444")
                    else -> Color.parseColor("#241117")
                }
                val b = createKeyView(
                    label = item,
                    bgColor = btnBg,
                    textColor = Color.WHITE,
                    strokeColor = Color.parseColor("#6B1D2F"),
                    strokePx = dp(1f).toInt().coerceAtLeast(1),
                    cornerPx = dp(8f),
                    textSizeSp = 16f
                )
                b.setOnClickListener {
                    when (item) {
                        "CLR" -> {
                            enteredKey = ""
                            tvKeyDisplay?.text = "Enter Key"
                        }
                        "OK" -> {
                            if (enteredKey.isNotEmpty()) {
                                getSharedPreferences("krix", MODE_PRIVATE)
                                    .edit()
                                    .putBoolean("approved", true)
                                    .putString("license_key", enteredKey)
                                    .apply()
                                showingKeyEntry = false
                                enteredKey = ""
                                Toast.makeText(this, "Keyboard Unlocked!", Toast.LENGTH_SHORT).show()
                                setInputView(onCreateInputView())
                            } else {
                                Toast.makeText(this, "Pehle key daalo!", Toast.LENGTH_SHORT).show()
                            }
                        }
                        else -> {
                            if (enteredKey.length < 16) {
                                enteredKey += item
                                tvKeyDisplay?.text = enteredKey
                            }
                        }
                    }
                }
                rowLayout.addView(b)
            }
            root.addView(rowLayout)
        }

        val btnBack = TextView(this).apply {
            text = "← Cancel"
            gravity = Gravity.CENTER
            textSize = 14f
            setTextColor(Color.parseColor("#94A3B8"))
            setPadding(0, dp(10f).toInt(), 0, dp(4f).toInt())
            setOnClickListener {
                showingKeyEntry = false
                enteredKey = ""
                setInputView(onCreateInputView())
            }
        }
        root.addView(btnBack)
        return root
    }

    private fun showInKeyboardControlPanel(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0F172A"))
            setPadding(dp(12f).toInt(), dp(12f).toInt(), dp(12f).toInt(), dp(12f).toInt())
        }
        val btnClose = TextView(this).apply {
            text = "← Back to Keyboard"
            gravity = Gravity.CENTER
            textSize = 16f
            setTextColor(Color.WHITE)
            setPadding(0, dp(12f).toInt(), 0, dp(12f).toInt())
            setOnClickListener {
                showingControlPanel = false
                setInputView(onCreateInputView())
            }
        }
        root.addView(btnClose)
        return root
    }

    private fun applyAlpha(color: Int, opacityPercent: Int): Int {
        val alpha = (opacityPercent.coerceIn(0, 100) * 255 / 100)
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density
}
