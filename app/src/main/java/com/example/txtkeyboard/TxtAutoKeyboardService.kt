package com.example.txtkeyboard

import android.content.res.ColorStateList
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.animation.AnimationSet
import android.view.animation.TranslateAnimation
import android.view.inputmethod.EditorInfo
import android.widget.Button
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

        btnNum?.setOnClickListener {
            // optional numbers layout
        }

        btnTxt.setOnClickListener {
            loadTxtFile()
        }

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
                Toast.makeText(this, "Auto-Send START!", Toast.LENGTH_SHORT).show()
                startAutoTypeAndSend()
            } else {
                autoSending = false
                handler.removeCallbacksAndMessages(null)
                updateStatus("TXT: ${lines.size - currentIndex} bache (STOPPED)")
                Toast.makeText(this, "Auto-Send STOP!", Toast.LENGTH_SHORT).show()
            }
            true
        }

        btnSpace?.setOnClickListener {
            if (!autoSending) {
                currentInputConnection?.commitText(" ", 1)
            }
        }

        return root
    }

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
                    b.textSize = 16f
                    b.setPadding(0, 0, 0, 0)
                    b.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                        setMargins(2, 0, 2, 0)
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

    // अक्षर के बटन को दबने जैसा एनिमेशन + रंग बदलना
    private fun animateKey(c: Char) {
        val b = keyButtons[c.lowercaseChar()] ?: return

        val down = TranslateAnimation(0f, 0f, 0f, 12f)
        down.duration = 70

        val up = TranslateAnimation(0f, 0f, 12f, 0f)
        up.duration = 70
        up.startOffset = 70

        val set = AnimationSet(true)
        set.addAnimation(down)
        set.addAnimation(up)
        set.duration = 140

        val originalColor = b.backgroundTintList
        val originalTextColor = b.currentTextColor

        b.backgroundTintList = ColorStateList.valueOf(0xFF2563EB.toInt())
        b.setTextColor(0xFFFFFFFF.toInt())

        b.startAnimation(set)

        handler.postDelayed({
            b.clearAnimation()
            b.backgroundTintList = originalColor
            b.setTextColor(originalTextColor)
        }, 140)
    }

    private fun startAutoTypeAndSend() {
        sendRunnable?.let { handler.removeCallbacks(it) }

        sendRunnable = object : Runnable {
            override fun run() {
                if (!autoSending) return

                if (currentIndex >= lines.size) {
                    autoSending = false
                    updateStatus("TXT: 0 bache (DONE)")
                    Toast.makeText(this@TxtAutoKeyboardService, "Saare messages bhej diye!", Toast.LENGTH_SHORT).show()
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

        val charRunnable = object : Runnable {
            override fun run() {
                if (!autoSending) return

                if (charIndex < msg.length) {
                    val ch = msg[charIndex]
                    ic.commitText(ch.toString(), 1)
                    animateKey(ch)   // बटन दबेगा-हिलेगा
                    charIndex++
                    handler.postDelayed(this, 80)  // हर अक्षर के बीच 80ms
                } else {
                    // पूरा मैसेज टाइप हो गया — अब सेंड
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
            Toast.makeText(this, "${lines.size} messages loaded!", Toast.LENGTH_SHORT).show()
            return
        }

        val path = getSharedPreferences("krix", MODE_PRIVATE)
            .getString("path", "/storage/emulated/0/MIUI/untitled.txt")

        try {
            val file = File(path)
            if (!file.exists()) {
                Toast.makeText(this, "File nahi mili: $path", Toast.LENGTH_SHORT).show()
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
            Toast.makeText(this, "${lines.size} messages loaded!", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "File read error", Toast.LENGTH_SHORT).show()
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
