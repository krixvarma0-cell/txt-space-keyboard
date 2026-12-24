package com.example.txtkeyboard

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.inputmethodservice.InputMethodService
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnimationSet
import android.view.animation.ScaleAnimation
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.io.BufferedReader
import java.io.File
import java.io.FileReader
import java.util.ArrayList
import java.util.HashMap

class TxtAutoKeyboardService : InputMethodService() {

    private val lines = ArrayList<String>()
    private var currentIndex = 0
    private var autoSending = false
    private var isShift = false
    private val handler = Handler(Looper.getMainLooper())
    private var sendRunnable: Runnable? = null
    private var tvStatus: TextView? = null
    private var btnSpace: Button? = null
    private var row1: LinearLayout? = null
    private var row2: LinearLayout? = null
    private var row3: LinearLayout? = null
    private val keyButtons = HashMap<Char, Button>()

    override fun onCreateInputView(): View {
        // 🔒 1. Approval Check (नया जोड़ा गया)
        val approved = getSharedPreferences("krix", MODE_PRIVATE)
            .getBoolean("approved", false)
        if (!approved) {
            return showLockScreen()
        }

        // ✅ 2. आपका पुराना कीबोर्ड कोड
        val root = layoutInflater.inflate(R.layout.keyboard_view, null)

        val btnTxt = root.findViewById<Button>(R.id.btn_upload_txt)
        btnSpace = root.findViewById(R.id.btn_space)
        val btnClear = root.findViewById<Button>(R.id.btn_clear_txt)
        tvStatus = root.findViewById(R.id.tv_status)
        row1 = root.findViewById(R.id.row_qwerty_1)
        row2 = root.findViewById(R.id.row_qwerty_2)
        row3 = root.findViewById(R.id.row_z_to_m)

        val btnShift = root.findViewById<Button>(R.id.btn_shift)
        val btnBack = root.findViewById<Button>(R.id.btn_backspace)
        val btnEnter = root.findViewById<Button>(R.id.btn_enter)
        val btnNum = root.findViewById<Button>(R.id.btn_num_toggle)

        buildKeyboard()

        btnShift?.setOnClickListener {
            isShift = !isShift
            buildKeyboard()
        }

        btnBack?.setOnClickListener {
            currentInputConnection?.deleteSurroundingText(1, 0)
        }

        btnEnter?.setOnClickListener {
            currentInputConnection?.performEditorAction(EditorInfo.IME_ACTION_SEND)
        }

        btnNum?.setOnClickListener { }

        btnTxt.setOnClickListener { loadTxtFile() }

        btnClear.setOnClickListener {
            lines.clear()
            currentIndex = 0
            autoSending = false
            handler.removeCallbacksAndMessages(null)
            updateStatus("TXT: 0 msgs")
            Toast.makeText(this, "TXT Clear!", Toast.LENGTH_SHORT).show()
        }

        btnSpace?.setOnLongClickListener {
            if (lines.isEmpty()) {
                if (pendingQueue.isNotEmpty()) lines.addAll(pendingQueue)
                else {
                    Toast.makeText(this, "Pehle TXT load karo!", Toast.LENGTH_SHORT).show()
                    return@setOnLongClickListener true
                }
            }

            if (!autoSending) {
                autoSending = true
                if (currentIndex >= lines.size) currentIndex = 0
                startAutoTypeAndSend()
            } else {
                autoSending = false
                handler.removeCallbacksAndMessages(null)
                updateStatus("TXT: ${lines.size - currentIndex} bache (STOPPED)")
            }
            true
        }

        btnSpace?.setOnClickListener {
            if (!autoSending) currentInputConnection?.commitText(" ", 1)
        }

        return root
    }

    // ================= 🔒 APPROVAL SYSTEM START =================

