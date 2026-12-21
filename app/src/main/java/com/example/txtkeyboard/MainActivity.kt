package com.example.txtkeyboard

import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import java.io.BufferedReader
import java.io.File
import java.io.FileReader
import java.util.ArrayList

class TxtAutoKeyboardService : InputMethodService() {

    private val lines = ArrayList<String>()
    private var currentIndex = 0
    private var autoSending = false
    private val handler = Handler(Looper.getMainLooper())
    private var sendRunnable: Runnable? = null
    private var tvStatus: TextView? = null
    private var btnSpace: Button? = null

    override fun onCreateInputView(): View {
        val root = layoutInflater.inflate(R.layout.keyboard_view, null)

        val btnTxt = root.findViewById<Button>(R.id.btn_upload_txt)
        btnSpace = root.findViewById(R.id.btn_space)
        val btnClear = root.findViewById<Button>(R.id.btn_clear_txt)
        tvStatus = root.findViewById(R.id.tv_status)

        // TXT फाइल लोड करना
        btnTxt.setOnClickListener {
            loadTxtFile()
        }

        // Clear बटन
        btnClear.setOnClickListener {
            lines.clear()
            currentIndex = 0
            autoSending = false
            handler.removeCallbacksAndMessages(null)
            updateStatus("TXT: 0 msgs")
            Toast.makeText(this, "TXT Clear ho gaya!", Toast.LENGTH_SHORT).show()
        }

        // Space Long Press = Start / Stop Auto-Send
        btnSpace?.setOnLongClickListener {
            if (lines.isEmpty()) {
                if (pendingQueue.isNotEmpty()) {
                    lines.addAll(pendingQueue)
                } else {
                    Toast.makeText(this, "Pehle TXT file load karo!", Toast.LENGTH_SHORT).show()
                    return@setOnLongClickListener true
                }
            }

            if (!autoSending) {
                autoSending = true
                if (currentIndex >= lines.size) currentIndex = 0
                Toast.makeText(this, "Auto-Send START!", Toast.LENGTH_SHORT).show()
                startAutoSend()
            } else {
                autoSending = false
                handler.removeCallbacksAndMessages(null)
                updateStatus("TXT: ${lines.size - currentIndex} bache (STOPPED)")
                Toast.makeText(this, "Auto-Send STOP!", Toast.LENGTH_SHORT).show()
            }
            true
        }

        // छोटा टैप = normal space
        btnSpace?.setOnClickListener {
            if (!autoSending) {
                currentInputConnection?.commitText(" ", 1)
            }
        }

        return root
    }

    private fun startAutoSend() {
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

                val ic = currentInputConnection
                if (ic != null) {
                    ic.deleteSurroundingText(1000, 1000)
                    ic.commitText(msg, 1)

                    handler.postDelayed({
                        if (autoSending) {
                            ic.performEditorAction(EditorInfo.IME_ACTION_SEND)
                        }
                    }, 200)
                }

                handler.postDelayed(this, 1500)
            }
        }

        handler.post(sendRunnable!!)
    }

    private fun updateStatus(text: String) {
        tvStatus?.text = text
    }

    private fun loadTxtFile() {
        lines.clear()
        currentIndex = 0
        autoSending = false
        handler.removeCallbacksAndMessages(null)

        // अगर MainActivity से फाइल पहले ही लोड हो चुकी है
        if (pendingQueue.isNotEmpty()) {
            lines.addAll(pendingQueue)
            updateStatus("TXT: ${lines.size} msgs loaded")
            Toast.makeText(this, "${lines.size} messages loaded!", Toast.LENGTH_SHORT).show()
            return
        }

        // वरना SharedPreferences वाला पुराना पाथ चेक करो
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