    // फोन का 4 अंकों का कोड
    private fun getDeviceCode(): String {
        val id = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ANDROID_ID
        ) ?: "1234567890"
        val num = (id.hashCode().toLong() and 0x7fffffffL) % 10000
        return String.format("%04d", num)
    }

    // Key बनाने का फॉर्मूला: Code × 3 + 5050 (आखिरी 4 अंक)
    private fun makeKey(code: String): String {
        val n = code.toIntOrNull() ?: 0
        val keyNum = (n * 3 + 5050) % 10000
        return String.format("%04d", keyNum)
    }

    // Lock स्क्रीन
    private fun showLockScreen(): View {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.BLACK)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                600
            )
            setPadding(30, 30, 30, 30)
        }

        val code = getDeviceCode()

        val tvTitle = TextView(this).apply {
            text = "🔒 Keyboard Locked"
            setTextColor(Color.WHITE)
            textSize = 20f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 15)
        }

        val tvCode = TextView(this).apply {
            text = "Device Code: $code"
            setTextColor(Color.YELLOW)
            textSize = 22f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 25)
        }

        val btnWa = Button(this).apply {
            text = "📲 WhatsApp पर Approval मांगो"
            setOnClickListener {
                val msg = "Hello Sir, मुझे TxtKeyboard approval चाहिए.\nDevice Code: $code"
                val encoded = Uri.encode(msg)
                val url = "https://wa.me/918708332050?text=$encoded"

                try {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                        setPackage("com.whatsapp")
                    }
                    startActivity(intent)
                } catch (e: Exception) {
                    try {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                            setPackage("com.whatsapp.w4b")
                        }
                        startActivity(intent)
                    } catch (e2: Exception) {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    }
                }
            }
        }

        val btnKey = Button(this).apply {
            text = "🔑 Approval Key डालो"
            setOnClickListener { askKey(code) }
        }

        layout.addView(tvTitle)
        layout.addView(tvCode)
        layout.addView(btnWa)
        layout.addView(btnKey)
        return layout
    }

    // Key पूछने और चेक करने का डायलॉग
    private fun askKey(code: String) {
        val input = EditText(this).apply {
            hint = "4 अंकों की Key"
            inputType = InputType.TYPE_CLASS_NUMBER
        }

        AlertDialog.Builder(this)
            .setTitle("Approval Key डालें")
            .setView(input)
            .setPositiveButton("Verify") { _, _ ->
                val userKey = input.text.toString().trim()
                val realKey = makeKey(code)

                if (userKey == realKey) {
                    getSharedPreferences("krix", MODE_PRIVATE)
                        .edit().putBoolean("approved", true).apply()
                    Toast.makeText(this, "✅ Approved! अब Keyboard चालू है", Toast.LENGTH_LONG).show()
                    handler.postDelayed({
                        setInputView(onCreateInputView())
                    }, 300)
                } else {
                    Toast.makeText(this, "❌ गलत Key!", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ================= 🔒 APPROVAL SYSTEM END =================

    private fun buildKeyboard() {
        row1?.removeAllViews()
        row2?.removeAllViews()
        row3?.removeAllViews()
        keyButtons.clear()

        val row1Chars = "qwertyuiop"
        val row2Chars = "asdfghjkl"
        val row3Chars = "zxcvbnm"

        fun addKeys(row: LinearLayout?, chars: String) {
            row?.let {
                for (c in chars) {
                    val b = Button(this)
                    val txt = if (isShift) c.uppercase() else c.toString()
                    b.text = txt
                    b.textSize = 20f
                    b.setTextColor(Color.WHITE)
                    b.setPadding(0, 0, 0, 0)
                    b.background = getDrawable(R.drawable.key_bg)
                    b.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                        setMargins(3, 0, 3, 0)
                    }
                    b.setOnClickListener {
                        currentInputConnection?.commitText(txt, 1)
                        if (isShift) {
                            isShift = false
                            buildKeyboard()
                        }
                    }
                    it.addView(b)
                    keyButtons[c] = b
                }
            }
        }

        addKeys(row1, row1Chars)
        addKeys(row2, row2Chars)
        addKeys(row3, row3Chars)
    }

    // सिर्फ दबने जैसा scale एनिमेशन — रंग नहीं बदलेगा
    private fun animateKey(c: Char) {
        val b = keyButtons[c.lowercaseChar()] ?: return

        val scaleDown = ScaleAnimation(
            1f, 0.88f, 1f, 0.88f,
            android.view.animation.Animation.RELATIVE_TO_SELF, 0.5f,
            android.view.animation.Animation.RELATIVE_TO_SELF, 0.5f
        ).apply {
            duration = 60
            fillAfter = true
        }

        val scaleUp = ScaleAnimation(
            0.88f, 1f, 0.88f, 1f,
            android.view.animation.Animation.RELATIVE_TO_SELF, 0.5f,
            android.view.animation.Animation.RELATIVE_TO_SELF, 0.5f
        ).apply {
            duration = 60
            startOffset = 60
            fillAfter = true
        }

        val set = AnimationSet(true).apply {
            addAnimation(scaleDown)
            addAnimation(scaleUp)
            duration = 120
        }

        b.startAnimation(set)

        handler.postDelayed({
            b.clearAnimation()
        }, 130)
    }

    private fun startAutoTypeAndSend() {
        sendRunnable?.let { handler.removeCallbacks(it) }

        sendRunnable = object : Runnable {
            override fun run() {
                if (!autoSending) return
                if (currentIndex >= lines.size) {
                    autoSending = false
                    updateStatus("TXT: 0 bache (DONE)")
                    return
                }
                val msg = lines[currentIndex]
                currentIndex++
                updateStatus("TXT: ${lines.size - currentIndex} bache...")
                typeMessageCharByChar(msg)
            }
        }

        handler.post(sendRunnable!!)
    }

    private fun typeMessageCharByChar(msg: String) {
        val ic = currentInputConnection ?: return
        var charIndex = 0
        val delayMs = getSharedPreferences("krix", MODE_PRIVATE).getInt("speed_ms", 80)

        val charRunnable = object : Runnable {
            override fun run() {
                if (!autoSending) return
                if (charIndex < msg.length) {
                    val ch = msg[charIndex]
                    ic.commitText(ch.toString(), 1)
                    animateKey(ch)
                    charIndex++
                    handler.postDelayed(this, delayMs.toLong())
                } else {
                    handler.postDelayed({
                        if (autoSending) {
                            ic.performEditorAction(EditorInfo.IME_ACTION_SEND)
                            handler.postDelayed(sendRunnable!!, 1500)
                        }
                    }, 500)
                }
            }
        }

        handler.post(charRunnable)
    }

    private fun updateStatus(text: String) {
        tvStatus?.text = text
    }

    private fun loadTxtFile() {
        lines.clear()
        currentIndex = 0
        autoSending = false
        handler.removeCallbacksAndMessages(null)

        if (pendingQueue.isNotEmpty()) {
            lines.addAll(pendingQueue)
            updateStatus("TXT: ${lines.size} msgs loaded")
            return
        }

        val path = getSharedPreferences("krix", MODE_PRIVATE)
            .getString("path", "/storage/emulated/0/MIUI/untitled.txt")

        try {
            val file = File(path)
            if (!file.exists()) {
                updateStatus("TXT: File missing")
                return
            }
            val br = BufferedReader(FileReader(file))
            var line: String?
            while (true) {
                line = br.readLine() ?: break
                if (line.trim().isNotEmpty()) lines.add(line)
            }
            br.close()
            updateStatus("TXT: ${lines.size} msgs loaded")
        } catch (e: Exception) {
            updateStatus("TXT: Error")
        }
    }

    companion object {
        private var pendingQueue: List<String> = emptyList()

        fun replaceQueue(newLines: List<String>) {
            pendingQueue = newLines
        }

        fun getQueue(): List<String> = pendingQueue
    }
}
